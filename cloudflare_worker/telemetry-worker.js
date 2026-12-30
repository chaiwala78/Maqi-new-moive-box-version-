/**
 * MaQi Edge Telemetry Worker (Cloudflare D1 backed)
 * - Zero hardcoded secrets: reads env.APP_SECURITY_KEY, env.ADMIN_METRICS_KEY, env.DB
 * - Anti-browser / anti-scraper gate: returns plain 404 Not Found
 * - POST /ping: Android HMAC-SHA256 signed heartbeat -> D1 upsert (devices + daily_active)
 * - GET /metrics: Strictly X-Admin-Metrics-Key authenticated -> live SQL aggregations
 * - GET /health: Authenticated health probe (Admin key OR Android HMAC)
 */

const MAX_SKEW_SEC = 300;
const MAX_BODY_BYTES = 8192;

function notFound() {
  return new Response("Not Found", {
    status: 404,
    headers: {
      "Content-Type": "text/plain; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

function jsonResp(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store, private",
      "X-Content-Type-Options": "nosniff",
      "X-Robots-Tag": "noindex, nofollow, noarchive",
      ...extraHeaders,
    },
  });
}

function isBrowserOrScraperProbe(request) {
  const ua = (request.headers.get("user-agent") || "").toLowerCase();
  const accept = (request.headers.get("accept") || "").toLowerCase();
  if (
    request.headers.has("sec-fetch-mode") ||
    request.headers.has("sec-fetch-site") ||
    request.headers.has("sec-fetch-dest") ||
    request.headers.has("sec-ch-ua") ||
    request.headers.has("upgrade-insecure-requests")
  ) {
    return true;
  }
  if (accept.includes("text/html") || accept.includes("application/xhtml")) {
    return true;
  }
  if (
    ua.includes("mozilla/") ||
    ua.includes("chrome/") ||
    ua.includes("safari/") ||
    ua.includes("firefox/") ||
    ua.includes("edg/") ||
    ua.includes("curl/") ||
    ua.includes("wget/") ||
    ua.includes("python-requests") ||
    ua.includes("postman")
  ) {
    return true;
  }
  return false;
}

function timingSafeEqualStr(a, b) {
  const enc = new TextEncoder();
  const ab = enc.encode(String(a || ""));
  const bb = enc.encode(String(b || ""));
  const len = Math.max(ab.length, bb.length);
  if (len === 0) return false;
  let diff = ab.length ^ bb.length;
  for (let i = 0; i < len; i++) {
    diff |= (ab[i] || 0) ^ (bb[i] || 0);
  }
  return diff === 0;
}

async function computeHmacHex(secret, payload) {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(payload));
  const bytes = new Uint8Array(sig);
  let hex = "";
  for (let i = 0; i < bytes.length; i++) {
    hex += bytes[i].toString(16).padStart(2, "0");
  }
  return hex;
}

async function verifyAndroidHmac(request, env, method, pathname) {
  const secret = (env.APP_SECURITY_KEY || "").trim();
  if (!secret) return false;

  const token = (request.headers.get("x-maqi-app-token") || "").trim();
  const ts = (request.headers.get("x-maqi-ts") || "").trim();
  const nonce = (request.headers.get("x-maqi-nonce") || "").trim();
  const sig = (request.headers.get("x-maqi-sig") || "").trim().toLowerCase();

  if (!token || !ts || !nonce || !sig) return false;
  if (!timingSafeEqualStr(token, secret)) return false;

  const tsNum = Number(ts);
  if (!Number.isFinite(tsNum) || !/^\d{9,12}$/.test(ts)) return false;
  const nowSec = Math.floor(Date.now() / 1000);
  if (Math.abs(nowSec - tsNum) > MAX_SKEW_SEC) return false;
  if (!/^[a-f0-9]{8,64}$/i.test(nonce)) return false;

  const normalizedPath = pathname.replace(/\/+$/, "") || "/";
  const expected = await computeHmacHex(
    secret,
    `${ts}:${nonce}:${method.toUpperCase()}:${normalizedPath}`
  );
  return timingSafeEqualStr(sig, expected);
}

function verifyAdminKey(request, env) {
  const expected = (env.ADMIN_METRICS_KEY || "").trim();
  if (!expected) return false;
  const provided = (request.headers.get("x-admin-metrics-key") || "").trim();
  if (!provided) return false;
  return timingSafeEqualStr(provided, expected);
}

