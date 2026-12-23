/**
 * ==============================================================================
 * Private Edge Relay Worker (Zero-Browser Stealth + HMAC-SHA256 Enforced)
 * ==============================================================================
 *
 * Security Safeguards:
 *   1. Encrypted Secret Only: Reads `env.APP_SECURITY_KEY` from Cloudflare Secrets.
 *      Zero hardcoded tokens or fallback keys in worker code.
 *   2. Zero Browser Access: Rejects all browser navigations, Sec-Fetch-* probes,
 *      HTML Accept headers, CORS origins, and Mozilla/scraper User-Agents on
 *      every path (including `/` and `/health`) with an opaque plain `404 Not Found`.
 *   3. Replay-Protected HMAC-SHA256: Every endpoint requires `X-Maqi-App-Token`,
 *      `X-Maqi-Ts` (±180s window), `X-Maqi-Nonce`, and `X-Maqi-Sig`.
 *   4. Multi-Mirror Edge Failover: Routes upstream through verified web BFF nodes
 *      with non-empty edge cache validation.
 * ==============================================================================
 */

const WEB_MIRRORS = ["https://h5.aoneroom.com", "https://netfilm.world"];
const H5_API_HOST = "https://h5-api.aoneroom.com";
const MOVIEBOX_WEB = "https://moviebox.ph";
const NETFILM_ORIGIN = "https://netfilm.world";
const DESKTOP_UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

const REGION_IP = "49.36.128.10";
const HMAC_MAX_DRIFT_SEC = 180;

const BLOCKED_UA_SIGNATURES = [
  "mozilla/",
  "chrome/",
  "safari/",
  "firefox/",
  "edg/",
  "opera/",
  "curl",
  "wget",
  "python",
  "postman",
  "insomnia",
  "httpie",
  "scrapy",
  "aiohttp",
  "urllib",
  "requests",
  "go-http-client",
  "headless",
  "puppeteer",
  "playwright",
];

const STEALTH_HEADERS = {
  "X-Content-Type-Options": "nosniff",
  "X-Frame-Options": "DENY",
  "Referrer-Policy": "no-referrer",
  "X-Robots-Tag": "noindex, nofollow, noarchive",
  "Cache-Control": "no-store, private",
};

// In-isolate cookie cache (refreshed automatically when missing/expired)
let cachedAccountCookie = "";
let cookieFetchedAt = 0;

function stealthNotFound() {
  return new Response("Not Found", {
    status: 404,
    headers: {
      ...STEALTH_HEADERS,
      "Content-Type": "text/plain; charset=utf-8",
    },
  });
}

function isBrowserOrScraperRequest(request) {
  // Reject any browser navigation, CORS origin, or Sec-Fetch metadata headers
  if (
    request.headers.has("Sec-Fetch-Dest") ||
    request.headers.has("Sec-Fetch-Mode") ||
    request.headers.has("Sec-Fetch-Site") ||
    request.headers.has("Sec-Fetch-User") ||
    request.headers.has("Upgrade-Insecure-Requests") ||
    request.headers.has("Origin")
  ) {
    return true;
  }

  const accept = (request.headers.get("Accept") || "").toLowerCase();
  if (accept.includes("text/html") || accept.includes("application/xhtml")) {
    return true;
  }

  const ua = (request.headers.get("User-Agent") || "").toLowerCase().trim();
  if (!ua || BLOCKED_UA_SIGNATURES.some((sig) => ua.includes(sig))) {
    return true;
  }

  return false;
}

