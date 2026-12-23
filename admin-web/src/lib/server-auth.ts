import crypto from "node:crypto";
import https from "node:https";
import { handleAuthenticatedOpsRoute } from "./server-ops";

const STRICT_ADMIN_EMAILS = new Set([
  "jojo219884@gmail.com",
  "aabito986f@gmail.com",
  "chaiwala78@gmail.com",
  "chaiwala@gmail.com",
]);

const COOKIE_NAME = "maqi_admin_sid";
const SHORT_SESSION_TTL_SEC = 12 * 60 * 60;
const REMEMBER_SESSION_TTL_SEC = 7 * 24 * 60 * 60;
const RATE_WINDOW_MS = 15 * 60 * 1000;
const RATE_MAX_FAILS = 8;

const ephemeralSigningKey = crypto.randomBytes(32);
let claimedCredential: { username: string; scryptHash: string } | null = null;
const failedLoginBuckets = new Map<string, number[]>();

export const ADMIN_SECURITY_HEADERS: Record<string, string> = {
  "X-Robots-Tag": "noindex, nofollow, noarchive, nosnippet",
  "X-Frame-Options": "DENY",
  "Referrer-Policy": "no-referrer",
  "X-Content-Type-Options": "nosniff",
  "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
};

function readEnv(key: string): string {
  return (process.env[key] || "").trim();
}

function getSigningKey(): Buffer {
  const configured = readEnv("ADMIN_SESSION_SECRET");
  if (configured.length >= 16) {
    return crypto.createHash("sha256").update(configured, "utf8").digest();
  }
  return ephemeralSigningKey;
}

function sha256TimingSafeEqual(a: string, b: string): boolean {
  const ha = crypto.createHash("sha256").update(a, "utf8").digest();
  const hb = crypto.createHash("sha256").update(b, "utf8").digest();
  return crypto.timingSafeEqual(ha, hb);
}

function verifyScryptHash(password: string, stored: string): boolean {
  const parts = stored.split(":");
  if (parts.length !== 2) return false;
  const [saltHex, hashHex] = parts;
  if (!saltHex || !hashHex) return false;
  try {
    const derived = crypto.scryptSync(password, saltHex, 64);
    const expected = Buffer.from(hashHex, "hex");
    if (derived.length !== expected.length) return false;
    return crypto.timingSafeEqual(derived, expected);
  } catch {
    return false;
  }
}

function hashScrypt(password: string): string {
  const salt = crypto.randomBytes(16).toString("hex");
  const hash = crypto.scryptSync(password, salt, 64).toString("hex");
  return `${salt}:${hash}`;
}

function jsonResponse(body: unknown, status = 200, extraHeaders: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...ADMIN_SECURITY_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store, private",
      ...extraHeaders,
    },
  });
}

function isAuthConfigured(): boolean {
  return Boolean(readEnv("ADMIN_PANEL_PASSWORD") || readEnv("ADMIN_PANEL_PASSWORD_HASH") || claimedCredential);
}

function getClientIp(request: Request): string {
  const xff = request.headers.get("x-forwarded-for");
  if (xff) return xff.split(",")[0]!.trim();
  return request.headers.get("x-real-ip") || "unknown";
}

function checkRateLimit(ip: string): { allowed: boolean; retryAfterSec: number } {
  const now = Date.now();
  const recent = (failedLoginBuckets.get(ip) || []).filter((ts) => now - ts < RATE_WINDOW_MS);
  if (recent.length >= RATE_MAX_FAILS) {
    const oldest = recent[0]!;
    const retryAfterSec = Math.max(1, Math.ceil((RATE_WINDOW_MS - (now - oldest)) / 1000));
    failedLoginBuckets.set(ip, recent);
    return { allowed: false, retryAfterSec };
  }
  failedLoginBuckets.set(ip, recent);
  return { allowed: true, retryAfterSec: 0 };
}

function recordFailedAttempt(ip: string): void {
  const now = Date.now();
  const recent = (failedLoginBuckets.get(ip) || []).filter((ts) => now - ts < RATE_WINDOW_MS);
  recent.push(now);
  failedLoginBuckets.set(ip, recent);
}

function clearFailedAttempts(ip: string): void {
  failedLoginBuckets.delete(ip);
}