function isEmulatorModel(model, isEmulatorFlag) {
  if (isEmulatorFlag === true) return true;
  const m = String(model || "").trim().toLowerCase();
  if (!m) return false;
  return (
    m.includes("sdk_gphone") ||
    m.includes("removed_emulator") ||
    m.includes("emulator") ||
    m.includes("android sdk built for") ||
    m.includes("vbox86") ||
    m.includes("goldfish") ||
    m.includes("ranchu") ||
    (m.includes("google") && m.includes("sdk"))
  );
}

function sanitizeText(val, maxLen, fallback = "") {
  const s = String(val ?? "").replace(/[\u0000-\u001F\u007F]/g, " ").trim();
  return s ? s.slice(0, maxLen) : fallback;
}

function formatAndroidOsLabel(androidRelease, androidVersion) {
  const match = String(androidRelease || "").match(/Android\s+([^\s(]+)/i);
  if (match && match[1]) return `Android ${match[1]}`;
  const api = Number(androidVersion || 0);
  const map = {
    36: "Android 16",
    35: "Android 15",
    34: "Android 14",
    33: "Android 13",
    32: "Android 12L",
    31: "Android 12",
    30: "Android 11",
    29: "Android 10",
    28: "Android 9",
    27: "Android 8.1",
    26: "Android 8.0",
    25: "Android 7.1",
    24: "Android 7.0",
  };
  if (map[api]) return map[api];
  return api > 0 ? `API ${api}` : "Android";
}

function toUtcDay(ms) {
  return new Date(ms).toISOString().slice(0, 10);
}

async function handlePing(request, env) {
  const contentLen = Number(request.headers.get("content-length") || 0);
  if (contentLen > MAX_BODY_BYTES) {
    return jsonResp({ error: "Payload too large" }, 413);
  }

  const rawText = await request.text();
  if (!rawText || rawText.length > MAX_BODY_BYTES) {
    return jsonResp({ error: "Invalid payload" }, 400);
  }

  let body;
  try {
    body = JSON.parse(rawText);
  } catch {
    return jsonResp({ error: "Malformed JSON" }, 400);
  }

  const deviceId = sanitizeText(body?.deviceId, 96, "");
  if (!deviceId || !/^[a-zA-Z0-9._:-]{6,96}$/.test(deviceId)) {
    return jsonResp({ error: "Invalid deviceId" }, 400);
  }

  const deviceModel = sanitizeText(body?.deviceModel, 100, "Unknown Android");
  if (isEmulatorModel(deviceModel, body?.isEmulator)) {
    return jsonResp({ ok: true, skipped: "emulator" }, 200);
  }

  const now = Date.now();
  const isGuest = body?.isGuest === false ? 0 : 1;
  const uid = isGuest === 0 ? sanitizeText(body?.uid, 128, "") : "";
  const androidVersion = Math.max(0, Math.min(99, Math.floor(Number(body?.androidVersion || 0))));
  const androidRelease = sanitizeText(
    body?.androidRelease,
    64,
    androidVersion > 0 ? `Android API ${androidVersion}` : "Android"
  );
  const appVersion = sanitizeText(body?.appVersion, 32, "unknown");
  const appVersionCode = Math.max(0, Math.min(999999, Math.floor(Number(body?.appVersionCode || 0))));
  const country = sanitizeText(request.cf?.country || body?.country || "XX", 8, "XX").toUpperCase();

  const rawFirstSeen = Number(body?.firstSeenAt || now);
  const firstSeenAt =
    Number.isFinite(rawFirstSeen) && rawFirstSeen > 1577836800000 && rawFirstSeen <= now + 86400000
      ? Math.floor(rawFirstSeen)
      : now;
  const lastActiveDay = toUtcDay(now);

  const existing = await env.DB.prepare(
    `SELECT is_guest, uid, app_version, app_version_code, last_active_day, country
     FROM devices WHERE device_id = ?`
  ).bind(deviceId).first();

  if (existing) {
    const sameDay = existing.last_active_day === lastActiveDay;
    const sameGuest = Number(existing.is_guest) === isGuest;
    const sameVersion = existing.app_version === appVersion && Number(existing.app_version_code) === appVersionCode;
    const sameUid = isGuest === 1 || !uid || existing.uid === uid;
    if (sameDay && sameGuest && sameVersion && sameUid) {
      // Zero D1 writes for duplicate same-day pings!
      return jsonResp({ ok: true, country, day: lastActiveDay, skipped: "deduped" }, 200);
    }

    const nextCountry = country !== "XX" ? country : (existing.country || "XX");
    const nextUid = isGuest === 0 && uid ? uid : (existing.uid || "");
    const stmts = [
      env.DB.prepare(
        `UPDATE devices SET
          is_guest = ?,
          uid = ?,
          device_model = ?,
          android_version = ?,
          android_release = ?,
          app_version = ?,
          app_version_code = ?,
          country = ?,
          last_active_at = ?,
          last_active_day = ?,
          app_opens = app_opens + 1
         WHERE device_id = ?`
      ).bind(
        isGuest,
        nextUid,
        deviceModel,
        androidVersion,
        androidRelease,
        appVersion,
        appVersionCode,
        nextCountry,
        now,
        lastActiveDay,
        deviceId
      ),
    ];
    if (!sameDay) {
      stmts.push(
        env.DB.prepare(
          `INSERT OR IGNORE INTO daily_active (day_key, device_id, is_guest) VALUES (?, ?, ?)`
        ).bind(lastActiveDay, deviceId, isGuest)
      );
    } else if (!sameGuest && isGuest === 0) {
      stmts.push(
        env.DB.prepare(
          `UPDATE daily_active SET is_guest = 0 WHERE day_key = ? AND device_id = ?`
        ).bind(lastActiveDay, deviceId)
      );
    }
    await env.DB.batch(stmts);
    return jsonResp({ ok: true, country: nextCountry, day: lastActiveDay }, 200);
  }

  const insertRes = await env.DB.prepare(
    `INSERT OR IGNORE INTO devices (
      device_id, is_guest, uid, device_model, android_version, android_release,
      app_version, app_version_code, country, first_seen_at, last_active_at, last_active_day, app_opens
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)`
  ).bind(
    deviceId,
    isGuest,
    uid,
    deviceModel,
    androidVersion,
    androidRelease,
    appVersion,
    appVersionCode,
    country,
    firstSeenAt,
    now,
    lastActiveDay
  ).run();

  const newFollowups = [
    env.DB.prepare(
      `INSERT OR IGNORE INTO daily_active (day_key, device_id, is_guest) VALUES (?, ?, ?)`
    ).bind(lastActiveDay, deviceId, isGuest),
  ];
  if (Number(insertRes?.meta?.changes || 0) === 1) {
    newFollowups.push(
      env.DB.prepare(
        `INSERT INTO meta_counters (key, val) VALUES ('total_installs', 1)
         ON CONFLICT(key) DO UPDATE SET val = val + 1`
      )
    );
  }
  await env.DB.batch(newFollowups);

  return jsonResp({ ok: true, country, day: lastActiveDay }, 200);
}

async function handleMetrics(env) {
  const started = Date.now();
  const now = Date.now();
  const ms30m = 30 * 60 * 1000;
  const ms24h = 24 * 60 * 60 * 1000;
  const ms7d = 7 * 24 * 60 * 60 * 1000;

  const t30m = now - ms30m;
  const t24h = now - ms24h;
  const t7d = now - ms7d;
  const oldestDayKey = toUtcDay(now - 6 * ms24h);
  const oldestDayStart = Date.parse(`${oldestDayKey}T00:00:00.000Z`);

  const [
    summaryRes,
    versionsRes,
    modelsRes,
    osRes,
    countriesRes,
    dailyActiveRes,
    dailyInstallsRes,
    recentRes,
  ] = await env.DB.batch([
    env.DB.prepare(
      `SELECT
        COUNT(*) AS totalDevices,
        COALESCE(SUM(CASE WHEN is_guest = 1 THEN 1 ELSE 0 END), 0) AS guestDevices,
        COALESCE(SUM(CASE WHEN is_guest = 0 THEN 1 ELSE 0 END), 0) AS signedInDevices,
        COALESCE(SUM(CASE WHEN last_active_at >= ? THEN 1 ELSE 0 END), 0) AS activeNowCount,
        COALESCE(SUM(CASE WHEN last_active_at >= ? THEN 1 ELSE 0 END), 0) AS activeTodayCount,
        COALESCE(SUM(CASE WHEN last_active_at >= ? THEN 1 ELSE 0 END), 0) AS active7dCount,
        COALESCE(SUM(CASE WHEN first_seen_at >= ? THEN 1 ELSE 0 END), 0) AS newTodayCount
      FROM devices`
    ).bind(t30m, t24h, t7d, t24h),
    env.DB.prepare(
      `SELECT app_version, MAX(app_version_code) AS code, COUNT(*) AS count
       FROM devices
       GROUP BY app_version
       ORDER BY code DESC, count DESC
       LIMIT 20`
    ),
    env.DB.prepare(
      `SELECT device_model AS model, COUNT(*) AS count
       FROM devices
       GROUP BY device_model
       ORDER BY count DESC
       LIMIT 8`
    ),
    env.DB.prepare(
      `SELECT android_release, android_version, COUNT(*) AS count
       FROM devices
       GROUP BY android_release, android_version`
    ),
    env.DB.prepare(
      `SELECT COALESCE(NULLIF(country, ''), 'XX') AS country, COUNT(*) AS count
       FROM devices
       GROUP BY country
       ORDER BY count DESC
       LIMIT 10`
    ),
    env.DB.prepare(
      `SELECT
        day_key,
        COUNT(*) AS total,
        COALESCE(SUM(CASE WHEN is_guest = 1 THEN 1 ELSE 0 END), 0) AS guests,
        COALESCE(SUM(CASE WHEN is_guest = 0 THEN 1 ELSE 0 END), 0) AS registered
      FROM daily_active
      WHERE day_key >= ?
      GROUP BY day_key`
    ).bind(oldestDayKey),
    env.DB.prepare(
      `SELECT strftime('%Y-%m-%d', first_seen_at / 1000, 'unixepoch') AS day_key, COUNT(*) AS installs
       FROM devices
       WHERE first_seen_at >= ?
       GROUP BY day_key`
    ).bind(oldestDayStart),
    env.DB.prepare(
      `SELECT
        device_id, is_guest, uid, device_model, android_version, android_release,
        app_version, app_version_code, country, first_seen_at, last_active_at, last_active_day, app_opens
      FROM devices
      ORDER BY last_active_at DESC
      LIMIT 300`
    ),
  ]);

  const s = summaryRes.results?.[0] || {};
  const totalDevices = Number(s.totalDevices || 0);
  const guestDevices = Number(s.guestDevices || 0);
  const signedInDevices = Number(s.signedInDevices || 0);
  const guestPercentage = totalDevices > 0 ? Math.round((guestDevices / totalDevices) * 100) : 0;

  const versionBreakdown = (versionsRes.results || []).map((r) => {
    const count = Number(r.count || 0);
    return {
      version: `v${r.app_version || "unknown"}`,
      code: Number(r.code || 0),
      count,
      pct: totalDevices > 0 ? Math.round((count / totalDevices) * 100) : 0,
    };
  });

  const topModels = (modelsRes.results || []).map((r) => ({
    model: String(r.model || "Unknown"),
    count: Number(r.count || 0),
  }));

  const osMap = new Map();
  for (const r of osRes.results || []) {
    const label = formatAndroidOsLabel(r.android_release, r.android_version);
    osMap.set(label, (osMap.get(label) || 0) + Number(r.count || 0));
  }
  const osBreakdown = Array.from(osMap.entries())
    .map(([os, count]) => ({ os, count }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 8);

  const countryBreakdown = (countriesRes.results || []).map((r) => ({
    country: String(r.country || "XX"),
    count: Number(r.count || 0),
  }));

  const dailyMap = new Map();
  for (const r of dailyActiveRes.results || []) {
    dailyMap.set(String(r.day_key), {
      total: Number(r.total || 0),
      guests: Number(r.guests || 0),
      registered: Number(r.registered || 0),
    });
  }
  const installMap = new Map();
  for (const r of dailyInstallsRes.results || []) {
    installMap.set(String(r.day_key), Number(r.installs || 0));
  }

  const dailyTrend = [];
  for (let offset = 6; offset >= 0; offset--) {
    const dayDate = new Date(now - offset * ms24h);
    const dayKey = toUtcDay(dayDate.getTime());
    const bucket = dailyMap.get(dayKey) || { total: 0, guests: 0, registered: 0 };
    const name =
      offset === 0
        ? "Today"
        : dayDate.toLocaleDateString("en-US", {
            weekday: "short",
            month: "short",
            day: "numeric",
            timeZone: "UTC",
          });
    dailyTrend.push({
      name,
      dayKey,
      total: bucket.total,
      guests: bucket.guests,
      registered: bucket.registered,
      newInstalls: installMap.get(dayKey) || 0,
    });
  }

  const allDevices = (recentRes.results || []).map((r) => ({
    deviceId: String(r.device_id),
    isGuest: Number(r.is_guest) !== 0,
    ...(r.uid ? { uid: String(r.uid) } : {}),
    deviceModel: String(r.device_model || "Unknown Android"),
    androidVersion: Number(r.android_version || 0),
    androidRelease: String(r.android_release || "Android"),
    appVersion: String(r.app_version || "unknown"),
    appVersionCode: Number(r.app_version_code || 0),
    country: String(r.country || "XX"),
    firstSeenAt: Number(r.first_seen_at || 0),
    lastActiveTimestamp: Number(r.last_active_at || 0),
    lastActiveDay: String(r.last_active_day || ""),
    appOpens: Number(r.app_opens || 1),
    source: "d1",
  }));

  return jsonResp({
    totalDevices,
    guestDevices,
    signedInDevices,
    guestPercentage,
    activeNowCount: Number(s.activeNowCount || 0),
    activeTodayCount: Number(s.activeTodayCount || 0),
    active7dCount: Number(s.active7dCount || 0),
    newTodayCount: Number(s.newTodayCount || 0),
    versionBreakdown,
    topModels,
    osBreakdown,
    countryBreakdown,
    dailyTrend,
    recentDevices: allDevices.slice(0, 30),
    allDevices,
    rtdbCount: 0,
    firestoreCount: 0,
    telemetrySource: "cloudflare-d1",
    d1LatencyMs: Date.now() - started,
    rtdbLatencyMs: Date.now() - started,
  });
}

export default {
  async fetch(request, env, ctx) {
    if (isBrowserOrScraperProbe(request)) {
      return notFound();
    }

    const url = new URL(request.url);
    const pathname = url.pathname.replace(/\/+$/, "") || "/";

    if (pathname === "/health" && request.method === "GET") {
      const okAdmin = verifyAdminKey(request, env);
      const okApp = okAdmin ? true : await verifyAndroidHmac(request, env, "GET", pathname);
      if (!okApp) return notFound();
      return jsonResp({
        status: "ok",
        colo: request.cf?.colo || "",
        db: env.DB ? "d1" : "missing",
      });
    }

    if (pathname === "/ping" && request.method === "POST") {
      const ok = await verifyAndroidHmac(request, env, "POST", pathname);
      if (!ok) return notFound();
      try {
        return await handlePing(request, env);
      } catch (err) {
        return jsonResp({ error: "Telemetry write failed" }, 500);
      }
    }

    if (pathname === "/stats" && request.method === "GET") {
      const cache = typeof caches !== "undefined" ? caches.default : null;
      const cacheKey = new Request(`${url.origin}/stats`, { method: "GET" });
      if (cache) {
        const cached = await cache.match(cacheKey);
        if (cached) return cached;
      }
      try {
        const todayKey = toUtcDay(Date.now());
        const [totalRes, activeRes] = await env.DB.batch([
          env.DB.prepare(`SELECT val FROM meta_counters WHERE key = 'total_installs'`),
          env.DB.prepare(`SELECT COUNT(*) AS activeToday FROM daily_active WHERE day_key = ?`).bind(todayKey),
        ]);
        let totalInstalls = Number(totalRes?.results?.[0]?.val ?? -1);
        if (totalInstalls < 0) {
          const fallbackRow = await env.DB.prepare(`SELECT COUNT(*) AS c FROM devices`).first();
          totalInstalls = Number(fallbackRow?.c || 0);
        }
        const activeToday = Number(activeRes?.results?.[0]?.activeToday || 0);
        const resp = jsonResp(
          { totalInstalls, activeToday },
          200,
          { "Cache-Control": "public, max-age=300, s-maxage=1800" }
        );
        if (cache && ctx && typeof ctx.waitUntil === "function") {
          ctx.waitUntil(cache.put(cacheKey, resp.clone()));
        }
        return resp;
      } catch (err) {
        return jsonResp({ error: "Stats query failed" }, 500);
      }
    }

    if (pathname === "/metrics" && request.method === "GET") {
      if (!verifyAdminKey(request, env)) return notFound();
      try {
        return await handleMetrics(env);
      } catch (err) {
        return jsonResp({ error: "Metrics query failed" }, 500);
      }
    }

    if (pathname.startsWith("/device/") && request.method === "DELETE") {
      if (!verifyAdminKey(request, env)) return notFound();
      const deviceId = decodeURIComponent(pathname.slice("/device/".length)).trim();
      if (!/^[a-zA-Z0-9._:-]{6,96}$/.test(deviceId)) {
        return jsonResp({ error: "Invalid deviceId" }, 400);
      }
      const delRes = await env.DB.prepare("DELETE FROM devices WHERE device_id = ?").bind(deviceId).run();
      const cleanup = [
        env.DB.prepare("DELETE FROM daily_active WHERE device_id = ?").bind(deviceId),
      ];
      if (Number(delRes?.meta?.changes || 0) === 1) {
        cleanup.push(
          env.DB.prepare(
            "UPDATE meta_counters SET val = CASE WHEN val > 0 THEN val - 1 ELSE 0 END WHERE key = 'total_installs'"
          )
        );
      }
      await env.DB.batch(cleanup);
      return jsonResp({ ok: true, deleted: deviceId });
    }

    return notFound();
  },
};
