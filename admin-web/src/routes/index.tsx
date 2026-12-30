import { useEffect, useState } from "react";
import { createFileRoute, Link } from "@tanstack/react-router";
import {
  Activity,
  UserCheck,
  UserX,
  Smartphone,
  ShieldAlert,
  Download,
  Megaphone,
  RefreshCw,
  ArrowUpRight,
  Sparkles,
  Rows3,
  Server,
  Bell,
  Users,
  SlidersHorizontal,
  Database,
  Clock,
  Inbox,
  Bug,
  Globe,
  Cloud,
} from "lucide-react";
import { toast } from "sonner";
import { PageHeader, Poster, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { changedKeys, useAdmin } from "@/services/store";
import {
  APP_UPDATE_DEFAULTS,
  REMOTE_CONFIG_DEFAULTS,
  type AppUpdateConfig,
  type RemoteConfig,
} from "@/services/remote-config";
import {
  auth,
  fetchDeviceTelemetryStats,
  loadAppUpdateConfig,
  loadLiveRemoteConfig,
  loginWithGoogle,
  publishLiveRemoteConfig,
  type DeviceTelemetryStats,
} from "@/lib/firebase";
import { fetchPlaybackErrors, fetchUserReports } from "@/lib/firebase-ops";

const STATIC_CONFIG_CDN_URL = "https://maqi-config.jojo219884.workers.dev/config.json";

export const Route = createFileRoute("/")({
  head: () => ({
    meta: [
      { title: "Overview — MaQi Admin" },
      { name: "description", content: "Status of MaQi sections, curated collections, banners and live telemetry." },
      { property: "og:title", content: "Overview — MaQi Admin" },
      { property: "og:description", content: "Status of MaQi sections, curated collections, banners and live telemetry." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: Overview,
});

interface CdnStatus {
  ok: boolean;
  latencyMs: number;
  versionCode?: number;
  versionName?: string;
}

function Overview() {
  const s = useAdmin();
  const [telemetry, setTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [remoteCfg, setRemoteCfg] = useState<Partial<RemoteConfig> | null>(null);
  const [otaCfg, setOtaCfg] = useState<AppUpdateConfig | null>(null);
  const [pendingReports, setPendingReports] = useState<number | null>(null);
  const [errors24h, setErrors24h] = useState<number | null>(null);
  const [cdnStatus, setCdnStatus] = useState<CdnStatus | null>(null);
  const [syncing, setSyncing] = useState(false);
  const [togglingMaint, setTogglingMaint] = useState(false);

  async function probeStaticCdn(): Promise<CdnStatus> {
    const start = Date.now();
    try {
      const res = await fetch(STATIC_CONFIG_CDN_URL, { cache: "no-store" });
      const latencyMs = Date.now() - start;
      if (!res.ok) return { ok: false, latencyMs };
      const json = (await res.json()) as { update?: { latest_version_code?: number; latest_version_name?: string } };
      return {
        ok: true,
        latencyMs,
        versionCode: json?.update?.latest_version_code,
        versionName: json?.update?.latest_version_name,
      };
    } catch {
      return { ok: false, latencyMs: Date.now() - start };
    }
  }

  async function loadOverviewLive() {
    setSyncing(true);
    try {
      const [telem, rc, ota, reportsRes, errsRes, cdn] = await Promise.all([
        fetchDeviceTelemetryStats().catch(() => null),
        loadLiveRemoteConfig().catch(() => null),
        loadAppUpdateConfig().catch(() => null),
        fetchUserReports().catch(() => null),
        fetchPlaybackErrors().catch(() => null),
        probeStaticCdn(),
      ]);
      if (telem) setTelemetry(telem);
      if (rc) setRemoteCfg(rc);
      if (ota) setOtaCfg(ota);
      if (reportsRes) {
        setPendingReports(reportsRes.reports.filter((r) => r.status === "pending").length);
      }
      if (errsRes) {
        const cutoff = Date.now() - 24 * 60 * 60 * 1000;
        setErrors24h(errsRes.errors.filter((e) => (e.createdAt || 0) >= cutoff).length);
      }
      setCdnStatus(cdn);
    } finally {
      setSyncing(false);
    }
  }

  useEffect(() => {
    void loadOverviewLive();
  }, []);

  async function handleQuickToggleMaintenance() {
    if (!auth.currentUser) {
      try {
        await loginWithGoogle();
      } catch (e: any) {
        toast.error(e?.message || "Please sign in with Firebase Admin Google account first");
        return;
      }
    }
    setTogglingMaint(true);
    try {
      const merged: RemoteConfig = {
        ...REMOTE_CONFIG_DEFAULTS,
        ...(remoteCfg || {}),
        maintenance_mode: !Boolean(remoteCfg?.maintenance_mode),
      };
      const res = await publishLiveRemoteConfig(merged);
      if (res.firestoreUpdated || res.rtdbUpdated || res.remoteConfigApiUpdated) {
        setRemoteCfg(merged);
        toast.success(
          merged.maintenance_mode
            ? "Maintenance Mode ENABLED globally"
            : "Maintenance Mode DISABLED — App live"
        );
      } else {
        toast.error(res.apiError || "Failed to update maintenance state");
      }
    } finally {
      setTogglingMaint(false);
    }
  }

  const maintActive = Boolean(remoteCfg?.maintenance_mode);
  const noticeActive = Boolean(remoteCfg?.announcement_enabled);
  const otaVersionName = otaCfg?.latest_version_name || APP_UPDATE_DEFAULTS.latest_version_name;
  const otaVersionCode = otaCfg?.latest_version_code ?? APP_UPDATE_DEFAULTS.latest_version_code;
  const cdnOutOfSync =
    cdnStatus?.ok && cdnStatus.versionCode !== undefined && cdnStatus.versionCode !== otaVersionCode;

  return (
    <>
      <PageHeader
        title="Overview"
        action={
          <Button
            size="sm"
            variant="outline"
            disabled={syncing}
            onClick={() => void loadOverviewLive()}
            className="h-8 gap-1.5 text-xs cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${syncing ? "animate-spin" : ""}`} />
            Sync Live
          </Button>
        }
      />
      <Ready>
        {s.draft && (() => {
          const d = s.draft;
          const stats = [
            { to: "/sections", label: "Curated Collections", value: d.curated.length, sub: `${d.curated.filter((c) => c.enabled !== false).length} active` },
            { to: "/banners", label: "Hero banners", value: d.banners.filter((b) => b.enabled).length, sub: `of ${d.banners.length} active` },
            { to: "/sections", label: "Home sections", value: d.sections.filter((x) => x.enabled).length, sub: `of ${d.sections.length} enabled` },
            { to: "/providers", label: "Providers", value: d.providers.filter((p) => p.enabled).length, sub: `of ${d.providers.length} enabled` },
          ] as const;
          const pending = changedKeys(s).length;
          const hero = d.banners.find((b) => b.enabled);
          const topVersions = (telemetry?.versionBreakdown ?? []).slice(0, 4);
          const topCountries = (telemetry?.countryBreakdown ?? []).filter((c) => c.country && c.country !== "XX").slice(0, 4);

          const quickLinks = [
            { to: "/banners", label: "Hero Banners", sub: `${d.banners.filter((b) => b.enabled).length} active`, icon: Sparkles },
            { to: "/sections", label: "Home & Curated", sub: `${d.curated.length} lists`, icon: Rows3 },
            { to: "/providers", label: "Stream Sources", sub: `${d.providers.filter((p) => p.enabled).length} enabled`, icon: Server },
            { to: "/notifications", label: "Push Broadcast", sub: "FCM all_users", icon: Bell },
            { to: "/users", label: "Users & Devices", sub: `${telemetry?.totalDevices ?? 0} tracked`, icon: Users },
            { to: "/analytics", label: "Guest & DAU", sub: `${telemetry?.activeTodayCount ?? 0} today`, icon: Activity },
            { to: "/app-config", label: "App Config", sub: `v${otaVersionName}`, icon: SlidersHorizontal },
            { to: "/settings", label: "Systems", sub: "Rules & DB", icon: Database },
          ] as const;

          return (
            <div className="space-y-6 pb-20">
              {hero && (
                <Link to="/banners" className="group relative block aspect-[16/9] overflow-hidden glass rounded-2xl md:aspect-[21/8]">
                  {hero.imageUrl ? (
                    <img src={hero.imageUrl} alt={hero.title} className="absolute inset-0 h-full w-full object-cover" />
                  ) : (
                    <Poster imageKey={hero.imageKey} title={hero.title} className="absolute inset-0 aspect-auto h-full w-full rounded-none" />
                  )}
                  <div className="scrim-bottom absolute inset-0" />
                  <div className="absolute bottom-0 p-4">
                    <p className="eyebrow">Current lead banner</p>
                    <p className="font-display text-2xl font-semibold">{hero.title}</p>
                    <p className="text-sm text-muted-foreground">{hero.tagline}</p>
                  </div>
                </Link>
              )}

              {/* LIVE INFRA & ALERTS STRIP */}
              <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
                <Link
                  to="/edge-control"
                  className="glass rounded-2xl border border-border/60 p-3.5 hover:border-primary/40 transition flex flex-col gap-1.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-muted-foreground flex items-center gap-1.5">
                      <Cloud className="h-3.5 w-3.5 text-orange-400" /> maqi-config CDN
                    </span>
                    <Tag tone={cdnStatus == null ? "muted" : cdnStatus.ok ? (cdnOutOfSync ? "warning" : "success") : "danger"}>
                      {cdnStatus == null ? "—" : !cdnStatus.ok ? "Down" : cdnOutOfSync ? "Drift" : "Live"}
                    </Tag>
                  </div>
                  <p className="font-mono text-sm font-bold text-foreground">
                    {cdnStatus?.ok ? `v${cdnStatus.versionName || "?"} (#${cdnStatus.versionCode ?? "?"})` : "Unreachable"}
                  </p>
                  <p className="text-[10px] font-mono text-muted-foreground">
                    {cdnStatus ? `${cdnStatus.latencyMs}ms · 0 Firestore reads` : "Checking edge CDN..."}
                  </p>
                </Link>

                <Link
                  to="/analytics"
                  className="glass rounded-2xl border border-border/60 p-3.5 hover:border-primary/40 transition flex flex-col gap-1.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-muted-foreground flex items-center gap-1.5">
                      <Activity className="h-3.5 w-3.5 text-emerald-400" /> D1 Edge Telemetry
                    </span>
                    <Tag tone={telemetry?.telemetrySource === "cloudflare-d1" ? "success" : "muted"}>
                      {telemetry?.telemetrySource === "cloudflare-d1" ? "D1" : "Syncing"}
                    </Tag>
                  </div>
                  <p className="font-mono text-sm font-bold text-foreground">
                    {telemetry ? `${telemetry.activeTodayCount.toLocaleString()} DAU · ${telemetry.active7dCount.toLocaleString()} WAU` : "—"}
                  </p>
                  <p className="text-[10px] font-mono text-muted-foreground">
                    {telemetry ? `${telemetry.d1LatencyMs ?? 0}ms · +${telemetry.newTodayCount} new today` : "Loading D1 metrics..."}
                  </p>
                </Link>

                <Link
                  to="/inbox"
                  className="glass rounded-2xl border border-border/60 p-3.5 hover:border-primary/40 transition flex flex-col gap-1.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-muted-foreground flex items-center gap-1.5">
                      <Inbox className="h-3.5 w-3.5 text-blue-400" /> Pending Reports
                    </span>
                    <Tag tone={pendingReports && pendingReports > 0 ? "warning" : "success"}>
                      {pendingReports == null ? "—" : pendingReports > 0 ? "Review" : "Clear"}
                    </Tag>
                  </div>
                  <p className="font-mono text-sm font-bold text-foreground">
                    {pendingReports ?? "—"} open
                  </p>
                  <p className="text-[10px] text-muted-foreground">Broken streams &amp; requests</p>
                </Link>

                <Link
                  to="/telemetry"
                  className="glass rounded-2xl border border-border/60 p-3.5 hover:border-primary/40 transition flex flex-col gap-1.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-muted-foreground flex items-center gap-1.5">
                      <Bug className="h-3.5 w-3.5 text-red-400" /> Playback Errors (24h)
                    </span>
                    <Tag tone={errors24h && errors24h > 10 ? "danger" : errors24h && errors24h > 0 ? "warning" : "success"}>
                      {errors24h == null ? "—" : errors24h > 10 ? "Spike" : "Healthy"}
                    </Tag>
                  </div>
                  <p className="font-mono text-sm font-bold text-foreground">
                    {errors24h ?? "—"} sampled
                  </p>
                  <p className="text-[10px] text-muted-foreground">1% sample · Mochi vs Kuro</p>
                </Link>
              </div>

              {/* LIVE GUEST / DAU TELEMETRY STRIP */}
              <Link
                to="/analytics"
                className="block glass rounded-2xl border border-border/60 p-4 hover:border-primary/40 transition"
              >
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex flex-wrap items-center gap-5 text-xs">
                    <span className="flex items-center gap-1.5">
                      <Smartphone className="h-4 w-4 text-indigo-400" />
                      <strong className="font-mono text-sm">{telemetry?.totalDevices ?? "—"}</strong>{" "}
                      <span className="text-muted-foreground">Devices</span>
                    </span>
                    <span className="flex items-center gap-1.5">
                      <UserX className="h-4 w-4 text-amber-400" />
                      <strong className="font-mono text-sm text-amber-400">
                        {telemetry?.guestDevices ?? "—"}
                      </strong>{" "}
                      <span className="text-muted-foreground">
                        Guest ({telemetry?.guestPercentage ?? 0}%)
                      </span>
                    </span>
                    <span className="flex items-center gap-1.5">
                      <Activity className="h-4 w-4 text-emerald-400" />
                      <strong className="font-mono text-sm text-emerald-400">
                        {telemetry?.activeTodayCount ?? "—"}
                      </strong>{" "}
                      <span className="text-muted-foreground">Active 24h</span>
                    </span>
                    <span className="flex items-center gap-1.5">
                      <UserCheck className="h-4 w-4 text-blue-400" />
                      <strong className="font-mono text-sm">
                        {telemetry?.registeredAccountsCount ?? "—"}
                      </strong>{" "}
                      <span className="text-muted-foreground">Accounts</span>
                    </span>
                  </div>
                  <span className="text-xs font-semibold text-primary">Live Telemetry &rarr;</span>
                </div>
              </Link>

              {/* VERSION ROLLOUT & TOP COUNTRIES */}
              {(topVersions.length > 0 || topCountries.length > 0) && (
                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <div className="glass rounded-2xl border border-border/60 p-4 space-y-2.5">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-semibold text-foreground">Version Rollout (D1)</span>
                      <Link to="/analytics" className="text-[11px] text-primary hover:underline">Details &rarr;</Link>
                    </div>
                    {topVersions.length === 0 ? (
                      <p className="text-xs text-muted-foreground">No version data yet.</p>
                    ) : (
                      <div className="space-y-2">
                        {topVersions.map((v) => (
                          <div key={`${v.version}-${v.code}`} className="space-y-1">
                            <div className="flex justify-between text-[11px] font-mono">
                              <span className="text-foreground font-semibold">
                                {v.version} <span className="text-muted-foreground">(#{v.code})</span>
                              </span>
                              <span className="text-muted-foreground">{v.count.toLocaleString()} ({v.pct}%)</span>
                            </div>
                            <div className="h-1.5 rounded-full bg-secondary overflow-hidden">
                              <div
                                className="h-full rounded-full bg-indigo-500"
                                style={{ width: `${Math.max(3, v.pct)}%` }}
                              />
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  <div className="glass rounded-2xl border border-border/60 p-4 space-y-2.5">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <Globe className="h-3.5 w-3.5 text-sky-400" /> Top Regions (D1)
                      </span>
                      <Link to="/users" className="text-[11px] text-primary hover:underline">Devices &rarr;</Link>
                    </div>
                    {topCountries.length === 0 ? (
                      <p className="text-xs text-muted-foreground">Geo data syncing...</p>
                    ) : (
                      <div className="grid grid-cols-2 gap-2">
                        {topCountries.map((c) => {
                          const pct = telemetry?.totalDevices
                            ? Math.round((c.count / telemetry.totalDevices) * 100)
                            : 0;
                          return (
                            <div
                              key={c.country}
                              className="rounded-xl border border-border/60 bg-background/50 px-3 py-2 flex items-center justify-between text-xs font-mono"
                            >
                              <span className="font-bold text-foreground">{c.country}</span>
                              <span className="text-muted-foreground">{c.count} ({pct}%)</span>
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </div>
                </div>
              )}

              {/* QUICK APP CONTROLS (1-TAP MAINTENANCE, OTA UPDATE, NOTICE) */}
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                <div className="glass rounded-2xl border border-border/60 p-4 flex flex-col justify-between gap-3">
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <p className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <ShieldAlert className={`h-4 w-4 ${maintActive ? "text-red-400" : "text-emerald-400"}`} />
                        Maintenance Lock
                      </p>
                      <p className="text-[11px] text-muted-foreground mt-0.5 line-clamp-2">
                        {maintActive
                          ? remoteCfg?.maintenance_message || "App locked for maintenance"
                          : "App is live and streaming normally"}
                      </p>
                    </div>
                    <Tag tone={maintActive ? "warning" : "success"}>
                      {maintActive ? "Locked" : "Live"}
                    </Tag>
                  </div>
                  <Button
                    size="sm"
                    variant={maintActive ? "default" : "outline"}
                    disabled={togglingMaint}
                    onClick={() => void handleQuickToggleMaintenance()}
                    className="w-full h-8 text-xs cursor-pointer"
                  >
                    {togglingMaint
                      ? "Updating..."
                      : maintActive
                      ? "Disable Maintenance Mode"
                      : "Enable Maintenance Lock"}
                  </Button>
                </div>

                <Link
                  to="/app-config"
                  className="glass rounded-2xl border border-border/60 p-4 flex flex-col justify-between gap-3 hover:border-primary/40 transition"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <p className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <Download className="h-4 w-4 text-blue-400" />
                        In-App OTA Update
                      </p>
                      <p className="text-[11px] text-muted-foreground mt-0.5 font-mono">
                        v{otaVersionName} (code {otaVersionCode})
                      </p>
                      {cdnOutOfSync && (
                        <p className="text-[10px] text-amber-400 mt-0.5 font-mono">
                          CDN is on code {cdnStatus?.versionCode} — sync needed
                        </p>
                      )}
                    </div>
                    <Tag tone={otaCfg?.force_update ? "warning" : "muted"}>
                      {otaCfg?.force_update ? "Forced" : "Optional"}
                    </Tag>
                  </div>
                  <span className="text-[11px] text-primary font-semibold flex items-center justify-between">
                    <span>Configure OTA</span>
                    <ArrowUpRight className="h-3.5 w-3.5" />
                  </span>
                </Link>

                <Link
                  to="/app-config"
                  className="glass rounded-2xl border border-border/60 p-4 flex flex-col justify-between gap-3 hover:border-primary/40 transition"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <Megaphone className="h-4 w-4 text-amber-400" />
                        In-App Popup Notice
                      </p>
                      <p className="text-[11px] text-muted-foreground mt-0.5 truncate">
                        {remoteCfg?.announcement_title || "No active announcement"}
                      </p>
                    </div>
                    <Tag tone={noticeActive ? "primary" : "muted"}>
                      {noticeActive ? "Active" : "Hidden"}
                    </Tag>
                  </div>
                  <span className="text-[11px] text-primary font-semibold flex items-center justify-between">
                    <span>Edit Notice</span>
                    <ArrowUpRight className="h-3.5 w-3.5" />
                  </span>
                </Link>
              </div>

              <div className="grid grid-cols-2 gap-px overflow-hidden glass rounded-2xl bg-border md:grid-cols-4">
                {stats.map((x) => (
                  <Link key={x.label} to={x.to} className="bg-background p-4 hover:bg-card">
                    <p className="eyebrow">{x.label}</p>
                    <p className="mt-2 font-display text-3xl font-semibold">{x.value}</p>
                    <p className="text-xs text-muted-foreground">{x.sub}</p>
                  </Link>
                ))}
              </div>

              {/* QUICK TOOLS GRID */}
              <div className="space-y-2.5">
                <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                  Quick Navigation
                </p>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
                  {quickLinks.map((item) => {
                    const Icon = item.icon;
                    return (
                      <Link
                        key={item.label}
                        to={item.to}
                        className="glass rounded-xl border border-border/60 p-3 flex items-center justify-between gap-2 hover:border-primary/40 hover:bg-secondary/40 transition"
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <div className="h-8 w-8 rounded-lg bg-primary/10 text-primary flex items-center justify-center shrink-0">
                            <Icon className="h-4 w-4" />
                          </div>
                          <div className="min-w-0">
                            <p className="text-xs font-semibold text-foreground truncate">{item.label}</p>
                            <p className="text-[10px] text-muted-foreground truncate font-mono">{item.sub}</p>
                          </div>
                        </div>
                        <ArrowUpRight className="h-3.5 w-3.5 text-muted-foreground shrink-0" />
                      </Link>
                    );
                  })}
                </div>
              </div>

              {/* RECENT ACTIVITY LOG */}
              <div className="glass rounded-2xl border border-border/60 overflow-hidden">
                <div className="px-4 py-3 border-b border-border/60 flex items-center justify-between">
                  <span className="text-xs font-semibold flex items-center gap-2">
                    <Clock className="h-3.5 w-3.5 text-muted-foreground" />
                    Recent Activity
                  </span>
                  <Link to="/settings" className="text-[11px] text-primary hover:underline">
                    Full Audit Log &rarr;
                  </Link>
                </div>
                {s.log.length === 0 ? (
                  <div className="p-4 text-xs text-muted-foreground">
                    {pending
                      ? `${pending} area(s) have unpublished draft changes.`
                      : "All sections synced live — no unpublished changes."}
                  </div>
                ) : (
                  <ul className="divide-y divide-border/60">
                    {s.log.slice(0, 5).map((entry) => (
                      <li key={entry.id} className="px-4 py-2.5 flex items-center justify-between gap-3 text-xs">
                        <div className="flex items-center gap-2 min-w-0">
                          <span className="px-1.5 py-0.5 rounded bg-secondary font-mono text-[10px] uppercase font-semibold shrink-0">
                            {entry.action}
                          </span>
                          <span className="text-foreground truncate">{entry.target}</span>
                        </div>
                        <time className="font-mono text-[10px] text-muted-foreground shrink-0">
                          {new Date(entry.at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}
                        </time>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          );
        })()}
      </Ready>
    </>
  );
}
