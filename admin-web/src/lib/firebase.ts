import { initializeApp, getApps, getApp } from "firebase/app";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signOut,
  onAuthStateChanged,
  sendPasswordResetEmail,
  type User,
} from "firebase/auth";
import {
  getFirestore,
  collection,
  getDocs,
  doc,
  getDoc,
  setDoc,
  addDoc,
  query,
  limit,
  orderBy,
  deleteDoc,
} from "firebase/firestore";
import { getDatabase, ref, get, set as rtdbSet } from "firebase/database";
import type { AdNetworkMode, AdsConfig, AppUpdateConfig, RemoteConfig } from "@/services/remote-config";
import { ADS_CONFIG_DEFAULTS, APP_UPDATE_DEFAULTS, REMOTE_CONFIG_DEFAULTS } from "@/services/remote-config";

export const firebaseConfig = {
  apiKey: "AIzaSyCZhnBVJgDGGaDxMlLjGwwaF8h6-V3xIxU",
  authDomain: "maqi-f2c36.firebaseapp.com",
  projectId: "maqi-f2c36",
  storageBucket: "maqi-f2c36.firebasestorage.app",
  databaseURL: "https://maqi-f2c36-default-rtdb.asia-southeast1.firebasedatabase.app",
  appId: "1:682920398064:android:405cca4fe3b685c43a0635",
};

export const app = getApps().length === 0 ? initializeApp(firebaseConfig) : getApp();
export const auth = getAuth(app);
export const db = getFirestore(app);
export const rtdb = getDatabase(app);
export const googleProvider = new GoogleAuthProvider();

export async function loginWithEmailPassword(email: string, password: string): Promise<User> {
  return (await signInWithEmailAndPassword(auth, email, password)).user;
}
export async function registerWithEmailPassword(email: string, password: string): Promise<User> {
  return (await createUserWithEmailAndPassword(auth, email, password)).user;
}
export async function loginWithGoogle(): Promise<User> {
  return (await signInWithPopup(auth, googleProvider)).user;
}
export async function logoutUser(): Promise<void> {
  await signOut(auth);
}
export { onAuthStateChanged };

/** Ask the admin to grant Firebase Remote Config access via Google; token kept in this tab only. */
export async function requestRemoteConfigGoogleAuth(): Promise<string | null> {
  const provider = new GoogleAuthProvider();
  provider.addScope("https://www.googleapis.com/auth/firebase.remoteconfig");
  const result = await signInWithPopup(auth, provider);
  const token = GoogleAuthProvider.credentialFromResult(result)?.accessToken ?? null;
  if (token) sessionStorage.setItem("maqi_google_access_token", token);
  return token;
}

/** Google OAuth access token saved for this browser session only (never hardcoded). */
export function getSavedGoogleAccessToken(): string | null {
  if (typeof window === "undefined") return null;
  try {
    return sessionStorage.getItem("maqi_google_access_token");
  } catch {
    return null;
  }
}

export const ADMIN_EMAILS = [
  "jojo219884@gmail.com",
  "aabito986f@gmail.com",
  "chaiwala78@gmail.com",
  "chaiwala@gmail.com",
];

export const ADMIN_OWNER_EMAIL = "jojo219884@gmail.com";

export function isUserAdmin(email?: string | null): boolean {
  if (!email) return false;
  const clean = email.toLowerCase().trim();
  return ADMIN_EMAILS.some((e) => e.toLowerCase() === clean);
}

export interface RegisteredAppUser {
  uid: string;
  displayName: string;
  email: string;
  phoneNumber?: string;
  providers: ("password" | "google.com")[];
  photoUrl?: string;
  themeColor?: string;
  bio?: string;
  createdAt: string;
  lastActive: string;
  createdAtMs?: number;
  lastActiveMs?: number;
  historyCount?: number;
  watchlistCount?: number;
  isOnline?: boolean;
  disabled?: boolean;
}

export async function sendUserPasswordReset(email: string): Promise<void> {
  await sendPasswordResetEmail(auth, email);
}

export async function deleteUserFromDatabase(uid: string): Promise<void> {
  const userDoc = doc(db, "users", uid);
  await deleteDoc(userDoc);
}

export async function toggleUserAccountDisabled(
  uid: string,
  disabled: boolean
): Promise<void> {
  const userDoc = doc(db, "users", uid);
  await setDoc(
    userDoc,
    { disabled, disabledAt: new Date().toISOString() },
    { merge: true }
  );
}

export async function createNewUserInDatabase(
  email: string,
  displayName?: string
): Promise<RegisteredAppUser> {
  const newUid = "usr_" + Math.random().toString(36).substring(2, 12) + Date.now().toString(36);
  const now = new Date();
  const formattedDate = `${now.getDate()} ${now.toLocaleString("en-US", { month: "short" })} ${now.getFullYear()}`;

  const newUser: RegisteredAppUser = {
    uid: newUid,
    displayName: displayName?.trim() || email.split("@")[0] || email,
    email: email.trim(),
    providers: ["password"],
    createdAt: formattedDate,
    lastActive: formattedDate,
    createdAtMs: now.getTime(),
    lastActiveMs: now.getTime(),
    disabled: false,
  };

  await setDoc(doc(db, "users", newUid), {
    ...newUser,
    createdAtIso: now.toISOString(),
    lastActiveIso: now.toISOString(),
  });

  return newUser;
}

