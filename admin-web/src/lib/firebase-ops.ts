import {
  addDoc,
  collection,
  deleteDoc,
  doc,
  getDocs,
  limit,
  orderBy,
  query,
  setDoc,
  updateDoc,
} from "firebase/firestore";
import { ref, remove as rtdbRemove, set as rtdbSet } from "firebase/database";
import { auth, db, rtdb } from "@/lib/firebase";

export type ReportKind = "broken_stream" | "request";
export type ReportStatus = "pending" | "fixed" | "ignored";

export interface UserReport {
  id: string;
  kind: ReportKind;
  title: string;
  mediaType?: string;
  contentId?: string;
  season?: number | null;
  episode?: number | null;
  serverName?: string;
  note?: string;
  deviceId?: string;
  appVersion?: string;
  status: ReportStatus;
  createdAt: number;
  updatedAt?: number;
}

export async function fetchUserReports(): Promise<{ reports: UserReport[]; permissionError?: string }> {
  try {
    const q = query(collection(db, "user_reports"), orderBy("createdAt", "desc"), limit(200));
    const snap = await getDocs(q);
    const reports: UserReport[] = [];
    snap.forEach((d) => {
      const data = d.data();
      reports.push({
        id: d.id,
        kind: data.kind === "request" ? "request" : "broken_stream",
        title: String(data.title || ""),
        mediaType: data.mediaType || "",
        contentId: data.contentId || "",
        season: typeof data.season === "number" ? data.season : null,
        episode: typeof data.episode === "number" ? data.episode : null,
        serverName: data.serverName || "",
        note: data.note || "",
        deviceId: data.deviceId || "",
        appVersion: data.appVersion || "",
        status:
          data.status === "fixed" || data.status === "ignored" ? data.status : "pending",
        createdAt: Number(data.createdAt || 0),
        updatedAt: Number(data.updatedAt || 0) || 0,
      });
    });
    return { reports };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : "Failed to load reports";
    return {
      reports: [],
      permissionError: msg.toLowerCase().includes("permission")
        ? "Sign in with your Admin Google account to read user_reports."
        : msg,
    };
  }
}

export async function updateUserReportStatus(id: string, status: ReportStatus): Promise<void> {
  await updateDoc(doc(db, "user_reports", id), {
    status,
    updatedAt: Date.now(),
    handledBy: auth.currentUser?.email || "admin",
  });
}

export async function deleteUserReport(id: string): Promise<void> {
  await deleteDoc(doc(db, "user_reports", id));
}

export interface ContentOverride {
  id: string;
  contentId: string;
  title: string;
  mediaType: "movie" | "tv" | "anime";
  season?: number | null;
  episode?: number | null;
  streamUrl?: string;
  mirrorUrl?: string;
  hidden: boolean;
  dmcaReason?: string;
  pinned: boolean;
  boostRank: number;
  notes?: string;
  updatedAt: number;
}

export async function fetchContentOverrides(): Promise<{ overrides: ContentOverride[]; permissionError?: string }> {
  try {
    const q = query(collection(db, "content_overrides"), orderBy("updatedAt", "desc"), limit(200));
    const snap = await getDocs(q);
    const overrides: ContentOverride[] = [];
    snap.forEach((d) => {
      const data = d.data();
      overrides.push({
        id: d.id,
        contentId: String(data.contentId || ""),
        title: String(data.title || ""),
        mediaType:
          data.mediaType === "tv" || data.mediaType === "anime" ? data.mediaType : "movie",
        season: typeof data.season === "number" ? data.season : null,
        episode: typeof data.episode === "number" ? data.episode : null,
        streamUrl: String(data.streamUrl || ""),
        mirrorUrl: String(data.mirrorUrl || ""),
        hidden: Boolean(data.hidden),
        dmcaReason: String(data.dmcaReason || ""),
        pinned: Boolean(data.pinned),
        boostRank: Number(data.boostRank || 0),
        notes: String(data.notes || ""),
        updatedAt: Number(data.updatedAt || 0),
      });
    });
    return { overrides };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : "Failed to load overrides";
    return { overrides: [], permissionError: msg };
  }
}

