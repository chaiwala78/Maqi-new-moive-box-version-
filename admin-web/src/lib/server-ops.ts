import crypto from "node:crypto";
import https from "node:https";

const SECURITY_HEADERS: Record<string, string> = {
  "X-Robots-Tag": "noindex, nofollow, noarchive, nosnippet",
  "X-Frame-Options": "DENY",
  "Referrer-Policy": "no-referrer",
  "X-Content-Type-Options": "nosniff",
  "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
};

interface WorkerFleetTarget {
  id: string;
  label: string;
  role: string;
  host: string;
  healthPath?: string;
  kvNamespace?: "ANIME_KV" | "maqi-appdata" | "maqi-v2-state";
}

const WORKER_FLEET: WorkerFleetTarget[] = [
  {
    id: "maqi-config",
    label: "Static Config CDN",
    role: "Public config.json edge assets (0 Firestore reads)",
    host: "maqi-config.jojo219884.workers.dev",
    healthPath: "/config.json",
  },
  {
    id: "maqi-moviebox",
    label: "MovieBox Edge Relay",
    role: "Primary catalog & stream proxy (HMAC gated)",
    host: "maqi-moviebox.jojo219884.workers.dev",
  },
  {
    id: "edge-pulse-94m2k",
    label: "Edge Telemetry (D1)",
    role: "HMAC-gated device tracking & D1 metrics",
    host: "edge-pulse-94m2k.jojo219884.workers.dev",
  },
];

function readEnv(key: string): string {
  return (process.env[key] || "").trim();
}

function jsonResp(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...SECURITY_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store, private",
    },
  });
}

function resolveKvNamespaceId(name: string): { id: string; label: string } | null {
  if (name === "ANIME_KV") {
    const id = readEnv("CF_ANIME_KV_ID");
    return id ? { id, label: "ANIME_KV" } : null;
  }
  if (name === "maqi-appdata") {
    const id = readEnv("CF_APPDATA_KV_ID");
    return id ? { id, label: "maqi-appdata" } : null;
  }
  if (name === "maqi-v2-state") {
    const id = readEnv("CF_STATE_KV_ID");
    return id ? { id, label: "maqi-v2-state" } : null;
  }
  return null;
}

function httpsRequest(
  targetUrl: URL,
  options: {
    method?: string;
    headers?: Record<string, string>;
    body?: string;
    timeoutMs?: number;
  } = {}
): Promise<{ status: number; body: string; setCookie: string }> {
  return new Promise((resolve, reject) => {
    const req = https.request(
      {
        hostname: targetUrl.hostname,
        port: targetUrl.port ? Number(targetUrl.port) : 443,
        path: `${targetUrl.pathname}${targetUrl.search}`,
        method: options.method || "GET",
        headers: options.headers || {},
        timeout: options.timeoutMs ?? 8000,
      },
      (res) => {
        let data = "";
        res.setEncoding("utf8");
        res.on("data", (chunk) => {
          if (data.length < 1_024_000) data += chunk;
        });
        const rawCookie = res.headers["set-cookie"];
        const setCookie = Array.isArray(rawCookie) ? rawCookie.join("; ") : String(rawCookie || "");
        res.on("end", () => resolve({ status: res.statusCode || 502, body: data, setCookie }));
      }
    );
    req.on("timeout", () => req.destroy(new Error("Request timed out")));
    req.on("error", reject);
    if (options.body) req.write(options.body);
    req.end();
  });
}

function buildSignedWorkerHeaders(secret: string, pathname = "/health"): Record<string, string> {
  const headers: Record<string, string> = {
    "User-Agent": "MaQi-Vercel-Control/1.0",
    Accept: "application/json",
  };
  if (secret) {
    const ts = Math.floor(Date.now() / 1000).toString();
    const nonce = crypto.randomBytes(8).toString("hex");
    const sig = crypto.createHmac("sha256", secret).update(`${ts}:${nonce}:GET:${pathname}`).digest("hex");
    headers["X-Maqi-App-Token"] = secret;
    headers["X-Maqi-Ts"] = ts;
    headers["X-Maqi-Nonce"] = nonce;
    headers["X-Maqi-Sig"] = sig;
  }
  return headers;
}