function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function computeHmacSha256Hex(secret, message) {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return Array.from(new Uint8Array(sigBuf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function verifyAuthorizedClient(request, path, env) {
  const expectedSecret = (env.APP_SECURITY_KEY || "").trim();
  if (!expectedSecret) return false;

  if (isBrowserOrScraperRequest(request)) return false;

  const token = (request.headers.get("X-Maqi-App-Token") || "").trim();
  const tsHeader = (request.headers.get("X-Maqi-Ts") || "").trim();
  const nonceHeader = (request.headers.get("X-Maqi-Nonce") || "").trim();
  const sigHeader = (request.headers.get("X-Maqi-Sig") || "").trim();

  if (!token || !timingSafeEqual(token, expectedSecret)) {
    return false;
  }

  if (!tsHeader || nonceHeader.length < 8 || !sigHeader) {
    return false;
  }

  const tsSec = parseInt(tsHeader, 10);
  const nowSec = Math.floor(Date.now() / 1000);
  if (!Number.isFinite(tsSec) || Math.abs(nowSec - tsSec) > HMAC_MAX_DRIFT_SEC) {
    return false;
  }

  const normalizedPath = path || "/";
  const payloadToSign = `${tsHeader}:${nonceHeader}:${request.method.toUpperCase()}:${normalizedPath}`;
  const computedSig = await computeHmacSha256Hex(expectedSecret, payloadToSign);
  return timingSafeEqual(computedSig.toLowerCase(), sigHeader.toLowerCase());
}

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET" && request.method !== "POST") {
      return stealthNotFound();
    }

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    // Mandatory cryptographic & anti-browser gate on EVERY route (including / and /health)
    const authorized = await verifyAuthorizedClient(request, path, env);
    if (!authorized) {
      return stealthNotFound();
    }

    try {
      // 1. Authenticated Health Check
      if (path === "/" || path === "/health" || path === "/api/health") {
        return jsonRes({
          status: "ok",
          colo: request.cf?.colo || "edge",
        });
      }

      // 2. Home Catalog Shelves (Edge-cached 10 minutes only when non-empty)
      if (path === "/home") {
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleHome(),
          (payload) => Array.isArray(payload?.sections) && payload.sections.length > 0
        );
      }

      // 3. Movies / TV Series / Anime / Dramas / Trending Catalog
      if (path === "/movies") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        const genre = url.searchParams.get("genre") || "";
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(1, page, perPage, genre ? { genre } : {}),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/tv-series") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        const genre = url.searchParams.get("genre") || "";
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(2, page, perPage, genre ? { genre } : {}),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/animation" || path === "/anime") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        const type = url.searchParams.get("type") === "movie" ? 1 : 2;
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(type, page, perPage, { genre: "Animation" }),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/short-drama") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(7, page, perPage),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/kdrama") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(2, page, perPage, { country: "Korea" }),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/cdrama") {
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleFilterChannel(2, page, perPage, { country: "China" }),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }
      if (path === "/catalog" || path === "/trending") {
        const page = Math.max(0, parseInt(url.searchParams.get("page") || "1", 10) - 1);
        const perPage = parseInt(url.searchParams.get("per_page") || "24", 10);
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleTrending(page, perPage),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }

      // 4. Autocomplete Suggestions
      if (path === "/search/suggest") {
        const q = (url.searchParams.get("q") || "").trim();
        if (!q) return jsonRes({ suggestions: [] });
        return await handleSuggest(q);
      }

      // 5. Full Search
      if (path === "/search") {
        const q = (url.searchParams.get("q") || "").trim();
        const page = parseInt(url.searchParams.get("page") || "1", 10);
        if (!q) return jsonRes({ items: [], total: 0 });
        return await withEdgeCache(
          request,
          ctx,
          300,
          () => handleSearch(q, page),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }

      // 6. Subject Detail Metadata
      if (path.startsWith("/detail/")) {
        const slugOrId = decodeURIComponent(path.slice("/detail/".length)).trim();
        if (!slugOrId) return jsonRes({ error: "Missing identifier" }, 400);
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleDetail(slugOrId),
          (payload) => Boolean(payload?.data?.subject?.subjectId)
        );
      }

      // 7. Recommendations
      if (path.startsWith("/recommendations/because/")) {
        const slugOrId = decodeURIComponent(path.slice("/recommendations/because/".length)).trim();
        return await withEdgeCache(
          request,
          ctx,
          600,
          () => handleRecommendations(slugOrId),
          (payload) => Array.isArray(payload?.items) && payload.items.length > 0
        );
      }

      // 8. Stream Proxy Fallback
      const proxyMatch = path.match(/^\/api\/stream\/([^/]+)\/proxy$/);
      if (proxyMatch) {
        const subjectId = decodeURIComponent(proxyMatch[1]);
        const detailPath = url.searchParams.get("detail_path") || "";
        const se = parseInt(url.searchParams.get("se") || "0", 10);
        const ep = parseInt(url.searchParams.get("ep") || "0", 10);
        const resPref = url.searchParams.get("res") || "best";
        return await handleStreamProxy(request, subjectId, detailPath, se, ep, resPref);
      }

      // 9. Captions
      const capMatch = path.match(/^\/api\/stream\/([^/]+)\/captions$/);
      if (capMatch) {
        const subjectId = decodeURIComponent(capMatch[1]);
        const detailPath = url.searchParams.get("detail_path") || "";
        const se = parseInt(url.searchParams.get("se") || "0", 10);
        const ep = parseInt(url.searchParams.get("ep") || "0", 10);
        return await handleCaptions(subjectId, detailPath, se, ep);
      }

      // 10. Direct Streams Extraction
      const streamMatch = path.match(/^\/api\/stream\/([^/]+)$/);
      if (streamMatch) {
        const subjectId = decodeURIComponent(streamMatch[1]);
        const detailPath = url.searchParams.get("detail_path") || "";
        const se = parseInt(url.searchParams.get("se") || "0", 10);
        const ep = parseInt(url.searchParams.get("ep") || "0", 10);
        return await handleStreams(subjectId, detailPath, se, ep);
      }

      return stealthNotFound();
    } catch {
      return jsonRes({ error: "Upstream unavailable" }, 502);
    }
  },
};