function formatEpoch(ms?: number | string): string {
  if (!ms) return "Recent";
  const num = typeof ms === "number" ? ms : Number(ms);
  if (!Number.isFinite(num) || num <= 0) return String(ms).slice(0, 16);
  const d = new Date(num);
  return `${d.getDate()} ${d.toLocaleString("en-US", { month: "short" })} ${d.getFullYear()}`;
}

export interface UsersFetchResult {
  users: RegisteredAppUser[];
  permissionError?: string;
}

function parseTimestampMs(raw?: unknown): number {
  if (!raw) return 0;
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  if (typeof raw === "object" && raw !== null && typeof (raw as { toMillis?: () => number }).toMillis === "function") {
    return (raw as { toMillis: () => number }).toMillis();
  }
  const num = Number(raw);
  if (Number.isFinite(num) && num > 0) return num;
  const parsed = Date.parse(String(raw));
  return Number.isFinite(parsed) ? parsed : 0;
}

export async function fetchRegisteredUsers(): Promise<UsersFetchResult> {
  const users: RegisteredAppUser[] = [];
  try {
    const usersCol = collection(db, "users");
    const snapshot = await getDocs(query(usersCol, limit(500)));

    snapshot.forEach((docSnap) => {
      const data = docSnap.data();
      const uid = docSnap.id;
      const email = data.email || "No email";
      const explicitProviders: ("password" | "google.com")[] = [];
      if (Array.isArray(data.providers)) {
        for (const p of data.providers) {
          if (p === "google.com" || p === "password") explicitProviders.push(p);
        }
      } else if (data.provider === "google.com" || data.authProvider === "google") {
        explicitProviders.push("google.com");
      } else if (data.provider === "password" || data.authProvider === "password") {
        explicitProviders.push("password");
      }
      const isGoogleInferred =
        explicitProviders.length === 0 &&
        (email.toLowerCase().endsWith("@gmail.com") ||
          (typeof (data.photoUrl || data.photoURL) === "string" &&
            (data.photoUrl || data.photoURL).includes("googleusercontent.com")));
      const providers: ("password" | "google.com")[] =
        explicitProviders.length > 0
          ? explicitProviders
          : isGoogleInferred
          ? ["google.com"]
          : ["password"];

      const createdAtMs = parseTimestampMs(data.createdAt || data.createdAtIso);
      const lastActiveMs = parseTimestampMs(data.lastLoginAt || data.updatedAt || data.lastActive || data.lastActiveIso);

      users.push({
        uid,
        displayName: data.displayName || data.name || email.split("@")[0],
        email,
        providers,
        photoUrl: data.photoUrl || data.photoURL || "",
        themeColor: data.avatarThemeColor || data.themeColor || "#E50914",
        bio: data.bioStatus || data.bio || "",
        createdAt: createdAtMs > 0 ? formatEpoch(createdAtMs) : formatEpoch(data.createdAt || data.createdAtIso),
        lastActive: lastActiveMs > 0 ? formatEpoch(lastActiveMs) : formatEpoch(data.lastLoginAt || data.updatedAt || data.lastActive),
        createdAtMs,
        lastActiveMs,
        historyCount: Array.isArray(data.watchHistory) ? data.watchHistory.length : (data.historyCount || 0),
        watchlistCount: Array.isArray(data.watchlist) ? data.watchlist.length : (data.watchlistCount || 0),
        disabled: Boolean(data.disabled),
      });
    });
    return { users };
  } catch (err: any) {
    const msg = err?.message || "Failed to read users";
    console.warn("Firestore user fetch notice:", msg);
    return {
      users: [],
      permissionError: msg.toLowerCase().includes("permission")
        ? "Sign in with your Firebase Admin Google account to view Firestore users."
        : msg,
    };
  }
}

export interface DeviceRecord {
  deviceId: string;
  isGuest: boolean;
  uid?: string;
  deviceModel: string;
  androidVersion?: number;
  androidRelease: string;
  appVersion: string;
  appVersionCode: number;
  country?: string;
  appOpens?: number;
  firstSeenAt: number;
  lastActiveTimestamp: number;
  lastActiveDay?: string;
  source: "rtdb" | "firestore" | "both" | "d1";
}

export interface DailyActivityPoint {
  name: string;
  dayKey: string;
  total: number;
  guests: number;
  registered: number;
  newInstalls: number;
}

export interface DeviceTelemetryStats {
  totalDevices: number;
  guestDevices: number;
  signedInDevices: number;
  guestPercentage: number;
  activeNowCount: number; // last 30 mins
  activeTodayCount: number; // last 24h
  active7dCount: number; // last 7 days
  newTodayCount: number; // installed last 24h
  registeredAccountsCount: number;
  versionBreakdown: Array<{ version: string; code: number; count: number; pct: number }>;
  topModels: Array<{ model: string; count: number }>;
  osBreakdown: Array<{ os: string; count: number }>;
  countryBreakdown?: Array<{ country: string; count: number }>;
  dailyTrend: DailyActivityPoint[];
  recentDevices: DeviceRecord[];
  allDevices: DeviceRecord[];
  rtdbCount: number;
  firestoreCount: number;
  permissionError?: string;
  rtdbLatencyMs: number | null;
  telemetrySource?: "cloudflare-d1" | "firebase-fallback";
  d1LatencyMs?: number | null;
}