async function pingWorkerTarget(target: WorkerFleetTarget, secret: string) {
  const started = Date.now();
  const checkPath = target.healthPath || "/health";
  try {
    const res = await httpsRequest(new URL(`https://${target.host}${checkPath}`), {
      headers: buildSignedWorkerHeaders(secret, checkPath),
      timeoutMs: 6000,
    });
    const latencyMs = Date.now() - started;
    let colo = "";
    let statusText = `HTTP ${res.status}`;
    if (res.status >= 200 && res.status < 300) {
      try {
        const parsed = JSON.parse(res.body) as { colo?: string; status?: string };
        colo = parsed?.colo || "";
        statusText = `Healthy (${res.status}${colo ? ` · ${colo}` : ""})`;
      } catch {
        statusText = `Healthy (${res.status})`;
      }
    } else if (res.status === 404) {
      statusText = "Protected / No /health route (404)";
    }
    return {
      ...target,
      ok: res.status >= 200 && res.status < 300,
      httpStatus: res.status,
      latencyMs,
      colo,
      statusText,
      checkedAt: Date.now(),
    };
  } catch (err: unknown) {
    return {
      ...target,
      ok: false,
      httpStatus: 0,
      latencyMs: Date.now() - started,
      colo: "",
      statusText: err instanceof Error ? err.message : "Unreachable",
      checkedAt: Date.now(),
    };
  }
}

async function readSafeJson<T>(request: Request): Promise<T | null> {
  try {
    const text = await request.text();
    if (!text || text.length > 32_768) return null;
    return JSON.parse(text) as T;
  } catch {
    return null;
  }
}

const MB_DESKTOP_UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

function normalizeMovieBoxSubject(raw: any, fallbackType = 1) {
  const outerBannerUrl = raw?.image?.url || (typeof raw?.image === "string" ? raw.image : "");
  const obj = raw?.subject || raw || {};
  const id = String(obj.subjectId || obj.subject_id || obj.id || "").trim();
  const slug = String(obj.detailPath || obj.slug || "").trim();
  const title = String(obj.title || obj.name || raw?.title || "").trim();
  const coverUrl =
    obj.cover?.url ||
    obj.poster_url ||
    obj.posterUrl ||
    obj.image?.url ||
    outerBannerUrl ||
    obj.stills?.url ||
    "";
  const subjectType = Number(obj.subjectType || obj.subject_type || fallbackType) || fallbackType;
  return {
    subject_id: id,
    subjectId: id,
    slug,
    detailPath: slug,
    name: title,
    title,
    poster_url: coverUrl,
    backdrop_url: outerBannerUrl || obj.stills?.url || coverUrl,
    rating: String(obj.imdbRatingValue || obj.rating || ""),
    release_date: String(obj.releaseDate || ""),
    genre: String(obj.genre || ""),
    description: String(obj.description || ""),
    subject_type: subjectType,
    subjectType,
    has_resource: obj.hasResource !== false,
  };
}

function parseNuxtSearchFallback(html: string) {
  const m = html.match(/<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/i);
  if (!m || !m[1]) return [];
  let arr: unknown[];
  try {
    const parsed = JSON.parse(m[1]);
    if (!Array.isArray(parsed)) return [];
    arr = parsed;
  } catch {
    return [];
  }
  const memo = new Map<number, unknown>();
  const resolve = (val: unknown, depth = 0): unknown => {
    if (depth > 12) return null;
    if (typeof val === "number" && Number.isInteger(val) && val >= 0 && val < arr.length) {
      if (memo.has(val)) return memo.get(val);
      const raw = arr[val];
      if (
        Array.isArray(raw) &&
        raw.length === 2 &&
        typeof raw[0] === "string" &&
        (raw[0] === "ShallowReactive" || raw[0] === "Reactive" || raw[0] === "Ref")
      ) {
        const unwrapped = resolve(raw[1], depth + 1);
        memo.set(val, unwrapped);
        return unwrapped;
      }
      if (Array.isArray(raw)) {
        const out: unknown[] = [];
        memo.set(val, out);
        for (const el of raw) out.push(resolve(el, depth + 1));
        return out;
      }
      if (raw && typeof raw === "object") {
        const out: Record<string, unknown> = {};
        memo.set(val, out);
        for (const [k, v] of Object.entries(raw)) out[k] = resolve(v, depth + 1);
        return out;
      }
      memo.set(val, raw);
      return raw;
    }
    return val;
  };
  const items: ReturnType<typeof normalizeMovieBoxSubject>[] = [];
  const seen = new Set<string>();
  for (let i = 0; i < arr.length; i++) {
    const node = arr[i];
    if (node && typeof node === "object" && !Array.isArray(node)) {
      if ("subjectId" in node && "title" in node && "detailPath" in node) {
        const obj = resolve(i) as { subjectId?: unknown; title?: unknown } | null;
        if (obj && obj.subjectId && obj.title) {
          const norm = normalizeMovieBoxSubject(obj);
          if (norm.subject_id && !seen.has(norm.subject_id)) {
            seen.add(norm.subject_id);
            items.push(norm);
          }
        }
      }
    }
  }
  return items;
}