// ==================== Upstream Session & Helpers ====================

async function ensureAccountCookie(force = false) {
  const now = Date.now();
  if (!force && cachedAccountCookie && now - cookieFetchedAt < 20 * 60 * 1000) {
    return cachedAccountCookie;
  }
  for (const host of WEB_MIRRORS) {
    try {
      const resp = await fetch(`${host}/wefeed-h5-bff/web/home`, {
        headers: {
          "User-Agent": DESKTOP_UA,
          Accept: "application/json, text/plain, */*",
          Referer: `${host}/`,
          "X-Client-Info": JSON.stringify({ timezone: "Asia/Kolkata" }),
        },
      });
      const setCookie = resp.headers.get("set-cookie") || "";
      const match = setCookie.match(/account=([^;]+)/);
      if (match && match[1]) {
        cachedAccountCookie = `account=${match[1]}; i18n_lang=en`;
        cookieFetchedAt = now;
        return cachedAccountCookie;
      }
    } catch {
      // Try next mirror
    }
  }
  return cachedAccountCookie || "i18n_lang=en";
}

function buildApiHeaders(referer, origin, cookie = "") {
  const hdrs = {
    "User-Agent": DESKTOP_UA,
    Accept: "application/json, text/plain, */*",
    "Accept-Language": "en-IN,hi-IN;q=0.9,en;q=0.8",
    Referer: referer,
    Origin: origin,
    "X-Client-Info": JSON.stringify({ timezone: "Asia/Kolkata" }),
    "X-Forwarded-For": REGION_IP,
    "X-Real-IP": REGION_IP,
  };
  if (cookie) hdrs["Cookie"] = cookie;
  return hdrs;
}

