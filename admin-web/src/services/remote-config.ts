// Firebase Remote Config parameters for the MaQi Android app.
// Never rename existing keys — RemoteConfigManager.kt reads them by exact name.

export interface RemoteConfig {
  maintenance_mode: boolean;
  maintenance_message: string;
  force_update: boolean;
  minimum_app_version: string;
  update_url: string;
  announcement_enabled: boolean;
  announcement_id: string;
  announcement_title: string;
  announcement_message: string;
  // MovieBox Remote Domain & Engine Overrides (instant zero-APK-update recovery)
  moviebox_mirror_hosts: string;
  moviebox_mobile_hosts: string;
  moviebox_referer: string;
  moviebox_h5_origin: string;
  moviebox_fastapi_url: string;
  moviebox_engine_mode: string;
  // Feature Kill Switches (zero-APK toggle)
  feature_downloader_enabled: boolean;
  feature_anime_enabled: boolean;
  feature_watchlist_sync_enabled: boolean;
  feature_support_banner_enabled: boolean;
  support_banner_text: string;
  support_banner_url: string;
  // App Share & Social Links Manager
  share_url: string;
  share_message: string;
  telegram_url: string;
  instagram_url: string;
  support_url: string;
  // Edge Worker Failover / Priority Switch
  active_worker_priority: string;
  backup_worker_url: string;
}

export interface AppUpdateConfig {
  latest_version_code: number;
  latest_version_name: string;
  min_supported_version: number;
  force_update: boolean;
  update_title: string;
  update_changelog: string;
  apk_download_url: string;
}

export const APP_UPDATE_DEFAULTS: AppUpdateConfig = {
  latest_version_code: 9,
  latest_version_name: "1.6",
  min_supported_version: 1,
  force_update: false,
  update_title: "MaQi v1.6 Update Available",
  update_changelog:
    "• Smart / Mochi / Kuro source switching & downloads\n• 30k DAU optimized cloud sync & live community counter\n• UI polish, Telegram banner, custom Share QR & security hardening",
  apk_download_url: "https://github.com/chaiwala78/Chaiwala-/releases/latest",
};

export type AdNetworkMode = "rotate" | "adsterra" | "monetag" | "off";

export interface AdsConfig {
  ads_enabled: boolean;
  ad_network_mode: AdNetworkMode;
  adsterra_direct_url: string;
  monetag_direct_url: string;
  gate_enabled: boolean;
  unlock_hours: number;
  countdown_seconds: number;
  grace_new_user_minutes: number;
  gate_title: string;
  gate_message: string;
  banner_enabled: boolean;
  banner_on_home: boolean;
  banner_on_search: boolean;
  banner_on_details: boolean;
  adsterra_banner_html: string;
  custom_sponsor_banner_image_url: string;
  custom_sponsor_banner_click_url: string;
  min_version_for_ads: number;
}

export const ADS_CONFIG_DEFAULTS: AdsConfig = {
  ads_enabled: true,
  ad_network_mode: "rotate",
  adsterra_direct_url: "https://asiafilm.org/4/db28becb8015cdb99fbd4325cad39826",
  monetag_direct_url: "https://uplcm.com/4/12535863",
  gate_enabled: true,
  unlock_hours: 6,
  countdown_seconds: 10,
  grace_new_user_minutes: 15,
  gate_title: "Unlock Free HD Streaming",
  gate_message:
    "Open a quick sponsor link to enjoy {hours} hours of uninterrupted HD streaming. Offline downloads are always free.",
  banner_enabled: true,
  banner_on_home: true,
  banner_on_search: true,
  banner_on_details: true,
  adsterra_banner_html: `<script>
  atOptions = {
    'key' : '267d8f8ac6753bea8ef1849d481cc803',
    'format' : 'iframe',
    'height' : 50,
    'width' : 320,
    'params' : {}
  };
</script>
<script data-cfasync="false" src="https://bancadeltempoidea.org/22/267d8f8ac6753bea8ef1849d481cc803"></script>`,
  custom_sponsor_banner_image_url: "",
  custom_sponsor_banner_click_url: "",
  min_version_for_ads: 6,
};