export function isEmulatorDeviceModel(model?: string, isEmulatorFlag?: unknown): boolean {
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

export function formatAndroidVersion(apiLevel?: number, releaseText?: string): string {
  if (releaseText && releaseText.trim()) return releaseText.trim();
  if (!apiLevel || apiLevel <= 0) return "Android";
  const map: Record<number, string> = {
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
  const label = map[apiLevel] || `Android API ${apiLevel}`;
  return `${label} (API ${apiLevel})`;
}

/**
 * Fetches REAL device telemetry (Guest vs Signed-In, DAU, WAU, Live Now, App Versions, Countries)
 * from Cloudflare D1 (`/api/telemetry/stats`) first for zero Firebase quota drain, with automatic
 * fallback to Firebase RTDB/Firestore if D1 is unreachable.
 */
export async function fetchDeviceTelemetryStats(): Promise<DeviceTelemetryStats> {
  // 0. Primary high-scale source: Cloudflare D1 via authenticated Vercel server route
  try {
    const tD1 = performance.now();
    const res = await fetch("/api/telemetry/stats", {
      method: "GET",
      credentials: "include",
      headers: { Accept: "application/json" },
    });
    if (res.ok) {
      const data = (await res.json()) as Partial<DeviceTelemetryStats>;
      const roundtripMs = Math.round(performance.now() - tD1);
      let registeredAccountsCount = 0;
      try {
        const usersSnap = await getDocs(query(collection(db, "users"), limit(1000)));
        registeredAccountsCount = usersSnap.size;
      } catch {
        registeredAccountsCount = Number(data.signedInDevices || 0);
      }
      return {
        totalDevices: Number(data.totalDevices || 0),
        guestDevices: Number(data.guestDevices || 0),
        signedInDevices: Number(data.signedInDevices || 0),
        guestPercentage: Number(data.guestPercentage || 0),
        activeNowCount: Number(data.activeNowCount || 0),
        activeTodayCount: Number(data.activeTodayCount || 0),
        active7dCount: Number(data.active7dCount || 0),
        newTodayCount: Number(data.newTodayCount || 0),
        registeredAccountsCount,
        versionBreakdown: data.versionBreakdown || [],
        topModels: data.topModels || [],
        osBreakdown: data.osBreakdown || [],
        countryBreakdown: data.countryBreakdown || [],
        dailyTrend: data.dailyTrend || [],
        recentDevices: data.recentDevices || [],
        allDevices: data.allDevices || [],
        rtdbCount: 0,
        firestoreCount: 0,
        rtdbLatencyMs: data.d1LatencyMs ?? roundtripMs,
        d1LatencyMs: data.d1LatencyMs ?? roundtripMs,
        telemetrySource: "cloudflare-d1",
      };
    }
  } catch {
    // Fall through cleanly to Firebase backup
  }

  const merged = new Map<string, DeviceRecord>();
  let rtdbCount = 0;
  let firestoreCount = 0;
  let registeredAccountsCount = 0;
  let rtdbLatencyMs: number | null = null;
  let permissionError: string | undefined;

  // 1. Fallback: Read Firebase RTDB telemetry_edge/devices
  const t0 = performance.now();
  try {
    const snap = await get(ref(rtdb, "telemetry_edge/devices"));
    rtdbLatencyMs = Math.round(performance.now() - t0);
    if (snap.exists()) {
      const val = snap.val() as Record<string, any>;
      for (const [id, d] of Object.entries(val)) {
        if (!d || typeof d !== "object") continue;
        if (isEmulatorDeviceModel(d.deviceModel, d.isEmulator)) continue;
        rtdbCount++;
        const apiLevel = Number(d.androidVersion || 0);
        merged.set(id, {
          deviceId: d.deviceId || id,
          isGuest: d.isGuest !== false,
          uid: d.uid || undefined,
          deviceModel: d.deviceModel || "Unknown Android",
          androidVersion: apiLevel,
          androidRelease: formatAndroidVersion(apiLevel, d.androidRelease),
          appVersion: String(d.appVersion || "unknown"),
          appVersionCode: Number(d.appVersionCode || 0),
          firstSeenAt: Number(d.firstSeenAt || d.lastActiveTimestamp || 0),
          lastActiveTimestamp: Number(d.lastActiveTimestamp || 0),
          lastActiveDay: d.lastActiveDay || undefined,
          source: "rtdb",
        });
      }
    }
  } catch (err: any) {
    rtdbLatencyMs = Math.round(performance.now() - t0);
    const msg = err?.message || "";
    if (msg.toLowerCase().includes("permission")) {
      permissionError = "RTDB/Firestore telemetry rules not published or Admin Firebase login required.";
    }
  }

  // Legacy Firestore app_devices read removed (device telemetry runs on Cloudflare D1 edge-pulse-94m2k).

  // 3. Registered Users count from Firestore users collection
  try {
    const usersSnap = await getDocs(query(collection(db, "users"), limit(1000)));
    registeredAccountsCount = usersSnap.size;
  } catch {
    registeredAccountsCount = 0;
  }

  const now = Date.now();
  const ms30m = 30 * 60 * 1000;
  const ms24h = 24 * 60 * 60 * 1000;
  const ms7d = 7 * 24 * 60 * 60 * 1000;

  const all = Array.from(merged.values());
  const totalDevices = all.length;
  const guestDevices = all.filter((d) => d.isGuest).length;
  const signedInDevices = totalDevices - guestDevices;
  const guestPercentage = totalDevices > 0 ? Math.round((guestDevices / totalDevices) * 100) : 0;
  const activeNowCount = all.filter((d) => d.lastActiveTimestamp > 0 && now - d.lastActiveTimestamp <= ms30m).length;
  const activeTodayCount = all.filter((d) => d.lastActiveTimestamp > 0 && now - d.lastActiveTimestamp <= ms24h).length;
  const active7dCount = all.filter((d) => d.lastActiveTimestamp > 0 && now - d.lastActiveTimestamp <= ms7d).length;
  const newTodayCount = all.filter((d) => d.firstSeenAt > 0 && now - d.firstSeenAt <= ms24h).length;

  // Version breakdown
  const verMap = new Map<string, { code: number; count: number }>();
  const modelMap = new Map<string, number>();
  const osMap = new Map<string, number>();

  for (const d of all) {
    const vKey = `v${d.appVersion}`;
    const prevV = verMap.get(vKey);
    verMap.set(vKey, {
      code: Math.max(prevV?.code || 0, d.appVersionCode || 0),
      count: (prevV?.count || 0) + 1,
    });

    const mKey = d.deviceModel.trim() || "Unknown";
    modelMap.set(mKey, (modelMap.get(mKey) || 0) + 1);

    const osMatch = d.androidRelease.match(/Android\s+([^\s(]+)/i);
    const osKey = osMatch ? `Android ${osMatch[1]}` : d.androidRelease || "Android";
    osMap.set(osKey, (osMap.get(osKey) || 0) + 1);
  }

  const versionBreakdown = Array.from(verMap.entries())
    .map(([version, v]) => ({
      version,
      code: v.code,
      count: v.count,
      pct: totalDevices > 0 ? Math.round((v.count / totalDevices) * 100) : 0,
    }))
    .sort((a, b) => b.code - a.code || b.count - a.count);

  const topModels = Array.from(modelMap.entries())
    .map(([model, count]) => ({ model, count }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 8);

  const osBreakdown = Array.from(osMap.entries())
    .map(([os, count]) => ({ os, count }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 8);

  // Real 7-day daily bucketed trend derived strictly from real timestamps
  const dailyTrend: DailyActivityPoint[] = [];
  for (let offset = 6; offset >= 0; offset--) {
    const dayDate = new Date(now - offset * ms24h);
    const dayKey = dayDate.toISOString().slice(0, 10);
    const label =
      offset === 0
        ? "Today"
        : dayDate.toLocaleDateString("en-US", { weekday: "short", month: "short", day: "numeric" });

    const dayStart = new Date(dayKey + "T00:00:00.000Z").getTime();
    const dayEnd = dayStart + ms24h;

    const activeOnDay = all.filter(
      (d) =>
        d.lastActiveDay === dayKey ||
        (d.lastActiveTimestamp >= dayStart && d.lastActiveTimestamp < dayEnd)
    );
    const guestsOnDay = activeOnDay.filter((d) => d.isGuest).length;
    const regOnDay = activeOnDay.length - guestsOnDay;
    const installsOnDay = all.filter((d) => d.firstSeenAt >= dayStart && d.firstSeenAt < dayEnd).length;

    dailyTrend.push({
      name: label,
      dayKey,
      total: activeOnDay.length,
      guests: guestsOnDay,
      registered: regOnDay,
      newInstalls: installsOnDay,
    });
  }

  const sortedAll = [...all].sort((a, b) => b.lastActiveTimestamp - a.lastActiveTimestamp);
  const recentDevices = sortedAll.slice(0, 30);
  const allDevices = sortedAll.slice(0, 300);

  return {
    totalDevices,
    guestDevices,
    signedInDevices,
    guestPercentage,
    activeNowCount,
    activeTodayCount,
    active7dCount,
    newTodayCount,
    registeredAccountsCount,
    versionBreakdown,
    topModels,
    osBreakdown,
    dailyTrend,
    recentDevices,
    allDevices,
    rtdbCount,
    firestoreCount,
    permissionError,
    rtdbLatencyMs,
    telemetrySource: "firebase-fallback",
  };
}

/**
 * Generates the exact Firebase Remote Config JSON template matching RemoteConfigManager.kt schema.
 */
export function generateFirebaseRemoteConfigTemplate(config: RemoteConfig) {
  return {
    parameters: {
      maintenance_mode: {
        defaultValue: { value: config.maintenance_mode ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      force_update: {
        defaultValue: { value: config.force_update ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      announcement_title: {
        defaultValue: { value: config.announcement_title || "Welcome to MaQi!" },
        valueType: "STRING",
      },
      announcement_message: {
        defaultValue: { value: config.announcement_message || "" },
        valueType: "STRING",
      },
      maintenance_message: {
        defaultValue: {
          value: config.maintenance_message || REMOTE_CONFIG_DEFAULTS.maintenance_message,
        },
        valueType: "STRING",
      },
      announcement_id: {
        defaultValue: { value: config.announcement_id || "v1_welcome" },
        valueType: "STRING",
      },
      minimum_app_version: {
        defaultValue: { value: config.minimum_app_version || "1.0" },
        valueType: "STRING",
      },
      update_url: {
        defaultValue: { value: config.update_url || "https://maqiii.web.app" },
        valueType: "STRING",
      },
      announcement_enabled: {
        defaultValue: { value: config.announcement_enabled ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      moviebox_mirror_hosts: {
        defaultValue: { value: config.moviebox_mirror_hosts || "" },
        description: "Comma-separated MovieBox web mirror domains override (empty = built-in defaults)",
        valueType: "STRING",
      },
      moviebox_mobile_hosts: {
        defaultValue: { value: config.moviebox_mobile_hosts || "" },
        description: "Comma-separated MovieBox mobile BFF API hosts override",
        valueType: "STRING",
      },
      moviebox_referer: {
        defaultValue: { value: config.moviebox_referer || "" },
        description: "Override Referer header for MovieBox requests",
        valueType: "STRING",
      },
      moviebox_h5_origin: {
        defaultValue: { value: config.moviebox_h5_origin || "" },
        description: "Override H5 origin for MovieBox signing",
        valueType: "STRING",
      },
      moviebox_fastapi_url: {
        defaultValue: { value: config.moviebox_fastapi_url || "" },
        description: "Optional emergency FastAPI relay URL",
        valueType: "STRING",
      },
      moviebox_engine_mode: {
        defaultValue: { value: config.moviebox_engine_mode || "" },
        description: "AUTO, DIRECT_FIRST, FASTAPI_FIRST, or FASTAPI_ONLY",
        valueType: "STRING",
      },
      feature_downloader_enabled: {
        defaultValue: { value: config.feature_downloader_enabled !== false ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      feature_anime_enabled: {
        defaultValue: { value: config.feature_anime_enabled !== false ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      feature_watchlist_sync_enabled: {
        defaultValue: { value: config.feature_watchlist_sync_enabled !== false ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      feature_support_banner_enabled: {
        defaultValue: { value: config.feature_support_banner_enabled ? "true" : "false" },
        valueType: "BOOLEAN",
      },
      support_banner_text: {
        defaultValue: { value: config.support_banner_text || "" },
        valueType: "STRING",
      },
      support_banner_url: {
        defaultValue: { value: config.support_banner_url || "" },
        valueType: "STRING",
      },
      share_url: {
        defaultValue: { value: config.share_url || "" },
        valueType: "STRING",
      },
      share_message: {
        defaultValue: { value: config.share_message || "" },
        valueType: "STRING",
      },
      telegram_url: {
        defaultValue: { value: config.telegram_url || "" },
        valueType: "STRING",
      },
      instagram_url: {
        defaultValue: { value: config.instagram_url || "" },
        valueType: "STRING",
      },
      support_url: {
        defaultValue: { value: config.support_url || "" },
        valueType: "STRING",
      },
      active_worker_priority: {
        defaultValue: { value: config.active_worker_priority || "maqi-moviebox" },
        valueType: "STRING",
      },
      backup_worker_url: {
        defaultValue: { value: config.backup_worker_url || "" },
        valueType: "STRING",
      },
    },
  };
}

export async function publishToFirebaseRemoteConfigAPI(
  config: RemoteConfig,
  customToken?: string
): Promise<{ success: boolean; versionNumber?: string; error?: string }> {
  const token = customToken || getSavedGoogleAccessToken();
  if (!token) {
    return {
      success: false,
      error: "No Google OAuth token found. Click 'Connect Firebase API' to push directly to Firebase Remote Config.",
    };
  }

  try {
    const payload = generateFirebaseRemoteConfigTemplate(config);
    const endpoint = `https://firebaseremoteconfig.googleapis.com/v1/projects/${firebaseConfig.projectId}/remoteConfig`;

    let etag = "*";
    try {
      const getRes = await fetch(endpoint, {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (getRes.ok) {
        const receivedEtag = getRes.headers.get("ETag");
        if (receivedEtag) etag = receivedEtag;
      }
    } catch (e) {
      console.warn("ETag fetch error:", e);
    }

    const putRes = await fetch(endpoint, {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json; UTF-8",
        "If-Match": etag,
      },
      body: JSON.stringify(payload),
    });

    if (!putRes.ok) {
      const errText = await putRes.text();
      return { success: false, error: `Google API Error ${putRes.status}: ${errText}` };
    }

    const data = await putRes.json();
    const versionNumber = data.version?.versionNumber;
    return { success: true, versionNumber };
  } catch (err: any) {
    return { success: false, error: err.message || "Failed to reach Google Remote Config API." };
  }
}

export async function fetchFirebaseRemoteConfigAPI(
  customToken?: string
): Promise<Partial<RemoteConfig> | null> {
  const token = customToken || getSavedGoogleAccessToken();
  if (!token) return null;

  try {
    const endpoint = `https://firebaseremoteconfig.googleapis.com/v1/projects/${firebaseConfig.projectId}/remoteConfig`;
    const res = await fetch(endpoint, {
      headers: { Authorization: `Bearer ${token}` },
    });

    if (!res.ok) return null;
    const data = await res.json();
    const params = data.parameters || {};

    return {
      maintenance_mode: params.maintenance_mode?.defaultValue?.value === "true",
      maintenance_message: params.maintenance_message?.defaultValue?.value || "",
      force_update: params.force_update?.defaultValue?.value === "true",
      minimum_app_version: params.minimum_app_version?.defaultValue?.value || "1.0",
      update_url: params.update_url?.defaultValue?.value || "",
      announcement_enabled: params.announcement_enabled?.defaultValue?.value === "true",
      announcement_id: params.announcement_id?.defaultValue?.value || "v1",
      announcement_title: params.announcement_title?.defaultValue?.value || "",
      announcement_message: params.announcement_message?.defaultValue?.value || "",
      moviebox_mirror_hosts: params.moviebox_mirror_hosts?.defaultValue?.value || "",
      moviebox_mobile_hosts: params.moviebox_mobile_hosts?.defaultValue?.value || "",
      moviebox_referer: params.moviebox_referer?.defaultValue?.value || "",
      moviebox_h5_origin: params.moviebox_h5_origin?.defaultValue?.value || "",
      moviebox_fastapi_url: params.moviebox_fastapi_url?.defaultValue?.value || "",
      moviebox_engine_mode: params.moviebox_engine_mode?.defaultValue?.value || "",
      feature_downloader_enabled: params.feature_downloader_enabled?.defaultValue?.value !== "false",
      feature_anime_enabled: params.feature_anime_enabled?.defaultValue?.value !== "false",
      feature_watchlist_sync_enabled: params.feature_watchlist_sync_enabled?.defaultValue?.value !== "false",
      feature_support_banner_enabled: params.feature_support_banner_enabled?.defaultValue?.value === "true",
      support_banner_text: params.support_banner_text?.defaultValue?.value || "",
      support_banner_url: params.support_banner_url?.defaultValue?.value || "",
      share_url: params.share_url?.defaultValue?.value || "",
      share_message: params.share_message?.defaultValue?.value || "",
      telegram_url: params.telegram_url?.defaultValue?.value || "",
      instagram_url: params.instagram_url?.defaultValue?.value || "",
      support_url: params.support_url?.defaultValue?.value || "",
      active_worker_priority: params.active_worker_priority?.defaultValue?.value || "maqi-moviebox",
      backup_worker_url: params.backup_worker_url?.defaultValue?.value || "",
    };
  } catch (err) {
    console.warn("Failed to fetch from Firebase Remote Config API:", err);
    return null;
  }
}

export interface PublishResult {
  remoteConfigApiUpdated: boolean;
  versionNumber?: string;
  firestoreUpdated: boolean;
  rtdbUpdated: boolean;
  apiError?: string;
}

/**
 * Multi-channel Firebase publish: Firebase Remote Config REST API + Firestore `app_config/global` + Firebase RTDB `app_config`.
 * Legacy Cloudflare Worker dependency completely disconnected.
 */
export async function publishLiveRemoteConfig(config: RemoteConfig): Promise<PublishResult> {
  let remoteConfigApiUpdated = false;
  let versionNumber: string | undefined;
  let apiError: string | undefined;
  let firestoreUpdated = false;
  let rtdbUpdated = false;

  const token = getSavedGoogleAccessToken();
  if (token) {
    const rcRes = await publishToFirebaseRemoteConfigAPI(config, token);
    if (rcRes.success) {
      remoteConfigApiUpdated = true;
      versionNumber = rcRes.versionNumber;
    } else {
      apiError = rcRes.error;
    }
  }

  try {
    const configDoc = doc(db, "app_config", "global");
    await setDoc(
      configDoc,
      {
        ...config,
        updatedAt: new Date().toISOString(),
        updatedBy: auth.currentUser?.email || "admin",
      },
      { merge: true }
    );
    firestoreUpdated = true;
  } catch (err) {
    console.warn("Failed to write to Firestore app_config/global:", err);
  }

  try {
    const configRef = ref(rtdb, "app_config");
    await rtdbSet(configRef, config);
    rtdbUpdated = true;
  } catch (err) {
    console.warn("Failed to write to Firebase RTDB:", err);
  }

  return {
    remoteConfigApiUpdated,
    ...(versionNumber !== undefined ? { versionNumber } : {}),
    firestoreUpdated,
    rtdbUpdated,
    ...(apiError !== undefined ? { apiError } : {}),
  };
}

export async function loadLiveRemoteConfig(): Promise<Partial<RemoteConfig> | null> {
  const apiConfig = await fetchFirebaseRemoteConfigAPI();
  if (apiConfig) return apiConfig;

  try {
    const docSnap = await getDoc(doc(db, "app_config", "global"));
    if (docSnap.exists()) {
      const data = docSnap.data();
      return {
        maintenance_mode: Boolean(data.maintenance_mode),
        maintenance_message: data.maintenance_message || "",
        force_update: Boolean(data.force_update),
        minimum_app_version: data.minimum_app_version || "1.0",
        update_url: data.update_url || "",
        announcement_enabled: Boolean(data.announcement_enabled),
        announcement_id: data.announcement_id || "v1",
        announcement_title: data.announcement_title || "",
        announcement_message: data.announcement_message || "",
        moviebox_mirror_hosts: data.moviebox_mirror_hosts || "",
        moviebox_mobile_hosts: data.moviebox_mobile_hosts || "",
        moviebox_referer: data.moviebox_referer || "",
        moviebox_h5_origin: data.moviebox_h5_origin || "",
        moviebox_fastapi_url: data.moviebox_fastapi_url || "",
        moviebox_engine_mode: data.moviebox_engine_mode || "",
        feature_downloader_enabled: data.feature_downloader_enabled !== false,
        feature_anime_enabled: data.feature_anime_enabled !== false,
        feature_watchlist_sync_enabled: data.feature_watchlist_sync_enabled !== false,
        feature_support_banner_enabled: Boolean(data.feature_support_banner_enabled),
        support_banner_text: data.support_banner_text || "",
        support_banner_url: data.support_banner_url || "",
        share_url: data.share_url || "",
        share_message: data.share_message || "",
        telegram_url: data.telegram_url || "",
        instagram_url: data.instagram_url || "",
        support_url: data.support_url || "",
        active_worker_priority: data.active_worker_priority || "maqi-moviebox",
        backup_worker_url: data.backup_worker_url || "",
      };
    }
  } catch (fsErr) {
    console.warn("Failed to read from Firestore app_config/global:", fsErr);
  }

  try {
    const configRef = ref(rtdb, "app_config");
    const snapshot = await get(configRef);
    if (snapshot.exists()) {
      return snapshot.val() as RemoteConfig;
    }
  } catch (err) {
    console.warn("Failed to read from Firebase RTDB:", err);
  }

  return null;
}

/**
 * Loads Firestore `app_config/update` (read directly by AppUpdateService.kt for in-app OTA APK updates).
 */
export async function loadAppUpdateConfig(): Promise<AppUpdateConfig> {
  try {
    const snap = await getDoc(doc(db, "app_config", "update"));
    if (snap.exists()) {
      const d = snap.data();
      return {
        latest_version_code: Number(d.latest_version_code ?? APP_UPDATE_DEFAULTS.latest_version_code),
        latest_version_name: String(d.latest_version_name ?? APP_UPDATE_DEFAULTS.latest_version_name),
        min_supported_version: Number(d.min_supported_version ?? APP_UPDATE_DEFAULTS.min_supported_version),
        force_update: Boolean(d.force_update ?? false),
        update_title: String(d.update_title ?? APP_UPDATE_DEFAULTS.update_title),
        update_changelog: String(d.update_changelog ?? APP_UPDATE_DEFAULTS.update_changelog),
        apk_download_url: String(d.apk_download_url || d.update_url || APP_UPDATE_DEFAULTS.apk_download_url),
      };
    }
  } catch (err) {
    console.warn("Could not load app_config/update:", err);
  }
  return structuredClone(APP_UPDATE_DEFAULTS);
}

/**
 * Saves Firestore `app_config/update` so MaQi Android in-app OTA updater detects new APKs immediately.
 */
export async function publishAppUpdateConfig(cfg: AppUpdateConfig): Promise<{ ok: boolean; error?: string }> {
  try {
    await setDoc(
      doc(db, "app_config", "update"),
      {
        latest_version_code: Number(cfg.latest_version_code),
        latest_version_name: cfg.latest_version_name.trim(),
        min_supported_version: Number(cfg.min_supported_version),
        force_update: Boolean(cfg.force_update),
        update_title: cfg.update_title.trim(),
        update_changelog: cfg.update_changelog.trim(),
        apk_download_url: cfg.apk_download_url.trim(),
        updatedAt: new Date().toISOString(),
        updatedBy: auth.currentUser?.email || "admin",
      },
      { merge: true }
    );
    return { ok: true };
  } catch (err: any) {
    return { ok: false, error: err?.message || "Failed to update app_config/update" };
  }
}

/**
 * Loads Firestore `app_config/ads` (read by AdConfigManager.kt for Adsterra + Monetag monetization).
 */
export async function loadAdsConfig(): Promise<AdsConfig> {
  try {
    const snap = await getDoc(doc(db, "app_config", "ads"));
    if (snap.exists()) {
      const d = snap.data();
      const rawMode = String(d.ad_network_mode ?? ADS_CONFIG_DEFAULTS.ad_network_mode).toLowerCase();
      const mode: AdNetworkMode =
        rawMode === "adsterra" || rawMode === "monetag" || rawMode === "off" || rawMode === "rotate"
          ? rawMode
          : "rotate";
      return {
        ads_enabled: d.ads_enabled !== false,
        ad_network_mode: mode,
        adsterra_direct_url: String(d.adsterra_direct_url ?? ADS_CONFIG_DEFAULTS.adsterra_direct_url),
        monetag_direct_url: String(d.monetag_direct_url ?? ADS_CONFIG_DEFAULTS.monetag_direct_url),
        gate_enabled: d.gate_enabled !== false,
        unlock_hours: Number(d.unlock_hours ?? ADS_CONFIG_DEFAULTS.unlock_hours),
        countdown_seconds: Number(d.countdown_seconds ?? ADS_CONFIG_DEFAULTS.countdown_seconds),
        grace_new_user_minutes: Number(d.grace_new_user_minutes ?? ADS_CONFIG_DEFAULTS.grace_new_user_minutes),
        gate_title: String(d.gate_title ?? ADS_CONFIG_DEFAULTS.gate_title),
        gate_message: String(d.gate_message ?? ADS_CONFIG_DEFAULTS.gate_message),
        banner_enabled: d.banner_enabled !== false,
        banner_on_home: d.banner_on_home !== false,
        banner_on_search: d.banner_on_search !== false,
        banner_on_details: d.banner_on_details !== false,
        adsterra_banner_html: String(d.adsterra_banner_html ?? ADS_CONFIG_DEFAULTS.adsterra_banner_html),
        custom_sponsor_banner_image_url: String(d.custom_sponsor_banner_image_url ?? ""),
        custom_sponsor_banner_click_url: String(d.custom_sponsor_banner_click_url ?? ""),
        min_version_for_ads: Number(d.min_version_for_ads ?? ADS_CONFIG_DEFAULTS.min_version_for_ads),
      };
    }
  } catch (err) {
    console.warn("Could not load app_config/ads:", err);
  }
  return structuredClone(ADS_CONFIG_DEFAULTS);
}

/**
 * Publishes Firestore `app_config/ads` so live MaQi clients update ads remotely without a new APK.
 */
export async function publishAdsConfig(cfg: AdsConfig): Promise<{ ok: boolean; error?: string }> {
  try {
    await setDoc(
      doc(db, "app_config", "ads"),
      {
        ads_enabled: Boolean(cfg.ads_enabled),
        ad_network_mode: cfg.ad_network_mode,
        adsterra_direct_url: cfg.adsterra_direct_url.trim(),
        monetag_direct_url: cfg.monetag_direct_url.trim(),
        gate_enabled: Boolean(cfg.gate_enabled),
        unlock_hours: Number(cfg.unlock_hours) || 0,
        countdown_seconds: Math.max(3, Math.min(30, Number(cfg.countdown_seconds) || 10)),
        grace_new_user_minutes: Math.max(0, Number(cfg.grace_new_user_minutes) || 0),
        gate_title: cfg.gate_title.trim(),
        gate_message: cfg.gate_message.trim(),
        banner_enabled: Boolean(cfg.banner_enabled),
        banner_on_home: Boolean(cfg.banner_on_home),
        banner_on_search: Boolean(cfg.banner_on_search),
        banner_on_details: Boolean(cfg.banner_on_details),
        adsterra_banner_html: cfg.adsterra_banner_html.trim(),
        custom_sponsor_banner_image_url: cfg.custom_sponsor_banner_image_url.trim(),
        custom_sponsor_banner_click_url: cfg.custom_sponsor_banner_click_url.trim(),
        min_version_for_ads: Math.max(1, Number(cfg.min_version_for_ads) || 6),
        updatedAt: new Date().toISOString(),
        updatedBy: auth.currentUser?.email || "admin",
      },
      { merge: true }
    );
    return { ok: true };
  } catch (err: any) {
    return { ok: false, error: err?.message || "Failed to update app_config/ads" };
  }
}

export interface BroadcastNotification {
  id?: string | undefined;
  title: string;
  body: string;
  imageUrl?: string | undefined;
  type?: "anime" | "movie" | "tv" | "update" | "announcement" | "general" | undefined;
  animeId?: string | undefined;
  url?: string | undefined;
  route?: string | undefined;
  target?: "all" | "topic_all_users" | "topic_releases" | "topic_announcements" | undefined;
  audience?: "all" | "guest" | "signed_in" | "old_version" | "active_7d" | "inactive_14d" | undefined;
  targetMaxVersion?: string | undefined;
  timestamp: number;
  sentBy?: string | undefined;
}

export async function sendBroadcastNotification(
  notif: Omit<BroadcastNotification, "timestamp">
): Promise<string> {
  const user = auth.currentUser;
  const colRef = collection(db, "broadcast_notifications");
  const docData: any = {
    title: notif.title,
    body: notif.body,
    imageUrl: notif.imageUrl || "",
    type: notif.type || "general",
    target: notif.target || "all",
    audience: notif.audience || "all",
    ...(notif.targetMaxVersion ? { targetMaxVersion: notif.targetMaxVersion } : {}),
    timestamp: Date.now(),
    sentBy: user?.email || "admin@maqi.app",
  };
  if (notif.animeId) {
    docData.animeId = notif.animeId;
    docData.id = notif.animeId;
  }
  if (notif.route) docData.route = notif.route;
  if (notif.url) docData.url = notif.url;

  const docRef = await addDoc(colRef, docData);
  return docRef.id;
}

export async function fetchNotificationHistory(): Promise<BroadcastNotification[]> {
  try {
    const colRef = collection(db, "broadcast_notifications");
    const q = query(colRef, orderBy("timestamp", "desc"), limit(25));
    const snapshot = await getDocs(q);
    const list: BroadcastNotification[] = [];
    snapshot.forEach((d) => {
      const data = d.data();
      list.push({
        id: d.id,
        title: data.title || "",
        body: data.body || "",
        imageUrl: data.imageUrl || "",
        type: data.type || "general",
        animeId: data.animeId || data.id || "",
        route: data.route || "",
        url: data.url || "",
        target: data.target || "all",
        audience: data.audience || "all",
        targetMaxVersion: data.targetMaxVersion || "",
        timestamp: data.timestamp || 0,
        sentBy: data.sentBy || "",
      });
    });
    return list;
  } catch (err) {
    console.warn("Failed to fetch broadcast history:", err);
    return [];
  }
}

export async function deleteBroadcastNotification(id: string): Promise<void> {
  await deleteDoc(doc(db, "broadcast_notifications", id));
}

export async function fetchFcmTokensCount(): Promise<number> {
  // Broadcasts use free unlimited FCM topics (`all_users`, `releases`, `announcements`).
  // The legacy `fcm_tokens` collection write/read path is retired for 30k+ DAU free-tier scaling.
  return 0;
}