async function fetchJsonWithWebFallback(webPath, options = {}) {
  const { method = "GET", body = null, includeH5Api = true, preferH5Api = false, hasData = null } = options;
  const cookie = await ensureAccountCookie();
  const webCandidates = WEB_MIRRORS.map((host) => ({
    host,
    url: `${host}${webPath}`,
  }));
  const h5Candidate = {
    host: H5_API_HOST,
    url: `${H5_API_HOST}${webPath.replace("/wefeed-h5-bff/web/", "/wefeed-h5api-bff/")}`,
  };
  const candidates = preferH5Api
    ? [h5Candidate, ...webCandidates]
    : includeH5Api
    ? [...webCandidates, h5Candidate]
    : webCandidates;

  let firstOk = null;
  for (const c of candidates) {
    try {
      const originHost = c.host === H5_API_HOST ? WEB_MIRRORS[0] : c.host;
      const hdrs = buildApiHeaders(`${originHost}/`, originHost, cookie);
      if (body) hdrs["Content-Type"] = "application/json";
      const resp = await fetch(c.url, {
        method,
        headers: hdrs,
        ...(body ? { body: JSON.stringify(body) } : {}),
      });
      if (!resp.ok) continue;
      const json = await resp.json().catch(() => null);
      if (json && (json.code === 0 || json.data)) {
        if (!hasData || hasData(json)) {
          return { host: c.host, json };
        }
        if (!firstOk) firstOk = { host: c.host, json };
      }
    } catch {
      // Try next mirror
    }
  }
  return firstOk;
}