export const REMOTE_CONFIG_DEFAULTS: RemoteConfig = {
  maintenance_mode: false,
  maintenance_message: "MaQi is currently undergoing scheduled maintenance. Please check back shortly!",
  force_update: false,
  minimum_app_version: "1.0",
  update_url: "https://maqiii.web.app",
  announcement_enabled: false,
  announcement_id: "v1_welcome",
  announcement_title: "Welcome to MaQi!",
  announcement_message: "Enjoy high-speed movies, series and anime streaming on MaQi.",
  moviebox_mirror_hosts: "",
  moviebox_mobile_hosts: "",
  moviebox_referer: "",
  moviebox_h5_origin: "",
  moviebox_fastapi_url: "",
  moviebox_engine_mode: "",
  feature_downloader_enabled: true,
  feature_anime_enabled: true,
  feature_watchlist_sync_enabled: true,
  feature_support_banner_enabled: false,
  support_banner_text: "",
  support_banner_url: "",
  share_url: "https://maqiii.web.app/download",
  share_message:
    "🎬 Movies, Series & Anime — Free on MaQi!\nFind something great to watch anytime.\nDownload MaQi Now: {url}",
  telegram_url: "https://t.me/maQigc",
  instagram_url: "",
  support_url: "",
  active_worker_priority: "maqi-moviebox",
  backup_worker_url: "",
};

function checkOptionalHttpsUrl(raw: string, label: string): string | undefined {
  const trimmed = raw.trim();
  if (!trimmed) return undefined;
  try {
    const u = new URL(trimmed);
    if (u.protocol !== "https:") return `${label} must start with https://`;
  } catch {
    return `Enter a valid https:// URL for ${label}`;
  }
  return undefined;
}

export function validateRemoteConfig(c: RemoteConfig): Partial<Record<keyof RemoteConfig, string>> {
  const e: Partial<Record<keyof RemoteConfig, string>> = {};
  if (!/^\d+(\.\d+){0,3}$/.test(c.minimum_app_version.trim())) {
    e.minimum_app_version = "Use a version like 1.0 or 1.3";
  }
  try {
    const u = new URL(c.update_url);
    if (u.protocol !== "https:") e.update_url = "Must start with https://";
  } catch {
    e.update_url = "Enter a valid URL";
  }
  if (!c.announcement_id.trim()) e.announcement_id = "Required — change it to re-show the popup";
  if (c.announcement_title.length > 100) e.announcement_title = "Max 100 characters";
  if (c.announcement_message.length > 500) e.announcement_message = "Max 500 characters";
  if (c.maintenance_message.length > 500) e.maintenance_message = "Max 500 characters";

  const refErr = checkOptionalHttpsUrl(c.moviebox_referer, "Referer");
  if (refErr) e.moviebox_referer = refErr;
  const h5Err = checkOptionalHttpsUrl(c.moviebox_h5_origin, "H5 Origin");
  if (h5Err) e.moviebox_h5_origin = h5Err;
  const shareErr = checkOptionalHttpsUrl(c.share_url, "Share URL");
  if (shareErr) e.share_url = shareErr;
  const tgErr = checkOptionalHttpsUrl(c.telegram_url, "Telegram URL");
  if (tgErr) e.telegram_url = tgErr;
  const igErr = checkOptionalHttpsUrl(c.instagram_url, "Instagram URL");
  if (igErr) e.instagram_url = igErr;
  const supErr = checkOptionalHttpsUrl(c.support_url, "Support URL");
  if (supErr) e.support_url = supErr;
  const banErr = checkOptionalHttpsUrl(c.support_banner_url, "Support Banner URL");
  if (banErr) e.support_banner_url = banErr;
  const bkErr = checkOptionalHttpsUrl(c.backup_worker_url, "Backup Worker URL");
  if (bkErr) e.backup_worker_url = bkErr;

  if (c.moviebox_fastapi_url.trim()) {
    try {
      const u = new URL(c.moviebox_fastapi_url.trim());
      if (u.protocol !== "https:" && u.protocol !== "http:") {
        e.moviebox_fastapi_url = "Must start with https:// or http://";
      }
    } catch {
      e.moviebox_fastapi_url = "Enter a valid URL or leave blank";
    }
  }
  return e;
}

const KEY = "maqi-remote-config-demo";

export function loadPublishedConfig(): RemoteConfig {
  if (typeof window === "undefined") return REMOTE_CONFIG_DEFAULTS;
  try {
    const raw = localStorage.getItem(KEY);
    if (raw) return { ...REMOTE_CONFIG_DEFAULTS, ...JSON.parse(raw) };
  } catch {
    /* ignore */
  }
  return REMOTE_CONFIG_DEFAULTS;
}

export function saveDemoConfig(c: RemoteConfig) {
  if (typeof window === "undefined") return;
  try {
    localStorage.setItem(KEY, JSON.stringify(c));
  } catch {
    /* ignore quota / privacy mode errors */
  }
}

export function changedConfigKeys(a: RemoteConfig, b: RemoteConfig) {
  return (Object.keys(a) as (keyof RemoteConfig)[]).filter((k) => a[k] !== b[k]);
}