export async function saveContentOverride(item: Omit<ContentOverride, "id" | "updatedAt"> & { id?: string }): Promise<string> {
  const payload = {
    contentId: item.contentId.trim(),
    title: item.title.trim(),
    mediaType: item.mediaType,
    season: item.season ?? null,
    episode: item.episode ?? null,
    streamUrl: (item.streamUrl || "").trim(),
    mirrorUrl: (item.mirrorUrl || "").trim(),
    hidden: Boolean(item.hidden),
    dmcaReason: (item.dmcaReason || "").trim(),
    pinned: Boolean(item.pinned),
    boostRank: Number(item.boostRank || 0),
    notes: (item.notes || "").trim(),
    updatedAt: Date.now(),
    updatedBy: auth.currentUser?.email || "admin",
  };
  if (item.id) {
    await setDoc(doc(db, "content_overrides", item.id), payload, { merge: true });
    return item.id;
  }
  const refDoc = await addDoc(collection(db, "content_overrides"), payload);
  return refDoc.id;
}

export async function deleteContentOverride(id: string): Promise<void> {
  await deleteDoc(doc(db, "content_overrides", id));
}

export interface BannedDevice {
  id: string;
  targetType: "device" | "uid";
  reason: string;
  bannedBy: string;
  createdAt: number;
  expiresAt: number | null;
}

export async function fetchBannedDevices(): Promise<{ bans: BannedDevice[]; permissionError?: string }> {
  try {
    const q = query(collection(db, "banned_devices"), orderBy("createdAt", "desc"), limit(300));
    const snap = await getDocs(q);
    const bans: BannedDevice[] = [];
    snap.forEach((d) => {
      const data = d.data();
      bans.push({
        id: d.id,
        targetType: data.targetType === "uid" ? "uid" : "device",
        reason: String(data.reason || "Policy violation"),
        bannedBy: String(data.bannedBy || "admin"),
        createdAt: Number(data.createdAt || 0),
        expiresAt: typeof data.expiresAt === "number" ? data.expiresAt : null,
      });
    });
    return { bans };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : "Failed to load banned devices";
    return {
      bans: [],
      permissionError: msg.toLowerCase().includes("permission")
        ? "Sign in with your Admin Google account to manage banned_devices."
        : msg,
    };
  }
}