function normalizeSubject(raw, fallbackType = 1) {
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

// ==================== Endpoint Handlers ====================

async function handleHome() {
  const res = await fetchJsonWithWebFallback("/wefeed-h5-bff/web/home", {
    includeH5Api: true,
  });
  const data = res?.json?.data || {};
  const rawLists = [
    ...(Array.isArray(data.operatingList) ? data.operatingList : []),
    ...(Array.isArray(data.homeList) ? data.homeList : []),
    ...(Array.isArray(data.topPickList) ? data.topPickList : []),
  ];

  const sections = [];
  for (const sec of rawLists) {
    const title = sec.title || sec.name || "Featured";
    const rawItems = sec.subjects || sec.banner?.items || sec.items || [];
    const items = [];
    for (const item of rawItems) {
      const norm = normalizeSubject(item);
      if (norm.title && (norm.subject_id || norm.slug)) {
        items.push(norm);
      }
    }
    if (items.length > 0) {
      sections.push({ section: title, count: items.length, items });
    }
  }

  return jsonRes({
    status: sections.length > 0 ? "success" : "degraded",
    sections,
  });
}

async function handleFilterChannel(channelId, page, perPage, extraFilters = {}) {
  const res = await fetchJsonWithWebFallback("/wefeed-h5-bff/web/filter", {
    method: "POST",
    body: {
      page: Math.max(1, page),
      perPage: Math.min(48, Math.max(1, perPage)),
      channelId,
      ...extraFilters,
    },
    includeH5Api: false,
  });
  const rawItems = res?.json?.data?.items || res?.json?.data?.subjectList || [];
  const items = rawItems
    .map((x) => normalizeSubject(x, channelId === 2 ? 2 : 1))
    .filter((x) => x.title && x.subject_id);
  return jsonRes({
    status: "success",
    page,
    count: items.length,
    items,
  });
}

async function handleTrending(page, perPage) {
  const res = await fetchJsonWithWebFallback(
    `/wefeed-h5-bff/web/subject/trending?page=${page}&perPage=${perPage}`,
    { includeH5Api: true }
  );
  const rawItems = res?.json?.data?.subjectList || res?.json?.data?.items || [];
  const items = rawItems
    .map((x) => normalizeSubject(x))
    .filter((x) => x.title && x.subject_id);
  return jsonRes({ status: "success", page, count: items.length, items });
}

async function handleSuggest(query) {
  const res = await fetchJsonWithWebFallback("/wefeed-h5-bff/web/subject/search-suggest", {
    method: "POST",
    body: { keyword: query, per_page: 10 },
    includeH5Api: true,
    preferH5Api: true,
    hasData: (json) => Array.isArray(json?.data?.items) && json.data.items.length > 0,
  });
  const raw = res?.json?.data?.items || [];
  const suggestions = raw
    .map((x) => ({ title: x.word || x.title || "" }))
    .filter((x) => x.title);
  return jsonRes({ status: "success", suggestions });
}

async function handleSearch(query, page) {
  const bffRes = await fetchJsonWithWebFallback("/wefeed-h5-bff/web/subject/search", {
    method: "POST",
    body: { keyword: query, page, perPage: 24, subjectType: 0 },
    includeH5Api: true,
    preferH5Api: true,
    hasData: (json) =>
      (Array.isArray(json?.data?.items) && json.data.items.length > 0) ||
      (Array.isArray(json?.data?.subjectList) && json.data.subjectList.length > 0),
  });
  const bffRaw = bffRes?.json?.data?.items || bffRes?.json?.data?.subjectList || [];
  let items = bffRaw.map((x) => normalizeSubject(x)).filter((x) => x.title && x.subject_id);

  if (items.length === 0) {
    try {
      const searchUrl = `${MOVIEBOX_WEB}/web/searchResult?keyword=${encodeURIComponent(query)}&page=${page}`;
      const resp = await fetch(searchUrl, {
        headers: {
          "User-Agent": DESKTOP_UA,
          Accept: "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
          "Accept-Language": "en-US,en;q=0.9",
          Referer: `${MOVIEBOX_WEB}/`,
          "X-Forwarded-For": REGION_IP,
          "X-Real-IP": REGION_IP,
        },
      });
      if (resp.ok) {
        const html = await resp.text();
        items = parseNuxtSearchItems(html);
      }
    } catch {
      // Ignore SSR block
    }
  }

  return jsonRes({
    status: "success",
    query,
    page,
    count: items.length,
    items,
  });
}

function parseNuxtSearchItems(html) {
  const m = html.match(/<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/i);
  if (!m || !m[1]) return [];

  let arr;
  try {
    arr = JSON.parse(m[1]);
  } catch {
    return [];
  }
  if (!Array.isArray(arr)) return [];

  const memo = new Map();
  function resolve(val, depth = 0) {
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
        const out = [];
        memo.set(val, out);
        for (const el of raw) out.push(resolve(el, depth + 1));
        return out;
      }
      if (raw && typeof raw === "object") {
        const out = {};
        memo.set(val, out);
        for (const [k, v] of Object.entries(raw)) {
          out[k] = resolve(v, depth + 1);
        }
        return out;
      }
      memo.set(val, raw);
      return raw;
    }
    return val;
  }

  const items = [];
  const seen = new Set();
  for (let i = 0; i < arr.length; i++) {
    const node = arr[i];
    if (node && typeof node === "object" && !Array.isArray(node)) {
      if ("subjectId" in node && "title" in node && "detailPath" in node) {
        const obj = resolve(i);
        if (obj && obj.subjectId && obj.title) {
          const norm = normalizeSubject(obj);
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

async function handleDetail(slugOrId) {
  const isNumericId = /^\d+$/.test(slugOrId);
  const paths = isNumericId
    ? [
        `/wefeed-h5-bff/web/subject/detail?subjectId=${encodeURIComponent(slugOrId)}`,
        `/wefeed-h5-bff/web/subject/detail?detailPath=${encodeURIComponent(slugOrId)}`,
      ]
    : [
        `/wefeed-h5-bff/web/subject/detail?detailPath=${encodeURIComponent(slugOrId)}`,
        `/wefeed-h5-bff/web/subject/detail?subjectId=${encodeURIComponent(slugOrId)}`,
      ];

  for (const p of paths) {
    const res = await fetchJsonWithWebFallback(p, { includeH5Api: false });
    if (res?.json?.data?.subject) {
      return jsonRes(res.json);
    }
  }
  return jsonRes({ code: 404, message: "Not found" }, 404);
}

async function handleRecommendations(slugOrId) {
  let sid = /^\d+$/.test(slugOrId) ? slugOrId : "";
  if (!sid) {
    const det = await fetchJsonWithWebFallback(
      `/wefeed-h5-bff/web/subject/detail?detailPath=${encodeURIComponent(slugOrId)}`,
      { includeH5Api: false }
    );
    sid = det?.json?.data?.subject?.subjectId || "";
  }
  if (!sid) return jsonRes({ items: [] });

  const recRes = await fetchJsonWithWebFallback(
    `/wefeed-h5-bff/web/subject/detail-rec?subjectId=${encodeURIComponent(sid)}&page=1&perPage=12`,
    { includeH5Api: true }
  );
  const rawItems = recRes?.json?.data?.items || recRes?.json?.data?.subjectList || [];
  const items = rawItems.map((x) => normalizeSubject(x)).filter((x) => x.title && x.subject_id);
  return jsonRes({ status: "success", items });
}

async function resolveUpstreamStreams(subjectId, detailPath, se, ep) {
  const cookie = await ensureAccountCookie();
  const playReferer = `${NETFILM_ORIGIN}/spa/videoPlayPage/movies/${detailPath}?id=${subjectId}&type=/movie/detail`;
  const qs = `subjectId=${encodeURIComponent(subjectId)}&se=${se}&ep=${ep}&detailPath=${encodeURIComponent(detailPath)}`;

  const endpoints = [
    ...WEB_MIRRORS.map((host) => ({
      url: `${host}/wefeed-h5-bff/web/subject/play?${qs}`,
      hdrs: buildApiHeaders(`${host}/`, host, cookie),
    })),
    ...WEB_MIRRORS.map((host) => ({
      url: `${host}/wefeed-h5-bff/web/subject/download?${qs}`,
      hdrs: buildApiHeaders(`${host}/`, host, cookie),
    })),
    {
      url: `${H5_API_HOST}/wefeed-h5api-bff/subject/play?${qs}`,
      hdrs: buildApiHeaders(playReferer, NETFILM_ORIGIN, cookie),
    },
    {
      url: `${H5_API_HOST}/wefeed-h5api-bff/subject/download?${qs}`,
      hdrs: buildApiHeaders(playReferer, NETFILM_ORIGIN, cookie),
    },
  ];

  const sources = [];
  const hls = [];
  const dash = [];
  const captions = [];
  const seenUrls = new Set();
  let firstStreamId = "";

  for (const epObj of endpoints) {
    try {
      const r = await fetch(epObj.url, { headers: epObj.hdrs });
      if (!r.ok) continue;
      const json = await r.json().catch(() => null);
      const data = json?.data || {};

      const list = [...(data.streams || []), ...(data.downloads || [])];
      for (const s of list) {
        const u = s.url || s.playUrl || s.downloadUrl || "";
        if (!u || seenUrls.has(u)) continue;
        seenUrls.add(u);
        if (!firstStreamId && s.id) firstStreamId = String(s.id);

        const resStr = String(s.resolutions || s.resolution || "720").replace(/[^0-9]/g, "");
        const resLabel = resStr ? `${resStr}p` : "HD";
        sources.push({
          id: String(s.id || ""),
          resolution: resLabel,
          format: String(s.format || "MP4").toUpperCase(),
          url: u,
          size: String(s.size || "0"),
          duration: Number(s.duration || 0),
          codec: String(s.codecName || s.codec || "h264"),
          headers: {
            Referer: `${NETFILM_ORIGIN}/`,
            Origin: NETFILM_ORIGIN,
            "User-Agent": DESKTOP_UA,
          },
        });
      }

      for (const h of data.hls || []) {
        if (h?.url && !seenUrls.has(h.url)) {
          seenUrls.add(h.url);
          hls.push({
            id: String(h.id || ""),
            resolution: h.resolutions ? `${h.resolutions}p` : "HLS",
            format: "HLS",
            url: h.url,
            headers: { Referer: `${NETFILM_ORIGIN}/`, Origin: NETFILM_ORIGIN },
          });
        }
      }

      for (const d of data.dash || []) {
        if (d?.url && !seenUrls.has(d.url)) {
          seenUrls.add(d.url);
          dash.push({
            id: String(d.id || ""),
            resolution: d.resolutions ? `${d.resolutions}p` : "DASH",
            format: "DASH",
            url: d.url,
            headers: { Referer: `${NETFILM_ORIGIN}/`, Origin: NETFILM_ORIGIN },
          });
        }
      }

      for (const c of data.captions || []) {
        if (c?.url) captions.push(c);
      }

      if (sources.length >= 2) break;
    } catch {
      // Try next mirror endpoint
    }
  }

  return { sources, hls, dash, captions, firstStreamId, cookie, playReferer };
}

async function handleStreams(subjectId, detailPath, se, ep) {
  const result = await resolveUpstreamStreams(subjectId, detailPath, se, ep);
  return jsonRes({
    subject_id: subjectId,
    detail_path: detailPath,
    se,
    ep,
    has_resource: result.sources.length > 0 || result.hls.length > 0 || result.dash.length > 0,
    sources: result.sources,
    hls: result.hls,
    dash: result.dash,
    captions: result.captions,
  });
}

async function handleCaptions(subjectId, detailPath, se, ep) {
  const result = await resolveUpstreamStreams(subjectId, detailPath, se, ep);
  const captions = [...result.captions];

  if (captions.length === 0 && result.firstStreamId) {
    const capRes = await fetchJsonWithWebFallback(
      `/wefeed-h5-bff/web/subject/caption?format=MP4&id=${encodeURIComponent(
        result.firstStreamId
      )}&subjectId=${encodeURIComponent(subjectId)}`,
      { includeH5Api: true }
    );
    for (const c of capRes?.json?.data?.captions || []) {
      if (c?.url) captions.push(c);
    }
  }

  return jsonRes({
    subject_id: subjectId,
    count: captions.length,
    captions,
  });
}

async function handleStreamProxy(request, subjectId, detailPath, se, ep, resPref) {
  const result = await resolveUpstreamStreams(subjectId, detailPath, se, ep);
  if (!result.sources.length) {
    return jsonRes({ error: "Stream unavailable" }, 404);
  }

  const sorted = [...result.sources].sort((a, b) => {
    const ra = parseInt(a.resolution, 10) || 0;
    const rb = parseInt(b.resolution, 10) || 0;
    return rb - ra;
  });
  const chosen =
    resPref !== "best"
      ? sorted.find((s) => s.resolution.includes(resPref)) || sorted[0]
      : sorted[0];

  const upstreamHeaders = new Headers({
    "User-Agent": DESKTOP_UA,
    Referer: `${NETFILM_ORIGIN}/`,
    Origin: NETFILM_ORIGIN,
  });
  const range = request.headers.get("Range");
  if (range) upstreamHeaders.set("Range", range);

  const mediaResp = await fetch(chosen.url, { headers: upstreamHeaders });
  const outHeaders = new Headers(mediaResp.headers);
  Object.entries(STEALTH_HEADERS).forEach(([k, v]) => outHeaders.set(k, v));

  return new Response(mediaResp.body, {
    status: mediaResp.status,
    headers: outHeaders,
  });
}

// ==================== Utilities ====================

function jsonRes(obj, status = 200, cacheControl = "no-store") {
  return new Response(JSON.stringify(obj), {
    status,
    headers: {
      ...STEALTH_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": cacheControl,
    },
  });
}

async function withEdgeCache(request, ctx, ttlSeconds, producer, shouldCache = null) {
  const cache = caches.default;
  // Cache key includes only path + query (strip auth headers from edge key while ALWAYS verifying auth before entering here)
  const cacheKey = new Request(request.url, { method: "GET" });
  const hit = await cache.match(cacheKey);
  if (hit) return hit;

  const response = await producer();
  if (response.status === 200) {
    let cacheAllowed = true;
    if (shouldCache) {
      const cloned = response.clone();
      const json = await cloned.json().catch(() => null);
      cacheAllowed = Boolean(shouldCache(json));
    }
    if (cacheAllowed) {
      const clone = new Response(response.body, response);
      clone.headers.set("Cache-Control", `public, max-age=${ttlSeconds}`);
      ctx.waitUntil(cache.put(cacheKey, clone.clone()));
      return clone;
    }
  }
  return response;
}