let cachedMbCookie = "";
let cachedMbCookieAt = 0;

async function getMovieBoxFallbackCookie(): Promise<string> {
  const now = Date.now();
  if (cachedMbCookie && now - cachedMbCookieAt < 15 * 60 * 1000) return cachedMbCookie;
  try {
    const r = await httpsRequest(new URL("https://h5.aoneroom.com/wefeed-h5-bff/web/home"), {
      headers: {
        "User-Agent": MB_DESKTOP_UA,
        Accept: "application/json, text/plain, */*",
        Referer: "https://h5.aoneroom.com/",
        "X-Client-Info": JSON.stringify({ timezone: "Asia/Kolkata" }),
      },
      timeoutMs: 6000,
    });
    const m = r.setCookie.match(/account=([^;]+)/);
    if (m && m[1]) {
      cachedMbCookie = `account=${m[1]}; i18n_lang=en`;
      cachedMbCookieAt = now;
      return cachedMbCookie;
    }
  } catch {}
  return cachedMbCookie || "i18n_lang=en";
}

async function fetchMovieBoxSearchFallback(
  action: "search" | "suggest",
  query: string,
  page: number
): Promise<Record<string, unknown> | null> {
  if (!query) {
    return action === "search"
      ? { status: "success", query: "", page, count: 0, items: [] }
      : { status: "success", suggestions: [] };
  }
  try {
    const cookie = await getMovieBoxFallbackCookie();
    const hdrs = {
      "User-Agent": MB_DESKTOP_UA,
      Accept: "application/json, text/plain, */*",
      "Content-Type": "application/json",
      Referer: "https://h5.aoneroom.com/",
      Origin: "https://h5.aoneroom.com",
      "X-Client-Info": JSON.stringify({ timezone: "Asia/Kolkata" }),
      "X-Forwarded-For": "49.36.128.10",
      "X-Real-IP": "49.36.128.10",
      Cookie: cookie,
    };

    if (action === "suggest") {
      const r = await httpsRequest(new URL("https://h5-api.aoneroom.com/wefeed-h5api-bff/subject/search-suggest"), {
        method: "POST",
        headers: hdrs,
        body: JSON.stringify({ keyword: query, per_page: 10 }),
        timeoutMs: 7000,
      });
      if (r.status >= 200 && r.status < 300) {
        const j = JSON.parse(r.body) as { data?: { items?: Array<{ word?: string; title?: string }> } };
        const suggestions = (j?.data?.items || [])
          .map((x) => ({ title: String(x.word || x.title || "").trim() }))
          .filter((x) => x.title);
        if (suggestions.length > 0) return { status: "success", suggestions };
      }
      return null;
    }

    // 1. Primary h5-api search (with h5.aoneroom.com Origin & cookie)
    const r = await httpsRequest(new URL("https://h5-api.aoneroom.com/wefeed-h5api-bff/subject/search"), {
      method: "POST",
      headers: hdrs,
      body: JSON.stringify({ keyword: query, page, perPage: 24, subjectType: 0 }),
      timeoutMs: 8000,
    });
    if (r.status >= 200 && r.status < 300) {
      const j = JSON.parse(r.body) as { data?: { items?: any[]; subjectList?: any[] } };
      const raw = j?.data?.items || j?.data?.subjectList || [];
      const items = raw.map((x) => normalizeMovieBoxSubject(x)).filter((x) => x.title && x.subject_id);
      if (items.length > 0) {
        return { status: "success", query, page, count: items.length, items };
      }
    }

    // 2. Fallback Nuxt SSR search
    const ssr = await httpsRequest(
      new URL(`https://moviebox.ph/web/searchResult?keyword=${encodeURIComponent(query)}&page=${page}`),
      {
        headers: {
          "User-Agent": MB_DESKTOP_UA,
          Accept: "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
          Referer: "https://moviebox.ph/",
          "X-Forwarded-For": "49.36.128.10",
        },
        timeoutMs: 9000,
      }
    );
    if (ssr.status >= 200 && ssr.status < 300) {
      const items = parseNuxtSearchFallback(ssr.body);
      if (items.length > 0) {
        return { status: "success", query, page, count: items.length, items };
      }
    }
  } catch {}
  return null;
}

