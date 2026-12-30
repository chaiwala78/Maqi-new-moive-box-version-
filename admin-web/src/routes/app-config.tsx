import { useEffect, useState, type ReactNode } from "react";
import { createFileRoute } from "@tanstack/react-router";
import { toast } from "sonner";
import { PageHeader, Field } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Switch } from "@/components/ui/switch";
import {
  Sparkles,
  Copy,
  Download,
  ExternalLink,
  CheckCircle2,
  SlidersHorizontal,
  Globe,
  Rocket,
  Save,
  Power,
  Share2,
} from "lucide-react";
import { pageHead } from "@/lib/head";
import {
  ADS_CONFIG_DEFAULTS,
  APP_UPDATE_DEFAULTS,
  REMOTE_CONFIG_DEFAULTS,
  changedConfigKeys,
  loadPublishedConfig,
  saveDemoConfig,
  validateRemoteConfig,
  type AdNetworkMode,
  type AdsConfig,
  type AppUpdateConfig,
  type RemoteConfig,
} from "@/services/remote-config";
import {
  loadAdsConfig,
  publishAdsConfig,
  loadLiveRemoteConfig,
  publishLiveRemoteConfig,
  loadAppUpdateConfig,
  publishAppUpdateConfig,
  getSavedGoogleAccessToken,
  requestRemoteConfigGoogleAuth,
  generateFirebaseRemoteConfigTemplate,
} from "@/lib/firebase";

export const Route = createFileRoute("/app-config")({
  head: pageHead(
    "App Config",
    "Firebase Remote Config, MovieBox Remote Domain Overrides & In-App OTA Updater for MaQi."
  ),
  component: AppConfigPage,
});