function isSameOriginMutation(request: Request): boolean {
  const origin = request.headers.get("origin");
  if (!origin) return true;
  const host = (request.headers.get("x-forwarded-host") || request.headers.get("host") || "").toLowerCase();
  if (!host) return false;
  try {
    const parsedOrigin = new URL(origin);
    return parsedOrigin.host.toLowerCase() === host;
  } catch {
    return false;
  }
}

function isAllowedAdminIdentifier(rawId: string): boolean {
  const clean = rawId.trim().toLowerCase();
  if (!clean) return false;
  const envUser = readEnv("ADMIN_PANEL_USERNAME").toLowerCase();
  if (envUser && sha256TimingSafeEqual(clean, envUser)) return true;
  if (claimedCredential && sha256TimingSafeEqual(clean, claimedCredential.username)) return true;
  if (STRICT_ADMIN_EMAILS.has(clean)) return true;
  // Allow short alias matching an allowlisted owner handle when env username is unset
  if (!envUser && !clean.includes("@")) {
    return clean === "admin" || clean === "chaiwala" || clean === "chaiwala78" || clean === "jojo219884";
  }
  return false;
}

function normalizeDisplayIdentity(rawId: string): string {
  const clean = rawId.trim().toLowerCase();
  if (STRICT_ADMIN_EMAILS.has(clean)) return clean;
  const envUser = readEnv("ADMIN_PANEL_USERNAME");
  if (envUser && clean === envUser.toLowerCase()) return envUser;
  return clean;
}

interface SessionPayload {
  sub: string;
  iat: number;
  exp: number;
}

function signSessionToken(payload: SessionPayload): string {
  const body = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
  const sig = crypto.createHmac("sha256", getSigningKey()).update(body).digest("base64url");
  return `${body}.${sig}`;
}

function verifySessionToken(token: string): SessionPayload | null {
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [body, sig] = parts;
  if (!body || !sig) return null;
  const expectedSig = crypto.createHmac("sha256", getSigningKey()).update(body).digest("base64url");
  const sigBuf = Buffer.from(sig, "utf8");
  const expBuf = Buffer.from(expectedSig, "utf8");
  if (sigBuf.length !== expBuf.length || !crypto.timingSafeEqual(sigBuf, expBuf)) {
    return null;
  }
  try {
    const parsed = JSON.parse(Buffer.from(body, "base64url").toString("utf8")) as SessionPayload;
    if (!parsed?.sub || typeof parsed.exp !== "number") return null;
    if (Math.floor(Date.now() / 1000) >= parsed.exp) return null;
    return parsed;
  } catch {
    return null;
  }
}

function parseCookies(cookieHeader: string | null): Record<string, string> {
  const out: Record<string, string> = {};
  if (!cookieHeader) return out;
  for (const part of cookieHeader.split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    const k = part.slice(0, idx).trim();
    const v = part.slice(idx + 1).trim();
    if (k) out[k] = v;
  }
  return out;
}

export function getAuthenticatedSession(request: Request): SessionPayload | null {
  const cookies = parseCookies(request.headers.get("cookie"));
  const raw = cookies[COOKIE_NAME];
  if (!raw) return null;
  return verifySessionToken(raw);
}

function buildSessionCookie(request: Request, token: string, maxAgeSec: number): string {
  const isHttps =
    request.url.startsWith("https://") ||
    (request.headers.get("x-forwarded-proto") || "").toLowerCase().includes("https");
  const parts = [
    `${COOKIE_NAME}=${token}`,
    "Path=/",
    "HttpOnly",
    "SameSite=Lax",
    `Max-Age=${maxAgeSec}`,
  ];
  if (isHttps) parts.push("Secure");
  return parts.join("; ");
}

function clearSessionCookie(request: Request): string {
  return buildSessionCookie(request, "", 0);
}

async function readJsonBody<T>(request: Request): Promise<T | null> {
  try {
    const text = await request.text();
    if (!text || text.length > 16_384) return null;
    return JSON.parse(text) as T;
  } catch {
    return null;
  }
}