/**
 * Authenticated-only server operations (called strictly after session & CSRF validation in server-auth.ts).
 */
export async function handleAuthenticatedOpsRoute(request: Request, path: string): Promise<Response | null> {
  const url = new URL(request.url);

  // 1. Live Worker Fleet Health Check
  if (path === "/api/edge/fleet" && request.method === "GET") {
    const secret = readEnv("EDGE_WORKER_SECRET");
    const results = await Promise.all(WORKER_FLEET.map((t) => pingWorkerTarget(t, secret)));
    return jsonResp({
      checkedAt: Date.now(),
      secretConfigured: Boolean(secret),
      workers: results,
    });
  }

  // 1b. Cloudflare D1 Device Telemetry Metrics (authenticated admin session only)
  if (path === "/api/telemetry/stats" && request.method === "GET") {
    const telemetryBase = readEnv("TELEMETRY_WORKER_URL").replace(/\/+$/, "");
    const metricsKey = readEnv("TELEMETRY_ADMIN_KEY");
    if (!telemetryBase || !metricsKey) {
      return jsonResp(
        { error: "Cloudflare D1 telemetry worker credentials not configured in Vercel Env", configured: false },
        503
      );
    }
    let parsedUrl: URL;
    try {
      parsedUrl = new URL("/metrics", telemetryBase);
      if (parsedUrl.protocol !== "https:" || !parsedUrl.hostname.toLowerCase().endsWith(".jojo219884.workers.dev")) {
        return jsonResp({ error: "Telemetry worker URL must be an allowlisted workers.dev HTTPS host" }, 400);
      }
    } catch {
      return jsonResp({ error: "Invalid TELEMETRY_WORKER_URL configuration" }, 400);
    }
    try {
      const upstream = await httpsRequest(parsedUrl, {
        method: "GET",
        headers: {
          "User-Agent": "MaQi-Vercel-Control/1.0",
          Accept: "application/json",
          "X-Admin-Metrics-Key": metricsKey,
        },
        timeoutMs: 9000,
      });
      if (upstream.status < 200 || upstream.status >= 300) {
        return jsonResp(
          { error: `Telemetry worker HTTP ${upstream.status}` },
          502
        );
      }
      return new Response(upstream.body, {
        status: 200,
        headers: {
          ...SECURITY_HEADERS,
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "no-store, private",
        },
      });
    } catch (err: unknown) {
      return jsonResp(
        { error: err instanceof Error ? err.message : "Failed to reach Cloudflare D1 telemetry worker" },
        502
      );
    }
  }

  // 1c. MovieBox Catalog Proxy (HMAC-gated maqi-moviebox worker, authenticated admin session only)
  if (path === "/api/moviebox" && request.method === "GET") {
    const secret = readEnv("EDGE_WORKER_SECRET");
    if (!secret) {
      return jsonResp(
        { error: "EDGE_WORKER_SECRET is not configured in Vercel Env", configured: false },
        503
      );
    }

    const action = (url.searchParams.get("action") || "trending").trim().toLowerCase();
    const page = Math.max(1, Math.min(20, parseInt(url.searchParams.get("page") || "1", 10) || 1));
    const perPage = Math.max(1, Math.min(48, parseInt(url.searchParams.get("per_page") || "24", 10) || 24));
    const genre = (url.searchParams.get("genre") || "").trim().slice(0, 60);

    const MOVIEBOX_BASE = "https://maqi-moviebox.jojo219884.workers.dev";
    const routeMap: Record<string, string> = {
      trending: "/trending",
      home: "/home",
      movies: "/movies",
      tv: "/tv-series",
      "tv-series": "/tv-series",
      anime: "/animation",
      animation: "/animation",
      "short-drama": "/short-drama",
      kdrama: "/kdrama",
      cdrama: "/cdrama",
    };

    let upstreamUrl: URL;
    if (action in routeMap) {
      upstreamUrl = new URL(routeMap[action]!, MOVIEBOX_BASE);
      if (action !== "home") {
        upstreamUrl.searchParams.set("page", String(page));
        upstreamUrl.searchParams.set("per_page", String(perPage));
        if (genre && (action === "movies" || action === "tv" || action === "tv-series")) {
          upstreamUrl.searchParams.set("genre", genre);
        }
      }
    } else if (action === "search") {
      const q = (url.searchParams.get("q") || "").trim().slice(0, 120);
      if (!q) {
        return jsonResp({ status: "success", query: "", page, count: 0, items: [] });
      }
      upstreamUrl = new URL("/search", MOVIEBOX_BASE);
      upstreamUrl.searchParams.set("q", q);
      upstreamUrl.searchParams.set("page", String(page));
    } else if (action === "suggest") {
      const q = (url.searchParams.get("q") || "").trim().slice(0, 120);
      if (!q) {
        return jsonResp({ status: "success", suggestions: [] });
      }
      upstreamUrl = new URL("/search/suggest", MOVIEBOX_BASE);
      upstreamUrl.searchParams.set("q", q);
    } else if (action === "detail") {
      const id = (url.searchParams.get("id") || "").trim();
      if (!/^[a-zA-Z0-9._~-]{1,220}$/.test(id) || id.includes("..")) {
        return jsonResp({ error: "Invalid MovieBox subject ID or slug" }, 400);
      }
      upstreamUrl = new URL(`/detail/${encodeURIComponent(id)}`, MOVIEBOX_BASE);
    } else {
      return jsonResp({ error: "Unsupported MovieBox action" }, 400);
    }

    const signPath = upstreamUrl.pathname.replace(/\/+$/, "") || "/";
    try {
      const upstream = await httpsRequest(upstreamUrl, {
        method: "GET",
        headers: buildSignedWorkerHeaders(secret, signPath),
        timeoutMs: 12000,
      });
      if (upstream.status === 404 && action === "detail") {
        return jsonResp({ error: "Title not found on MovieBox" }, 404);
      }

      // If Cloudflare Worker egress hits upstream MovieBox 429/403 on search/suggest, fall back server-side from Vercel.
      if (action === "search" || action === "suggest") {
        let workerEmpty = upstream.status < 200 || upstream.status >= 300;
        if (!workerEmpty) {
          try {
            const parsed = JSON.parse(upstream.body) as { items?: unknown[]; suggestions?: unknown[] };
            workerEmpty =
              action === "search"
                ? !Array.isArray(parsed.items) || parsed.items.length === 0
                : !Array.isArray(parsed.suggestions) || parsed.suggestions.length === 0;
          } catch {
            workerEmpty = true;
          }
        }
        if (workerEmpty) {
          const q = (url.searchParams.get("q") || "").trim().slice(0, 120);
          const fallback = await fetchMovieBoxSearchFallback(action, q, page);
          if (fallback) return jsonResp(fallback, 200);
        }
      }

      if (upstream.status < 200 || upstream.status >= 300) {
        return jsonResp({ error: `MovieBox worker HTTP ${upstream.status}` }, 502);
      }
      return new Response(upstream.body, {
        status: 200,
        headers: {
          ...SECURITY_HEADERS,
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "no-store, private",
        },
      });
    } catch (err: unknown) {
      if (action === "search" || action === "suggest") {
        const q = (url.searchParams.get("q") || "").trim().slice(0, 120);
        const fallback = await fetchMovieBoxSearchFallback(action, q, page);
        if (fallback) return jsonResp(fallback, 200);
      }
      return jsonResp(
        { error: err instanceof Error ? err.message : "MovieBox upstream unavailable" },
        502
      );
    }
  }

  // 2. List Cloudflare KV Keys (strictly allowlisted namespaces)
  if (path === "/api/edge/kv-keys" && request.method === "GET") {
    const cfToken = readEnv("CF_API_TOKEN");
    const cfAccount = readEnv("CF_ACCOUNT_ID");
    if (!cfToken || !cfAccount) {
      return jsonResp({ error: "Cloudflare KV API credentials not configured in Vercel Env", configured: false }, 503);
    }

    const nsName = (url.searchParams.get("namespace") || "ANIME_KV").trim();
    const ns = resolveKvNamespaceId(nsName);
    if (!ns) {
      return jsonResp({ error: "Invalid or unconfigured KV namespace" }, 400);
    }

    const prefix = (url.searchParams.get("prefix") || "").trim().slice(0, 120);
    const kvUrl = new URL(
      `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(cfAccount)}/storage/kv/namespaces/${encodeURIComponent(ns.id)}/keys`
    );
    kvUrl.searchParams.set("limit", "100");
    if (prefix) kvUrl.searchParams.set("prefix", prefix);

    try {
      const upstream = await httpsRequest(kvUrl, {
        headers: {
          Authorization: `Bearer ${cfToken}`,
          Accept: "application/json",
        },
      });
      const parsed = JSON.parse(upstream.body) as {
        success?: boolean;
        result?: Array<{ name: string; expiration?: number }>;
        errors?: Array<{ message?: string }>;
      };
      if (!parsed?.success) {
        return jsonResp(
          { error: parsed?.errors?.[0]?.message || `Cloudflare API HTTP ${upstream.status}` },
          502
        );
      }
      return jsonResp({
        configured: true,
        namespace: ns.label,
        keys: (parsed.result || []).map((k) => ({
          name: k.name,
          expiration: k.expiration || null,
        })),
      });
    } catch (err: unknown) {
      return jsonResp({ error: err instanceof Error ? err.message : "Failed to list KV keys" }, 502);
    }
  }

  // 3. Purge Cloudflare KV Keys (single key, prefix, or full namespace flush up to 1000 keys)
  if (path === "/api/edge/kv-purge" && request.method === "POST") {
    const cfToken = readEnv("CF_API_TOKEN");
    const cfAccount = readEnv("CF_ACCOUNT_ID");
    if (!cfToken || !cfAccount) {
      return jsonResp({ error: "Cloudflare KV API credentials not configured in Vercel Env" }, 503);
    }

    const body = await readSafeJson<{
      namespace?: string;
      mode?: "single" | "prefix" | "all";
      key?: string;
      prefix?: string;
    }>(request);

    const nsName = (body?.namespace || "ANIME_KV").trim();
    const ns = resolveKvNamespaceId(nsName);
    if (!ns) {
      return jsonResp({ error: "Invalid or unconfigured KV namespace" }, 400);
    }

    const mode = body?.mode || "single";
    const baseApi = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(cfAccount)}/storage/kv/namespaces/${encodeURIComponent(ns.id)}`;
    const headers = {
      Authorization: `Bearer ${cfToken}`,
      Accept: "application/json",
      "Content-Type": "application/json",
    };

    try {
      if (mode === "single") {
        const key = (body?.key || "").trim();
        if (!key || key.length > 512) {
          return jsonResp({ error: "Valid KV key is required" }, 400);
        }
        const delRes = await httpsRequest(
          new URL(`${baseApi}/values/${encodeURIComponent(key)}`),
          { method: "DELETE", headers }
        );
        const ok = delRes.status >= 200 && delRes.status < 300;
        return jsonResp({
          ok,
          deletedCount: ok ? 1 : 0,
          namespace: ns.label,
          message: ok ? `Purged key "${key}" from ${ns.label}` : `Cloudflare HTTP ${delRes.status}`,
        }, ok ? 200 : 502);
      }

      // prefix or all: list up to 1000 keys and bulk delete
      const prefix = mode === "prefix" ? (body?.prefix || "").trim().slice(0, 120) : "";
      if (mode === "prefix" && !prefix) {
        return jsonResp({ error: "Prefix is required for prefix purge" }, 400);
      }

      const listUrl = new URL(`${baseApi}/keys`);
      listUrl.searchParams.set("limit", "1000");
      if (prefix) listUrl.searchParams.set("prefix", prefix);

      const listRes = await httpsRequest(listUrl, { headers });
      const listParsed = JSON.parse(listRes.body) as {
        success?: boolean;
        result?: Array<{ name: string }>;
        errors?: Array<{ message?: string }>;
      };
      if (!listParsed?.success) {
        return jsonResp(
          { error: listParsed?.errors?.[0]?.message || `Cloudflare list error ${listRes.status}` },
          502
        );
      }
      const names = (listParsed.result || []).map((k) => k.name);
      if (names.length === 0) {
        return jsonResp({
          ok: true,
          deletedCount: 0,
          namespace: ns.label,
          message: `No matching keys found in ${ns.label}`,
        });
      }

      const bulkRes = await httpsRequest(new URL(`${baseApi}/bulk`), {
        method: "DELETE",
        headers,
        body: JSON.stringify(names),
      });
      const bulkParsed = JSON.parse(bulkRes.body) as { success?: boolean; errors?: Array<{ message?: string }> };
      if (!bulkParsed?.success) {
        return jsonResp(
          { error: bulkParsed?.errors?.[0]?.message || `Cloudflare bulk delete HTTP ${bulkRes.status}` },
          502
        );
      }
      return jsonResp({
        ok: true,
        deletedCount: names.length,
        namespace: ns.label,
        message: `Purged ${names.length} cached key(s) from ${ns.label}`,
      });
    } catch (err: unknown) {
      return jsonResp({ error: err instanceof Error ? err.message : "KV purge failed" }, 502);
    }
  }

  // 4. Server Environment Secret Status (boolean/length metadata only — NEVER returns secret values!)
  if (path === "/api/edge/security-status" && request.method === "GET") {
    const keys = [
      { key: "ADMIN_PANEL_USERNAME", label: "Admin Username" },
      { key: "ADMIN_PANEL_PASSWORD", label: "Admin Password" },
      { key: "ADMIN_SESSION_SECRET", label: "Session Signing Key" },
      { key: "EDGE_WORKER_URL", label: "Primary Edge Worker URL" },
      { key: "EDGE_WORKER_SECRET", label: "Edge HMAC Signing Secret" },
      { key: "CF_API_TOKEN", label: "Cloudflare KV Purge Token" },
      { key: "CF_ACCOUNT_ID", label: "Cloudflare Account ID" },
      { key: "CF_ANIME_KV_ID", label: "ANIME_KV Namespace ID" },
      { key: "CF_APPDATA_KV_ID", label: "maqi-appdata Namespace ID" },
      { key: "CF_STATE_KV_ID", label: "maqi-v2-state Namespace ID" },
      { key: "TELEMETRY_WORKER_URL", label: "D1 Telemetry Worker URL" },
      { key: "TELEMETRY_ADMIN_KEY", label: "D1 Metrics Admin Key" },
      { key: "CF_D1_DATABASE_ID", label: "Cloudflare D1 Database ID" },
    ];
    return jsonResp({
      checkedAt: Date.now(),
      namespaces: [
        { name: "ANIME_KV", configured: Boolean(readEnv("CF_ANIME_KV_ID")) },
        { name: "maqi-appdata", configured: Boolean(readEnv("CF_APPDATA_KV_ID")) },
        { name: "maqi-v2-state", configured: Boolean(readEnv("CF_STATE_KV_ID")) },
      ],
      envStatus: keys.map((k) => {
        const val = readEnv(k.key);
        return {
          key: k.key,
          label: k.label,
          configured: val.length > 0,
          length: val.length,
          strength:
            val.length === 0
              ? "missing"
              : val.length >= 24
              ? "strong"
              : val.length >= 12
              ? "good"
              : "short",
        };
      }),
    });
  }

  // 5. Generate fresh CSPRNG rotation secret on demand (never stored or logged)
  if (path === "/api/edge/generate-secret" && request.method === "POST") {
    const body = await readSafeJson<{ bytes?: number }>(request);
    const bytes = Math.max(16, Math.min(64, Number(body?.bytes) || 32));
    return jsonResp({
      secret: crypto.randomBytes(bytes).toString("hex"),
      bytes,
      generatedAt: Date.now(),
    });
  }

  return null;
}