function AppConfigPage() {
  const [published, setPublished] = useState<RemoteConfig>(REMOTE_CONFIG_DEFAULTS);
  const [draft, setDraft] = useState<RemoteConfig>(REMOTE_CONFIG_DEFAULTS);
  const [busy, setBusy] = useState(false);
  const [googleConnected, setGoogleConnected] = useState<boolean>(false);
  const [syncingGoogle, setSyncingGoogle] = useState(false);
  const [copied, setCopied] = useState(false);

  // In-App OTA APK Updater state (Firestore `app_config/update`)
  const [otaConfig, setOtaConfig] = useState<AppUpdateConfig>(APP_UPDATE_DEFAULTS);
  const [otaBusy, setOtaBusy] = useState(false);
  // Ads & Monetization state (Firestore `app_config/ads`)
  const [adsConfig, setAdsConfig] = useState<AdsConfig>(ADS_CONFIG_DEFAULTS);
  const [adsBusy, setAdsBusy] = useState(false);
  const [liveLoaded, setLiveLoaded] = useState(false);
  const [cdnMeta, setCdnMeta] = useState<{ ok: boolean; code?: number; name?: string } | null>(null);

  useEffect(() => {
    const token = getSavedGoogleAccessToken();
    setGoogleConnected(Boolean(token));

    async function load() {
      const [live, ota, ads] = await Promise.all([
        loadLiveRemoteConfig(),
        loadAppUpdateConfig(),
        loadAdsConfig(),
      ]);
      fetch("https://maqi-config.jojo219884.workers.dev/config.json", { cache: "no-store" })
        .then((r) => (r.ok ? r.json() : null))
        .then((j) => {
          if (j) {
            setCdnMeta({
              ok: true,
              code: j?.update?.latest_version_code,
              name: j?.update?.latest_version_name,
            });
          } else {
            setCdnMeta({ ok: false });
          }
        })
        .catch(() => setCdnMeta({ ok: false }));
      if (live) {
        const merged: RemoteConfig = { ...REMOTE_CONFIG_DEFAULTS, ...live };
        setPublished(merged);
        setDraft(merged);
        setLiveLoaded(true);
      } else {
        const p = loadPublishedConfig();
        setPublished(p);
        setDraft(p);
        setLiveLoaded(false);
      }
      setOtaConfig(ota);
      setAdsConfig(ads);
    }
    void load();
  }, []);

  async function handlePublishAds() {
    setAdsBusy(true);
    try {
      const res = await publishAdsConfig(adsConfig);
      if (res.ok) {
        toast.success("Ads config published to Firestore (app_config/ads)!");
      } else {
        toast.error(res.error || "Failed to publish ads config");
      }
    } finally {
      setAdsBusy(false);
    }
  }

  const set = <K extends keyof RemoteConfig>(k: K, v: RemoteConfig[K]) =>
    setDraft((d) => ({ ...d, [k]: v }));
  const errors = validateRemoteConfig(draft);
  const changed = changedConfigKeys(published, draft);
  const hasErrors = Object.keys(errors).length > 0;

  async function handleConnectGoogle() {
    setSyncingGoogle(true);
    try {
      await requestRemoteConfigGoogleAuth();
      setGoogleConnected(true);
      toast.success("Connected to Firebase Remote Config API!");
      const live = await loadLiveRemoteConfig();
      if (live) {
        const merged: RemoteConfig = { ...REMOTE_CONFIG_DEFAULTS, ...live };
        setPublished(merged);
        setDraft(merged);
        setLiveLoaded(true);
      }
    } catch (err: any) {
      toast.error("Google authentication failed: " + (err.message || "Unknown error"));
    } finally {
      setSyncingGoogle(false);
    }
  }

  async function publish() {
    if (hasErrors) return;
    const warnPrefix = liveLoaded
      ? ""
      : "WARNING: Live Remote Config has not been loaded yet — publishing defaults/cache could overwrite live values.\n\n";
    if (
      !window.confirm(
        `${warnPrefix}Publish ${changed.length} change(s) live to Firebase Remote Config, Firestore & RTDB?\n\n${changed.join("\n")}`
      )
    )
      return;

    setBusy(true);
    try {
      const res = await publishLiveRemoteConfig(draft);
      saveDemoConfig(draft);
      setPublished(draft);

      if (res.remoteConfigApiUpdated) {
        toast.success(
          `Published live to Firebase Remote Config, Firestore & RTDB! (v${res.versionNumber || "updated"})`
        );
      } else if (res.apiError) {
        toast.warning(
          `Saved to Firestore & RTDB! Remote Config API note: ${res.apiError}. Use Copy JSON if needed.`
        );
      } else if (res.firestoreUpdated || res.rtdbUpdated) {
        toast.success("Saved to Firestore & RTDB! Connect Google API for direct Remote Config push.");
      } else {
        toast.warning("Saved locally — sign in as Admin to push live to Firebase.");
      }
    } catch (err: any) {
      toast.error("Failed to publish config: " + (err.message || "Unknown error"));
    } finally {
      setBusy(false);
    }
  }

  async function handleSaveOta() {
    const versionName = otaConfig.latest_version_name.trim();
    const apkUrl = otaConfig.apk_download_url.trim();
    if (!versionName || !apkUrl) {
      toast.error("Version name and APK download URL are required.");
      return;
    }
    try {
      const parsed = new URL(apkUrl);
      if (parsed.protocol !== "https:") {
        toast.error("APK download URL must start with https://");
        return;
      }
    } catch {
      toast.error("Enter a valid HTTPS APK download URL.");
      return;
    }
    setOtaBusy(true);
    try {
      const res = await publishAppUpdateConfig({
        ...otaConfig,
        latest_version_name: versionName,
        apk_download_url: apkUrl,
      });
      if (res.ok) {
        toast.success("OTA Update (`app_config/update`) published live to Firestore!");
      } else {
        toast.error(res.error || "Failed to update app_config/update (Admin sign-in required)");
      }
    } finally {
      setOtaBusy(false);
    }
  }

  function handleCopyJson() {
    const template = generateFirebaseRemoteConfigTemplate(draft);
    const jsonStr = JSON.stringify(template, null, 2);
    navigator.clipboard.writeText(jsonStr);
    setCopied(true);
    toast.success("Firebase Remote Config JSON copied!", {
      description: "Paste into Firebase Console -> Remote Config -> Publish template.",
    });
    setTimeout(() => setCopied(false), 2500);
  }

  function handleDownloadJson() {
    const template = generateFirebaseRemoteConfigTemplate(draft);
    const jsonStr = JSON.stringify(template, null, 2);
    const blob = new Blob([jsonStr], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `remote_config_maqi_${Date.now()}.json`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    toast.success("Downloaded remote_config.json");
  }

  return (
    <>
      <PageHeader
        title="App Config"
        action={
          <div className="flex items-center gap-2">
            {googleConnected ? (
              <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-3 py-1 text-xs font-medium text-emerald-400">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 animate-pulse" />
                API Active
              </span>
            ) : (
              <Button
                size="sm"
                variant="outline"
                onClick={handleConnectGoogle}
                disabled={syncingGoogle}
                className="h-8 gap-1.5 text-xs border-amber-500/30 text-amber-400 hover:bg-amber-500/10 cursor-pointer"
              >
                <Sparkles className="h-3.5 w-3.5" />
                {syncingGoogle ? "Connecting..." : "Connect Firebase API"}
              </Button>
            )}
          </div>
        }
      >
        Remote config, domain overrides, feature switches, and OTA releases.
      </PageHeader>

      <div className="space-y-5 pb-28">
        {!liveLoaded && (
          <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-3.5 py-2.5 text-xs text-amber-200">
            Live Remote Config not loaded yet — showing local cache or defaults. Connect Firebase API before publishing.
          </div>
        )}
        {/* REMOTE CONFIG TEMPLATE ACTIONS */}
        <div className="rounded-2xl border border-border bg-secondary p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-red-600/20 text-red-500">
              <SlidersHorizontal className="h-4 w-4" />
            </div>
            <h3 className="text-sm font-semibold text-foreground">Remote Config Template</h3>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button
              size="sm"
              variant="outline"
              onClick={handleCopyJson}
              className="h-8 gap-1.5 text-xs bg-secondary hover:bg-muted text-foreground border-border cursor-pointer"
            >
              {copied ? <CheckCircle2 className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? "Copied!" : "Copy JSON"}
            </Button>

            <Button
              size="sm"
              variant="outline"
              onClick={handleDownloadJson}
              className="h-8 gap-1.5 text-xs bg-secondary hover:bg-muted text-foreground border-border cursor-pointer"
            >
              <Download className="h-3.5 w-3.5" /> Download
            </Button>

            <a
              href="https://console.firebase.google.com/project/maqi-f2c36/config"
              target="_blank"
              rel="noreferrer"
              className="inline-flex h-8 items-center gap-1.5 rounded-md border border-border bg-secondary px-3 text-xs font-medium text-foreground hover:bg-muted transition"
            >
              Console <ExternalLink className="h-3 w-3" />
            </a>
          </div>
        </div>

        {/* 0. MOVIEBOX REMOTE DOMAIN & ENGINE RECOVERY */}
        <section className="glass rounded-2xl p-4 md:p-5 border border-emerald-500/30 bg-secondary space-y-3">
          <div className="flex items-center gap-2.5 pb-2 border-b border-border/60">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-emerald-500/15 text-emerald-400">
              <Globe className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-base font-semibold">MovieBox Overrides</h2>
              <p className="text-xs text-muted-foreground">
                Remote domain &amp; engine overrides (blank = default).
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <Field
              label="Mirror Web Hosts (moviebox_mirror_hosts)"
              hint="Comma-separated domains, e.g. h5-api.aoneroom.com,moviebox.ph"
            >
              <Input
                placeholder="Leave blank for built-in mirrors"
                value={draft.moviebox_mirror_hosts}
                onChange={(e) => set("moviebox_mirror_hosts", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>

            <Field
              label="Mobile BFF API Hosts (moviebox_mobile_hosts)"
              hint="Comma-separated BFF hosts, e.g. api.inmoviebox.com,api.moviebox.ph"
            >
              <Input
                placeholder="Leave blank for built-in BFF hosts"
                value={draft.moviebox_mobile_hosts}
                onChange={(e) => set("moviebox_mobile_hosts", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>

            <Field label="Override Referer (moviebox_referer)" hint={errors.moviebox_referer || "e.g. https://fmoviesunblocked.net/"}>
              <Input
                placeholder="https://..."
                value={draft.moviebox_referer}
                onChange={(e) => set("moviebox_referer", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>

            <Field label="Override H5 Origin (moviebox_h5_origin)" hint={errors.moviebox_h5_origin || "e.g. https://h5.aoneroom.com"}>
              <Input
                placeholder="https://..."
                value={draft.moviebox_h5_origin}
                onChange={(e) => set("moviebox_h5_origin", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>

            <Field label="Emergency FastAPI Relay URL (moviebox_fastapi_url)" hint={errors.moviebox_fastapi_url || "Optional external resolver fallback"}>
              <Input
                placeholder="https://..."
                value={draft.moviebox_fastapi_url}
                onChange={(e) => set("moviebox_fastapi_url", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>

            <Field label="Playback Engine Mode (moviebox_engine_mode)" hint="Controls Android MovieBox fallback order">
              <select
                value={draft.moviebox_engine_mode}
                onChange={(e) => set("moviebox_engine_mode", e.target.value)}
                className="w-full h-9 rounded-md border border-input bg-background px-3 py-1 text-xs font-mono"
              >
                <option value="">Default (AUTO)</option>
                <option value="AUTO">AUTO</option>
                <option value="DIRECT_FIRST">DIRECT_FIRST</option>
                <option value="FASTAPI_FIRST">FASTAPI_FIRST</option>
                <option value="FASTAPI_ONLY">FASTAPI_ONLY</option>
              </select>
            </Field>
          </div>
        </section>

        {/* 1. MAINTENANCE MODE */}
        <Card
          title="Maintenance Mode"
          k="maintenance_mode"
          on={draft.maintenance_mode}
          onToggle={(v) => set("maintenance_mode", v)}
          warn={
            draft.maintenance_mode
              ? "⚠️ App will be blocked for ALL users with the maintenance screen"
              : undefined
          }
        >
          <Field label="Maintenance Message shown to users" hint={errors.maintenance_message}>
            <Textarea
              rows={3}
              value={draft.maintenance_message}
              onChange={(e) => set("maintenance_message", e.target.value)}
              className="font-mono text-xs"
            />
          </Field>
        </Card>

        {/* 2. FORCE APP UPDATE */}
        <Card
          title="Force App Update (Remote Config)"
          k="force_update"
          on={draft.force_update}
          onToggle={(v) => set("force_update", v)}
          warn={draft.force_update ? "Users on an older version must update before watching" : undefined}
        >
          <Field label="Minimum Required Version (e.g. 1.0 or 1.3)" hint={errors.minimum_app_version}>
            <Input
              inputMode="decimal"
              value={draft.minimum_app_version}
              onChange={(e) => set("minimum_app_version", e.target.value)}
              className="font-mono"
            />
          </Field>
          <Field label="New APK Download Link" hint={errors.update_url}>
            <Textarea
              rows={2}
              value={draft.update_url}
              onChange={(e) => set("update_url", e.target.value)}
              className="font-mono text-xs"
            />
          </Field>
        </Card>

        {/* 3. GLOBAL POPUP ANNOUNCEMENT */}
        <Card
          title="Global Popup Announcement"
          k="announcement_enabled"
          on={draft.announcement_enabled}
          onToggle={(v) => set("announcement_enabled", v)}
        >
          <Field
            label="Announcement ID"
            hint={
              errors.announcement_id ??
              "Change ID (e.g. v2_update) to re-show the popup to users who already dismissed it"
            }
          >
            <Input
              value={draft.announcement_id}
              onChange={(e) => set("announcement_id", e.target.value)}
              className="font-mono"
            />
          </Field>
          <Field label="Notice Title" hint={errors.announcement_title}>
            <Input
              value={draft.announcement_title}
              onChange={(e) => set("announcement_title", e.target.value)}
            />
          </Field>
          <Field label="Notice Message" hint={errors.announcement_message}>
            <Textarea
              rows={3}
              value={draft.announcement_message}
              onChange={(e) => set("announcement_message", e.target.value)}
            />
          </Field>
          {draft.announcement_enabled && (
            <div className="rounded-xl border border-primary/30 bg-primary/10 p-3.5">
              <p className="eyebrow mb-1 text-primary">In-App Preview</p>
              <p className="font-semibold text-foreground">{draft.announcement_title || "Notice Title"}</p>
              <p className="text-sm text-muted-foreground mt-0.5">
                {draft.announcement_message || "Message content..."}
              </p>
            </div>
          )}
        </Card>

        {/* 3b. FEATURE KILL SWITCHES */}
        <section className="glass rounded-2xl p-4 md:p-5 border border-amber-500/30 bg-secondary space-y-4">
          <div className="flex items-center gap-2.5 pb-2 border-b border-border/60">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-amber-500/15 text-amber-400">
              <Power className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-base font-semibold">Feature Kill Switches</h2>
              <p className="text-xs text-muted-foreground">
                Instantly toggle app modules ON/OFF remotely without pushing an APK update.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label className="flex items-center justify-between rounded-xl border border-border/60 bg-background/40 px-3.5 py-3 text-xs">
              <div>
                <span className="font-semibold text-foreground block">Downloader Engine</span>
                <span className="font-mono text-[10px] text-muted-foreground">feature_downloader_enabled</span>
              </div>
              <Switch
                checked={draft.feature_downloader_enabled}
                onCheckedChange={(v) => set("feature_downloader_enabled", v)}
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-border/60 bg-background/40 px-3.5 py-3 text-xs">
              <div>
                <span className="font-semibold text-foreground block">Anime Tab &amp; Section</span>
                <span className="font-mono text-[10px] text-muted-foreground">feature_anime_enabled</span>
              </div>
              <Switch
                checked={draft.feature_anime_enabled}
                onCheckedChange={(v) => set("feature_anime_enabled", v)}
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-border/60 bg-background/40 px-3.5 py-3 text-xs">
              <div>
                <span className="font-semibold text-foreground block">Cloud Watchlist Sync</span>
                <span className="font-mono text-[10px] text-muted-foreground">feature_watchlist_sync_enabled</span>
              </div>
              <Switch
                checked={draft.feature_watchlist_sync_enabled}
                onCheckedChange={(v) => set("feature_watchlist_sync_enabled", v)}
              />
            </label>
            <label className="flex items-center justify-between rounded-xl border border-border/60 bg-background/40 px-3.5 py-3 text-xs">
              <div>
                <span className="font-semibold text-foreground block">Support / Promo Banner</span>
                <span className="font-mono text-[10px] text-muted-foreground">feature_support_banner_enabled</span>
              </div>
              <Switch
                checked={draft.feature_support_banner_enabled}
                onCheckedChange={(v) => set("feature_support_banner_enabled", v)}
              />
            </label>
          </div>

          {draft.feature_support_banner_enabled && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-1">
              <Field label="Banner Text">
                <Input
                  placeholder="e.g. Join our Telegram for fastest updates!"
                  value={draft.support_banner_text}
                  onChange={(e) => set("support_banner_text", e.target.value)}
                />
              </Field>
              <Field label="Banner Action URL" hint={errors.support_banner_url}>
                <Input
                  placeholder="https://..."
                  value={draft.support_banner_url}
                  onChange={(e) => set("support_banner_url", e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
            </div>
          )}
        </section>

        {/* 3c. APP SHARE & SOCIAL LINKS MANAGER */}
        <section className="glass rounded-2xl p-4 md:p-5 border border-sky-500/30 bg-secondary space-y-4">
          <div className="flex items-center gap-2.5 pb-2 border-b border-border/60">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-sky-500/15 text-sky-400">
              <Share2 className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-base font-semibold">Share &amp; Social Links</h2>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <Field label="Share / Download URL (share_url)" hint={errors.share_url}>
              <Input
                placeholder="https://maqiii.web.app/download"
                value={draft.share_url}
                onChange={(e) => set("share_url", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>
            <Field label="Telegram Channel URL (telegram_url)" hint={errors.telegram_url}>
              <Input
                placeholder="https://t.me/..."
                value={draft.telegram_url}
                onChange={(e) => set("telegram_url", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>
            <Field label="Instagram URL (instagram_url)" hint={errors.instagram_url}>
              <Input
                placeholder="https://instagram.com/..."
                value={draft.instagram_url}
                onChange={(e) => set("instagram_url", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>
            <Field label="Support / Contact URL (support_url)" hint={errors.support_url}>
              <Input
                placeholder="https://..."
                value={draft.support_url}
                onChange={(e) => set("support_url", e.target.value)}
                className="font-mono text-xs"
              />
            </Field>
          </div>
          <Field label="Custom Share Message (use {url} placeholder)">
            <Textarea
              rows={2}
              value={draft.share_message}
              onChange={(e) => set("share_message", e.target.value)}
              className="text-xs"
            />
          </Field>
        </section>

        {/* 3d. ADS & MONETIZATION (FIRESTORE app_config/ads) */}
        <section className="glass rounded-2xl p-4 md:p-5 border border-emerald-500/30 bg-secondary space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-border/60">
            <div className="flex items-center gap-2.5">
              <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-500/15 text-emerald-400">
                <Sparkles className="h-5 w-5" />
              </div>
              <div>
                <h2 className="text-base font-semibold">Ads & Monetization</h2>
                <p className="text-xs text-muted-foreground">
                  Remote control Adsterra + Monetag rotation, Play Gate timer, and 320x50 banners (app_config/ads).
                </p>
              </div>
            </div>
            <div className="flex items-center gap-2">
              <span className="text-xs text-muted-foreground">Master Ads</span>
              <Switch
                checked={adsConfig.ads_enabled}
                onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, ads_enabled: v }))}
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Ad Network Mode" hint="rotate = 50/50 Adsterra & Monetag with auto-fallback">
              <select
                value={adsConfig.ad_network_mode}
                onChange={(e) =>
                  setAdsConfig((a) => ({ ...a, ad_network_mode: e.target.value as AdNetworkMode }))
                }
                className="w-full h-9 rounded-md border border-input bg-background px-3 py-1 text-xs font-mono"
              >
                <option value="rotate">rotate (50/50 + fallback)</option>
                <option value="adsterra">adsterra only</option>
                <option value="monetag">monetag only</option>
                <option value="off">off (disable all ads)</option>
              </select>
            </Field>
            <Field label="Min Version Code for Ads" hint="v1.5 = 6 (older builds skip ads)">
              <Input
                type="number"
                value={adsConfig.min_version_for_ads}
                onChange={(e) =>
                  setAdsConfig((a) => ({ ...a, min_version_for_ads: Number(e.target.value) || 6 }))
                }
                className="font-mono"
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Adsterra Direct Link URL">
              <Input
                value={adsConfig.adsterra_direct_url}
                onChange={(e) => setAdsConfig((a) => ({ ...a, adsterra_direct_url: e.target.value }))}
                className="font-mono text-xs"
              />
            </Field>
            <Field label="Monetag Direct Link URL">
              <Input
                value={adsConfig.monetag_direct_url}
                onChange={(e) => setAdsConfig((a) => ({ ...a, monetag_direct_url: e.target.value }))}
                className="font-mono text-xs"
              />
            </Field>
          </div>

          <div className="rounded-xl border border-border/60 bg-background/40 p-3.5 space-y-3">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold text-foreground">Play Gate (Sponsor Unlock Pass)</p>
                <p className="text-[11px] text-muted-foreground">Offline downloads are always free.</p>
              </div>
              <Switch
                checked={adsConfig.gate_enabled}
                onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, gate_enabled: v }))}
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <Field label="Unlock Hours">
                <Input
                  type="number"
                  value={adsConfig.unlock_hours}
                  onChange={(e) => setAdsConfig((a) => ({ ...a, unlock_hours: Number(e.target.value) || 0 }))}
                  className="font-mono"
                />
              </Field>
              <Field label="Countdown (sec)" hint="3–30 seconds">
                <Input
                  type="number"
                  value={adsConfig.countdown_seconds}
                  onChange={(e) =>
                    setAdsConfig((a) => ({ ...a, countdown_seconds: Number(e.target.value) || 10 }))
                  }
                  className="font-mono"
                />
              </Field>
              <Field label="New User Grace (min)">
                <Input
                  type="number"
                  value={adsConfig.grace_new_user_minutes}
                  onChange={(e) =>
                    setAdsConfig((a) => ({ ...a, grace_new_user_minutes: Number(e.target.value) || 0 }))
                  }
                  className="font-mono"
                />
              </Field>
            </div>

            <Field label="Gate Dialog Title">
              <Input
                value={adsConfig.gate_title}
                onChange={(e) => setAdsConfig((a) => ({ ...a, gate_title: e.target.value }))}
              />
            </Field>
            <Field label="Gate Dialog Message" hint="Use {hours} placeholder">
              <Textarea
                rows={2}
                value={adsConfig.gate_message}
                onChange={(e) => setAdsConfig((a) => ({ ...a, gate_message: e.target.value }))}
                className="text-xs"
              />
            </Field>
          </div>

          <div className="rounded-xl border border-border/60 bg-background/40 p-3.5 space-y-3">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold text-foreground">Collapsible 320x50 Banners</p>
                <p className="text-[11px] text-muted-foreground">Auto-collapses if disabled or failed.</p>
              </div>
              <Switch
                checked={adsConfig.banner_enabled}
                onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, banner_enabled: v }))}
              />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <label className="flex items-center justify-between rounded-lg border border-border/50 px-3 py-2 text-xs">
                <span>Home Banner</span>
                <Switch
                  checked={adsConfig.banner_on_home}
                  onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, banner_on_home: v }))}
                />
              </label>
              <label className="flex items-center justify-between rounded-lg border border-border/50 px-3 py-2 text-xs">
                <span>Search Banner</span>
                <Switch
                  checked={adsConfig.banner_on_search}
                  onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, banner_on_search: v }))}
                />
              </label>
              <label className="flex items-center justify-between rounded-lg border border-border/50 px-3 py-2 text-xs">
                <span>Details Banner</span>
                <Switch
                  checked={adsConfig.banner_on_details}
                  onCheckedChange={(v) => setAdsConfig((a) => ({ ...a, banner_on_details: v }))}
                />
              </label>
            </div>
            <Field label="Adsterra 320x50 Banner HTML/JS Snippet">
              <Textarea
                rows={4}
                value={adsConfig.adsterra_banner_html}
                onChange={(e) => setAdsConfig((a) => ({ ...a, adsterra_banner_html: e.target.value }))}
                className="font-mono text-[11px]"
              />
            </Field>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Field label="Custom Sponsor Banner Image URL (optional override)">
                <Input
                  placeholder="https://..."
                  value={adsConfig.custom_sponsor_banner_image_url}
                  onChange={(e) =>
                    setAdsConfig((a) => ({ ...a, custom_sponsor_banner_image_url: e.target.value }))
                  }
                  className="font-mono text-xs"
                />
              </Field>
              <Field label="Custom Sponsor Click URL (optional)">
                <Input
                  placeholder="https://..."
                  value={adsConfig.custom_sponsor_banner_click_url}
                  onChange={(e) =>
                    setAdsConfig((a) => ({ ...a, custom_sponsor_banner_click_url: e.target.value }))
                  }
                  className="font-mono text-xs"
                />
              </Field>
            </div>
          </div>

          <Button onClick={handlePublishAds} disabled={adsBusy} className="w-full sm:w-auto">
            <Save className="h-4 w-4 mr-2" />
            {adsBusy ? "Publishing..." : "Publish Ads Config"}
          </Button>
        </section>

        {/* 4. IN-APP OTA APK PUBLISHER (FIRESTORE app_config/update) */}
        <section className="glass rounded-2xl p-4 md:p-5 border border-indigo-500/30 bg-secondary space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-border/60">
            <div className="flex items-center gap-2.5">
              <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-500/15 text-indigo-400">
                <Rocket className="h-5 w-5" />
              </div>
              <div>
                <h2 className="text-base font-semibold">OTA Update</h2>
              </div>
            </div>
            <div className="flex items-center gap-2">
              <span className="text-xs text-muted-foreground">Force Update</span>
              <Switch
                checked={otaConfig.force_update}
                onCheckedChange={(v) => setOtaConfig((o) => ({ ...o, force_update: v }))}
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Latest Version Code" hint="Integer > installed build (e.g. 4)">
              <Input
                type="number"
                value={otaConfig.latest_version_code}
                onChange={(e) =>
                  setOtaConfig((o) => ({ ...o, latest_version_code: Number(e.target.value) || 1 }))
                }
                className="font-mono"
              />
            </Field>
            <Field label="Latest Version Name" hint="Display string (e.g. 1.3.0)">
              <Input
                value={otaConfig.latest_version_name}
                onChange={(e) => setOtaConfig((o) => ({ ...o, latest_version_name: e.target.value }))}
                className="font-mono"
              />
            </Field>
            <Field label="Min Supported Version Code" hint="Older builds force-update">
              <Input
                type="number"
                value={otaConfig.min_supported_version}
                onChange={(e) =>
                  setOtaConfig((o) => ({ ...o, min_supported_version: Number(e.target.value) || 1 }))
                }
                className="font-mono"
              />
            </Field>
          </div>

          <Field label="Update Dialog Title">
            <Input
              value={otaConfig.update_title}
              onChange={(e) => setOtaConfig((o) => ({ ...o, update_title: e.target.value }))}
            />
          </Field>

          <Field label="Direct APK Download URL" hint="Direct .apk URL (GitHub Release / CDN) downloaded by Android">
            <Input
              value={otaConfig.apk_download_url}
              onChange={(e) => setOtaConfig((o) => ({ ...o, apk_download_url: e.target.value }))}
              className="font-mono text-xs"
            />
          </Field>

          <Field label="Changelog (Whats New)">
            <Textarea
              rows={3}
              value={otaConfig.update_changelog}
              onChange={(e) => setOtaConfig((o) => ({ ...o, update_changelog: e.target.value }))}
              className="text-xs"
            />
          </Field>

          <div className="rounded-xl border border-border/60 bg-background/50 px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="text-muted-foreground">
              Live <code className="font-mono text-foreground">maqi-config</code> CDN:{" "}
              {cdnMeta == null ? (
                "checking..."
              ) : cdnMeta.ok ? (
                <strong className={`font-mono ${cdnMeta.code !== otaConfig.latest_version_code ? "text-amber-400" : "text-emerald-400"}`}>
                  v{cdnMeta.name} (code {cdnMeta.code})
                  {cdnMeta.code !== otaConfig.latest_version_code ? " · out of sync" : " · synced"}
                </strong>
              ) : (
                <strong className="text-red-400 font-mono">unreachable</strong>
              )}
            </span>
            <span className="text-[10px] text-muted-foreground">Android reads CDN first (0 Firestore reads)</span>
          </div>

          <div className="flex flex-wrap justify-end gap-2">
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                const payload = {
                  schemaVersion: 1,
                  updatedAt: Date.now(),
                  global: { ...draft },
                  update: { ...otaConfig },
                  ads: { ...adsConfig },
                  content_overrides: [],
                  banned_devices: [],
                };
                const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
                const url = URL.createObjectURL(blob);
                const a = document.createElement("a");
                a.href = url;
                a.download = "config.json";
                a.click();
                URL.revokeObjectURL(url);
                toast.success("Exported unified config.json for maqi-config CDN");
              }}
              className="gap-1.5 cursor-pointer"
            >
              <Download className="h-3.5 w-3.5" />
              Export config.json
            </Button>
            <Button
              size="sm"
              disabled={otaBusy}
              onClick={handleSaveOta}
              className="gap-1.5 bg-indigo-600 hover:bg-indigo-700 text-white font-semibold cursor-pointer"
            >
              <Save className="h-3.5 w-3.5" />
              {otaBusy ? "Publishing..." : "Publish OTA Update"}
            </Button>
          </div>
        </section>
      </div>

      {/* FLOATING ACTION BAR FOR PUBLISHING CHANGES */}
      {changed.length > 0 && (
        <div className="fixed inset-x-0 bottom-[60px] z-30 border-t border-border bg-card/95 backdrop-blur-xl px-4 py-3 md:bottom-0 md:left-60 shadow-2xl">
          <div className="mx-auto flex max-w-5xl items-center justify-between gap-3">
            <p className="text-xs text-muted-foreground">
              <span className="text-foreground font-semibold">{changed.length}</span> pending change
              {changed.length > 1 ? "s" : ""}
              {hasErrors && <span className="text-destructive"> · please fix errors</span>}
            </p>
            <div className="flex gap-2">
              <Button size="sm" variant="ghost" onClick={() => setDraft(published)}>
                Discard
              </Button>
              <Button
                size="sm"
                disabled={hasErrors || busy}
                onClick={publish}
                className="bg-red-600 hover:bg-red-700 text-white shadow-lg shadow-red-600/20 font-semibold cursor-pointer"
              >
                {busy ? "Publishing..." : "Publish to App & Firebase"}
              </Button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}

function Card({
  title,
  k,
  on,
  onToggle,
  warn,
  children,
}: {
  title: string;
  k: string;
  on: boolean;
  onToggle: (v: boolean) => void;
  warn?: string | undefined;
  children: ReactNode;
}) {
  return (
    <section className="glass rounded-2xl p-4 md:p-5 border border-border bg-secondary">
      <div className="flex items-center justify-between gap-3 pb-3">
        <div>
          <h2 className="text-base font-semibold">{title}</h2>
          <p className="font-mono text-xs text-muted-foreground">{k}</p>
        </div>
        <Switch checked={on} aria-label={title} onCheckedChange={onToggle} />
      </div>
      {warn && (
        <p className="mb-3 rounded-lg border border-warning/30 bg-warning/10 p-2.5 text-xs text-warning">
          {warn}
        </p>
      )}
      <div className="space-y-3">{children}</div>
    </section>
  );
}