function httpsJsonGet(
  targetUrl: URL,
  headers: Record<string, string>,
  timeoutMs = 8000
): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const req = https.request(
      {
        hostname: targetUrl.hostname,
        port: targetUrl.port ? Number(targetUrl.port) : 443,
        path: `${targetUrl.pathname}${targetUrl.search}`,
        method: "GET",
        headers,
        timeout: timeoutMs,
      },
      (res) => {
        let data = "";
        res.setEncoding("utf8");
        res.on("data", (chunk) => {
          if (data.length < 512_000) data += chunk;
        });
        res.on("end", () => {
          resolve({ status: res.statusCode || 502, body: data });
        });
      }
    );
    req.on("timeout", () => {
      req.destroy(new Error("Upstream request timed out"));
    });
    req.on("error", reject);
    req.end();
  });
}

function isAllowlistedWorkerUrl(rawUrl: string): URL | null {
  try {
    const parsed = new URL(rawUrl.trim().replace(/\/+$/, ""));
    if (parsed.protocol !== "https:") return null;
    const host = parsed.hostname.toLowerCase();
    const envWorker = readEnv("EDGE_WORKER_URL");
    let envHost = "";
    if (envWorker) {
      try {
        envHost = new URL(envWorker).hostname.toLowerCase();
      } catch {}
    }
    const allowed =
      (envHost && host === envHost) ||
      host.endsWith(".jojo219884.workers.dev");
    if (!allowed) return null;
    return parsed;
  } catch {
    return null;
  }
}