export async function banDeviceOrUser(
  targetId: string,
  targetType: "device" | "uid",
  reason: string,
  expiresAt: number | null
): Promise<void> {
  const safeId = targetId.trim().replace(/[.#$[\]/]/g, "_");
  if (!safeId) throw new Error("Valid Device ID or UID is required");
  const payload = {
    targetType,
    reason: reason.trim() || "Blocked by admin",
    bannedBy: auth.currentUser?.email || "admin",
    createdAt: Date.now(),
    expiresAt,
    active: true,
  };
  await setDoc(doc(db, "banned_devices", safeId), payload);
  try {
    await rtdbSet(ref(rtdb, `app_bans/${safeId}`), payload);
  } catch {
    // Non-fatal if RTDB write fails while Firestore succeeded
  }
}

export async function unbanDeviceOrUser(targetId: string): Promise<void> {
  const safeId = targetId.trim();
  await deleteDoc(doc(db, "banned_devices", safeId));
  try {
    await rtdbRemove(ref(rtdb, `app_bans/${safeId}`));
  } catch {
    // Non-fatal
  }
}

export interface PlaybackErrorEvent {
  id: string;
  title: string;
  contentId: string;
  mediaType: string;
  episodeInfo: string;
  serverName: string;
  category: string;
  errorCode: string;
  message: string;
  deviceModel: string;
  androidRelease: string;
  appVersion: string;
  createdAt: number;
}

export async function fetchPlaybackErrors(): Promise<{ errors: PlaybackErrorEvent[]; permissionError?: string }> {
  try {
    const q = query(collection(db, "playback_errors"), orderBy("createdAt", "desc"), limit(300));
    const snap = await getDocs(q);
    const errors: PlaybackErrorEvent[] = [];
    snap.forEach((d) => {
      const data = d.data();
      errors.push({
        id: d.id,
        title: String(data.title || "Unknown Title"),
        contentId: String(data.contentId || ""),
        mediaType: String(data.mediaType || ""),
        episodeInfo: String(data.episodeInfo || ""),
        serverName: String(data.serverName || "Unknown"),
        category: String(data.category || "unknown"),
        errorCode: String(data.errorCode || ""),
        message: String(data.message || ""),
        deviceModel: String(data.deviceModel || "Android"),
        androidRelease: String(data.androidRelease || ""),
        appVersion: String(data.appVersion || ""),
        createdAt: Number(data.createdAt || 0),
      });
    });
    return { errors };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : "Failed to load playback errors";
    return {
      errors: [],
      permissionError: msg.toLowerCase().includes("permission")
        ? "Sign in with your Admin Google account to read playback_errors."
        : msg,
    };
  }
}

export async function deletePlaybackError(id: string): Promise<void> {
  await deleteDoc(doc(db, "playback_errors", id));
}

export interface SearchEvent {
  id: string;
  query: string;
  category: string;
  resultCount: number;
  createdAt: number;
}

export async function fetchSearchEvents(): Promise<{ events: SearchEvent[]; permissionError?: string }> {
  try {
    const q = query(collection(db, "search_events"), orderBy("createdAt", "desc"), limit(500));
    const snap = await getDocs(q);
    const events: SearchEvent[] = [];
    snap.forEach((d) => {
      const data = d.data();
      events.push({
        id: d.id,
        query: String(data.query || "").trim(),
        category: String(data.category || "Home"),
        resultCount: Number(data.resultCount ?? 0),
        createdAt: Number(data.createdAt || 0),
      });
    });
    return { events };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : "Failed to load search events";
    return {
      events: [],
      permissionError: msg.toLowerCase().includes("permission")
        ? "Sign in with your Admin Google account to read search_events."
        : msg,
    };
  }
}

export async function deleteSearchEvent(id: string): Promise<void> {
  await deleteDoc(doc(db, "search_events", id));
}

export type PushAudience =
  | "all"
  | "guest"
  | "signed_in"
  | "old_version"
  | "active_7d"
  | "inactive_14d";

export interface ScheduledNotification {
  id: string;
  title: string;
  body: string;
  imageUrl?: string;
  type: "anime" | "movie" | "tv" | "update" | "announcement" | "general";
  animeId?: string;
  url?: string;
  target: "all" | "topic_all_users" | "topic_releases" | "topic_announcements";
  audience: PushAudience;
  targetMaxVersion?: string;
  scheduledFor: number;
  status: "scheduled" | "sent" | "cancelled";
  createdAt: number;
  sentAt?: number;
}

export async function fetchScheduledNotifications(): Promise<ScheduledNotification[]> {
  try {
    const q = query(collection(db, "scheduled_notifications"), orderBy("scheduledFor", "asc"), limit(50));
    const snap = await getDocs(q);
    const list: ScheduledNotification[] = [];
    snap.forEach((d) => {
      const data = d.data();
      list.push({
        id: d.id,
        title: String(data.title || ""),
        body: String(data.body || ""),
        imageUrl: data.imageUrl || "",
        type: data.type || "general",
        animeId: data.animeId || "",
        url: data.url || "",
        target: data.target || "all",
        audience: data.audience || "all",
        targetMaxVersion: data.targetMaxVersion || "",
        scheduledFor: Number(data.scheduledFor || 0),
        status: data.status === "sent" || data.status === "cancelled" ? data.status : "scheduled",
        createdAt: Number(data.createdAt || 0),
        sentAt: Number(data.sentAt || 0) || 0,
      });
    });
    return list;
  } catch {
    return [];
  }
}

export async function createScheduledNotification(
  item: Omit<ScheduledNotification, "id" | "status" | "createdAt" | "sentAt">
): Promise<string> {
  const refDoc = await addDoc(collection(db, "scheduled_notifications"), {
    title: item.title.trim(),
    body: item.body.trim(),
    imageUrl: (item.imageUrl || "").trim(),
    type: item.type,
    animeId: (item.animeId || "").trim(),
    url: (item.url || "").trim(),
    target: item.target,
    audience: item.audience,
    targetMaxVersion: (item.targetMaxVersion || "").trim(),
    scheduledFor: item.scheduledFor,
    status: "scheduled",
    createdAt: Date.now(),
    createdBy: auth.currentUser?.email || "admin",
  });
  return refDoc.id;
}

export async function markScheduledNotificationStatus(
  id: string,
  status: "sent" | "cancelled"
): Promise<void> {
  await updateDoc(doc(db, "scheduled_notifications", id), {
    status,
    ...(status === "sent" ? { sentAt: Date.now() } : {}),
  });
}

export async function deleteScheduledNotification(id: string): Promise<void> {
  await deleteDoc(doc(db, "scheduled_notifications", id));
}