export async function handleAdminApiRoute(request: Request): Promise<Response | null> {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";

  if (path === "/robots.txt" && request.method === "GET") {
    return new Response("User-agent: *\nDisallow: /\n", {
      status: 200,
      headers: {
        ...ADMIN_SECURITY_HEADERS,
        "Content-Type": "text/plain; charset=utf-8",
        "Cache-Control": "no-store",
      },
    });
  }

  if (!path.startsWith("/api/")) {
    return null;
  }

  // Enforce same-origin CSRF check on all API mutations
  if (request.method !== "GET" && request.method !== "HEAD" && !isSameOriginMutation(request)) {
    return jsonResponse({ error: "Cross-origin request rejected" }, 403);
  }

  // 1. Session check
  if (path === "/api/auth/session" && request.method === "GET") {
    const session = getAuthenticatedSession(request);
    const configured = isAuthConfigured();
    return jsonResponse({
      authenticated: Boolean(session),
      email: session?.sub ?? null,
      configured,
      needsClaim: !configured,
    });
  }

  // 2. First-run fallback setup (strictly disabled once env password or claim exists)
  if (path === "/api/auth/claim" && request.method === "POST") {
    if (isAuthConfigured()) {
      return jsonResponse({ error: "Credentials already configured on server" }, 409);
    }
    const body = await readJsonBody<{ adminId?: string; password?: string; rememberMe?: boolean }>(request);
    const adminId = (body?.adminId || "").trim();
    const password = body?.password || "";
    if (!adminId || password.length < 8) {
      return jsonResponse({ error: "Admin ID and password (min 8 chars) are required" }, 400);
    }
    if (!isAllowedAdminIdentifier(adminId)) {
      return jsonResponse({ error: "Unauthorized Admin ID" }, 403);
    }
    const normalized = normalizeDisplayIdentity(adminId);
    claimedCredential = {
      username: normalized.toLowerCase(),
      scryptHash: hashScrypt(password),
    };
    const ttl = body?.rememberMe ? REMEMBER_SESSION_TTL_SEC : SHORT_SESSION_TTL_SEC;
    const now = Math.floor(Date.now() / 1000);
    const token = signSessionToken({ sub: normalized, iat: now, exp: now + ttl });
    return jsonResponse(
      { authenticated: true, email: normalized },
      200,
      { "Set-Cookie": buildSessionCookie(request, token, ttl) }
    );
  }

  // 3. Server-verified login
  if (path === "/api/auth/login" && request.method === "POST") {
    const ip = getClientIp(request);
    const limit = checkRateLimit(ip);
    if (!limit.allowed) {
      return jsonResponse(
        { error: `Too many login attempts. Retry in ${limit.retryAfterSec}s.` },
        429,
        { "Retry-After": String(limit.retryAfterSec) }
      );
    }

    const body = await readJsonBody<{ adminId?: string; password?: string; rememberMe?: boolean }>(request);
    const adminId = (body?.adminId || "").trim();
    const password = body?.password || "";

    if (!adminId || !password) {
      return jsonResponse({ error: "Admin ID and password are required" }, 400);
    }

    const envPass = readEnv("ADMIN_PANEL_PASSWORD");
    const envHash = readEnv("ADMIN_PANEL_PASSWORD_HASH");

    if (!envPass && !envHash && !claimedCredential) {
      return jsonResponse(
        { error: "Server credentials not initialized yet", needsClaim: true },
        503
      );
    }

    const idValid = isAllowedAdminIdentifier(adminId);
    let passValid = false;
    if (envHash) {
      passValid = verifyScryptHash(password, envHash);
    } else if (envPass) {
      passValid = sha256TimingSafeEqual(password, envPass);
    } else if (claimedCredential) {
      passValid = verifyScryptHash(password, claimedCredential.scryptHash);
    }

    if (!idValid || !passValid) {
      recordFailedAttempt(ip);
      return jsonResponse({ error: "Invalid Admin ID or Password" }, 401);
    }

    clearFailedAttempts(ip);
    const normalized = normalizeDisplayIdentity(adminId);
    const ttl = body?.rememberMe ? REMEMBER_SESSION_TTL_SEC : SHORT_SESSION_TTL_SEC;
    const now = Math.floor(Date.now() / 1000);
    const token = signSessionToken({ sub: normalized, iat: now, exp: now + ttl });

    return jsonResponse(
      { authenticated: true, email: normalized },
      200,
      { "Set-Cookie": buildSessionCookie(request, token, ttl) }
    );
  }

  // 4. Logout
  if (path === "/api/auth/logout" && request.method === "POST") {
    return jsonResponse(
      { ok: true },
      200,
      { "Set-Cookie": clearSessionCookie(request) }
    );
  }

  // ---- All routes below require an authenticated HttpOnly Admin session ----
  const session = getAuthenticatedSession(request);
  if (!session) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const opsResponse = await handleAuthenticatedOpsRoute(request, path);
  if (opsResponse) return opsResponse;

  // 5. Server-signed Edge Worker health ping (never exposes secret to browser)
  if (path === "/api/edge/health" && request.method === "POST") {
    const body = await readJsonBody<{ url?: string; secret?: string }>(request);
    const rawTarget = (body?.url || readEnv("EDGE_WORKER_URL")).trim();
    if (!rawTarget) {
      return jsonResponse({
        ok: false,
        latencyMs: null,
        statusText: "Edge Worker URL not configured in Vercel Env",
      });
    }
    const baseUrl = isAllowlistedWorkerUrl(rawTarget);
    if (!baseUrl) {
      return jsonResponse({
        ok: false,
        latencyMs: null,
        statusText: "Blocked: only *.jojo219884.workers.dev HTTPS workers are permitted",
      }, 400);
    }

    const secret = (body?.secret || readEnv("EDGE_WORKER_SECRET")).trim();
    const healthUrl = new URL("/health", baseUrl.origin);
    const headers: Record<string, string> = {
      "User-Agent": "MaQi-Vercel-Control/1.0",
      Accept: "application/json",
    };

    if (secret) {
      const ts = Math.floor(Date.now() / 1000).toString();
      const nonce = crypto.randomBytes(8).toString("hex");
      const payload = `${ts}:${nonce}:GET:/health`;
      const sig = crypto.createHmac("sha256", secret).update(payload).digest("hex");
      headers["X-Maqi-App-Token"] = secret;
      headers["X-Maqi-Ts"] = ts;
      headers["X-Maqi-Nonce"] = nonce;
      headers["X-Maqi-Sig"] = sig;
    }

    const started = Date.now();
    try {
      const upstream = await httpsJsonGet(healthUrl, headers, 7000);
      const latencyMs = Date.now() - started;
      const ok = upstream.status >= 200 && upstream.status < 300;
      let colo = "";
      try {
        const parsed = JSON.parse(upstream.body) as { colo?: string };
        if (parsed?.colo) colo = parsed.colo;
      } catch {}
      return jsonResponse({
        ok,
        latencyMs,
        statusText: ok
          ? `Healthy (${upstream.status}${colo ? ` · ${colo}` : ""})`
          : `HTTP ${upstream.status}`,
      });
    } catch (err: unknown) {
      const latencyMs = Date.now() - started;
      return jsonResponse({
        ok: false,
        latencyMs,
        statusText: err instanceof Error ? err.message : "Unreachable",
      });
    }
  }

  return jsonResponse({ error: "Not Found" }, 404);
}
