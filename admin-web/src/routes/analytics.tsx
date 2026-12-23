import { createFileRoute } from "@tanstack/react-router";
import { useState, useEffect } from "react";
import {
  Activity,
  Bell,
  Check,
  CheckCircle2,
  Copy,
  Cpu,
  Database,
  ExternalLink,
  LogIn,
  PackageCheck,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  UserCheck,
  Users,
  UserX,
  Zap,
} from "lucide-react";
import { PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { pageHead } from "@/lib/head";
import { toast } from "sonner";
import {
  auth,
  firebaseConfig,
  fetchDeviceTelemetryStats,
  fetchNotificationHistory,
  loginWithGoogle,
  onAuthStateChanged,
  type BroadcastNotification,
  type DeviceTelemetryStats,
} from "@/lib/firebase";
import { FIRESTORE_RULES_TEXT, RTDB_RULES_TEXT } from "@/lib/firebase-rules";
import { FirebaseAnalyticsWidget } from "@/components/admin/FirebaseAnalyticsWidget";
import { FirebaseQuotaCard } from "@/components/admin/FirebaseQuotaCard";
import { AdminAuthModal } from "@/components/admin/AdminAuthModal";
import type { User } from "firebase/auth";

export const Route = createFileRoute("/analytics")({
  head: pageHead(
    "Analytics",
    "Real-time Guest vs Signed-In device telemetry, DAU/WAU, APK versions, and Firebase capacity."
  ),
  component: AnalyticsPage,
});

function formatRelativeTime(ts: number): string {
  if (!ts || ts <= 0) return "Unknown";
  const diffSec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (diffSec < 60) return `${diffSec}s ago`;
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m ago`;
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}h ago`;
  return `${Math.floor(diffSec / 86400)}d ago`;
}

function AnalyticsPage() {
  const [currentUser, setCurrentUser] = useState<User | null>(auth.currentUser);
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [copiedRule, setCopiedRule] = useState<"fs" | "rtdb" | null>(null);
  const [telemetry, setTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [recentAlerts, setRecentAlerts] = useState<BroadcastNotification[]>([]);

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, (u) => {
      setCurrentUser(u);
      void loadTelemetry(false);
    });
    void loadTelemetry(false);
    return () => unsub();
  }, []);

  async function loadTelemetry(showToast = true) {
    setLoading(true);
    try {
      const [stats, alerts] = await Promise.all([
        fetchDeviceTelemetryStats(),
        fetchNotificationHistory(),
      ]);
      setTelemetry(stats);
      setRecentAlerts(alerts.slice(0, 6));
      if (showToast) {
        if (stats.permissionError) {
          toast.warning("Permission notice: " + stats.permissionError);
        } else if (stats.telemetrySource === "cloudflare-d1") {
          toast.success(`Cloudflare D1 telemetry synced (${stats.d1LatencyMs ?? 0}ms)!`);
        } else {
          toast.success("Live device telemetry synced!");
        }
      }
    } catch (err: any) {
      toast.error("Failed to fetch telemetry: " + (err?.message || "Unknown error"));
    } finally {
      setLoading(false);
    }
  }

  async function handleGoogleAdminSignIn() {
    try {
      const u = await loginWithGoogle();
      toast.success(`Signed in as ${u.email}`);
      void loadTelemetry(false);
    } catch (err: any) {
      toast.error("Google sign-in failed: " + (err?.message || "Cancelled"));
    }
  }

  function copyRuleSnippet(kind: "fs" | "rtdb") {
    const text = kind === "fs" ? FIRESTORE_RULES_TEXT : RTDB_RULES_TEXT;
    navigator.clipboard.writeText(text);
    setCopiedRule(kind);
    toast.success(
      kind === "fs"
        ? "Firestore Rules copied! Paste in Firebase Console -> Firestore -> Rules -> Publish."
        : "RTDB Rules copied! Paste in Firebase Console -> Realtime Database -> Rules -> Publish."
    );
    setTimeout(() => setCopiedRule(null), 2500);
  }

  const totalDevices = telemetry?.totalDevices ?? 0;
  const guestDevices = telemetry?.guestDevices ?? 0;
  const signedInDevices = telemetry?.signedInDevices ?? 0;
  const guestPercentage = telemetry?.guestPercentage ?? 0;
  const activeNow = telemetry?.activeNowCount ?? 0;
  const activeToday = telemetry?.activeTodayCount ?? 0;
  const active7d = telemetry?.active7dCount ?? 0;
  const newToday = telemetry?.newTodayCount ?? 0;
  const registeredAccounts = telemetry?.registeredAccountsCount ?? 0;

  return (
    <>
      <PageHeader
        eyebrow={telemetry?.telemetrySource === "cloudflare-d1" ? "Cloudflare D1" : "Telemetry"}
        title="Analytics"
        action={
          <div className="flex flex-wrap items-center gap-2">
            {telemetry?.telemetrySource === "cloudflare-d1" && (
              <Tag tone="primary">
                D1 · {telemetry.d1LatencyMs ?? 0}ms
              </Tag>
            )}
            <AdminAuthModal
              currentUser={currentUser}
              open={authModalOpen}
              onOpenChange={setAuthModalOpen}
              onSuccess={() => void loadTelemetry(true)}
              trigger={
                <Button size="sm" variant="outline" className="h-8 gap-1.5 text-xs">
                  <LogIn className="h-3.5 w-3.5" />
                  {currentUser ? currentUser.email?.split("@")[0] : "Admin Auth"}
                </Button>
              }
            />
            <Button
              size="sm"
              onClick={() => void loadTelemetry(true)}
              disabled={loading}
              className="h-8 gap-1.5 text-xs bg-red-600 hover:bg-red-700 text-white cursor-pointer"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
              Sync
            </Button>
          </div>
        }
      >
        Devices, DAU/WAU, versions &amp; geo.
      </PageHeader>

      <Ready>
        <div className="space-y-6 pb-20">
          {/* PERMISSION / AUTH ACTION BANNER */}
          {telemetry?.permissionError && (
            <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 p-4 space-y-3">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div className="flex items-start gap-2.5">
                  <ShieldAlert className="h-5 w-5 text-amber-400 shrink-0 mt-0.5" />
                  <div>
                    <p className="text-xs font-bold text-foreground">
                      Firebase Admin Auth or Updated Rules Needed
                    </p>
                    <p className="text-[11px] text-muted-foreground mt-0.5">
                      {telemetry.permissionError} Sign in with your Admin Google account AND make sure both Firestore Rules and RTDB Rules below are published in Firebase Console.
                    </p>
                  </div>
                </div>
                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  {!currentUser && (
                    <Button
                      size="sm"
                      onClick={handleGoogleAdminSignIn}
                      className="h-8 text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold cursor-pointer"
                    >
                      Sign In Google Admin
                    </Button>
                  )}
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => copyRuleSnippet("fs")}
                    className="h-8 text-xs gap-1"
                  >
                    {copiedRule === "fs" ? <Check className="h-3 w-3 text-emerald-400" /> : <Copy className="h-3 w-3" />}
                    Copy Firestore Rules
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => copyRuleSnippet("rtdb")}
                    className="h-8 text-xs gap-1"
                  >
                    {copiedRule === "rtdb" ? <Check className="h-3 w-3 text-emerald-400" /> : <Copy className="h-3 w-3" />}
                    Copy RTDB Rules
                  </Button>
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-4 text-[11px]">
                <a
                  href={`https://console.firebase.google.com/project/${firebaseConfig.projectId}/firestore/rules`}
                  target="_blank"
                  rel="noreferrer"
                  className="text-amber-300 hover:underline inline-flex items-center gap-1"
                >
                  Open Firestore Rules <ExternalLink className="h-3 w-3" />
                </a>
                <a
                  href={`https://console.firebase.google.com/project/${firebaseConfig.projectId}/database/${firebaseConfig.projectId}-default-rtdb/rules`}
                  target="_blank"
                  rel="noreferrer"
                  className="text-amber-300 hover:underline inline-flex items-center gap-1"
                >
                  Open RTDB Rules <ExternalLink className="h-3 w-3" />
                </a>
              </div>
            </div>
          )}

          {/* REAL PRODUCTION STATS ROW */}
          <div className="grid grid-cols-2 gap-3.5 md:grid-cols-4">
            {/* TOTAL DEVICES */}
            <div className="glass rounded-2xl p-4 border border-border/60">
              <div className="flex items-center justify-between">
                <span className="text-xs text-muted-foreground flex items-center gap-1.5">
                  <Smartphone className="h-3.5 w-3.5 text-indigo-400" />
                  Total Devices
                </span>
                <span className="text-[10px] font-mono text-muted-foreground">Unique IDs</span>
              </div>
              <p className="mt-2 font-display text-2xl font-bold md:text-3xl text-foreground">
                {totalDevices.toLocaleString()}
              </p>
              <div className="mt-1 flex items-center gap-1 text-[11px] text-indigo-400 font-mono">
                <Zap className="h-3 w-3" />
                <span>
                  {telemetry?.telemetrySource === "cloudflare-d1"
                    ? `Cloudflare D1 (${telemetry.d1LatencyMs ?? 0}ms)`
                    : `RTDB ${telemetry?.rtdbCount ?? 0} · FS ${telemetry?.firestoreCount ?? 0}${
                        telemetry?.rtdbLatencyMs !== null && telemetry?.rtdbLatencyMs !== undefined
                          ? ` (${telemetry.rtdbLatencyMs}ms)`
                          : ""
                      }`}
                </span>
              </div>
            </div>

            {/* GUEST DEVICES */}
            <div className="glass rounded-2xl p-4 border border-border/60">
              <div className="flex items-center justify-between">
                <span className="text-xs text-muted-foreground flex items-center gap-1.5">
                  <UserX className="h-3.5 w-3.5 text-amber-400" />
                  Guest Users
                </span>
                <span className="text-[10px] font-mono text-amber-400 font-semibold">
                  {guestPercentage}% share
                </span>
              </div>
              <p className="mt-2 font-display text-2xl font-bold md:text-3xl text-amber-400">
                {guestDevices.toLocaleString()}
              </p>
              <div className="mt-1 flex items-center gap-1 text-[11px] text-muted-foreground">
                <ShieldCheck className="h-3 w-3 text-amber-400" />
                <span>{signedInDevices} signed-in devices</span>
              </div>
            </div>

            {/* ACTIVE TODAY (24H DAU) */}
            <div className="glass rounded-2xl p-4 border border-border/60">
              <div className="flex items-center justify-between">
                <span className="text-xs text-muted-foreground flex items-center gap-1.5">
                  <Activity className="h-3.5 w-3.5 text-emerald-400" />
                  Active Today (DAU)
                </span>
                <span className="h-2.5 w-2.5 rounded-full bg-emerald-500 animate-pulse" />
              </div>
              <p className="mt-2 font-display text-2xl font-bold md:text-3xl text-emerald-400">
                {activeToday.toLocaleString()}
              </p>
              <div className="mt-1 flex items-center gap-1 text-[11px] text-emerald-400 font-mono">
                <CheckCircle2 className="h-3 w-3" />
                <span>{activeNow} live (30m) · +{newToday} new</span>
              </div>
            </div>

            {/* 7D WAU & ACCOUNTS */}
            <div className="glass rounded-2xl p-4 border border-border/60">
              <div className="flex items-center justify-between">
                <span className="text-xs text-muted-foreground flex items-center gap-1.5">
                  <UserCheck className="h-3.5 w-3.5 text-blue-400" />
                  7-Day Active (WAU)
                </span>
                <span className="text-[10px] font-mono text-muted-foreground">7d window</span>
              </div>
              <p className="mt-2 font-display text-2xl font-bold md:text-3xl text-foreground">
                {active7d.toLocaleString()}
              </p>
              <div className="mt-1 flex items-center gap-1 text-[11px] text-blue-400">
                <Users className="h-3 w-3" />
                <span>{registeredAccounts.toLocaleString()} Auth accounts</span>
              </div>
            </div>
          </div>

          {/* CHARTS WIDGET */}
          <FirebaseAnalyticsWidget
            totalDevices={totalDevices}
            guestCount={guestDevices}
            registeredCount={signedInDevices}
            activeTodayCount={activeToday}
            active7dCount={active7d}
            activeNowCount={activeNow}
            newTodayCount={newToday}
            guestPercentage={guestPercentage}
            dailyTrend={telemetry?.dailyTrend ?? []}
            versionBreakdown={telemetry?.versionBreakdown ?? []}
            topModels={telemetry?.topModels ?? []}
            telemetrySource={telemetry?.telemetrySource}
          />

          {/* 10K DAU SPARK QUOTA & COST PROTECTION */}
          <FirebaseQuotaCard
            telemetry={telemetry}
            onRefreshTelemetry={() => loadTelemetry(true)}
          />

          {/* APP VERSIONS, MODELS & RECENT DEVICES */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* VERSION ADOPTION + OS BREAKDOWN */}
            <div className="glass rounded-2xl p-5 border border-border/60 space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                    <PackageCheck className="h-4 w-4 text-emerald-400" />
                    App Version &amp; Android OS Breakdown
                  </h3>
                  <p className="text-xs text-muted-foreground">
                    Live distribution across tracked devices
                  </p>
                </div>
                <Tag tone="primary">{telemetry?.versionBreakdown.length ?? 0} Versions</Tag>
              </div>

              {!telemetry || telemetry.versionBreakdown.length === 0 ? (
                <div className="p-6 text-center text-xs text-muted-foreground">
                  {loading ? "Loading Firebase device versions..." : "No device version records found yet."}
                </div>
              ) : (
                <div className="space-y-3">
                  {telemetry.versionBreakdown.map((v) => (
                    <div key={v.version} className="space-y-1">
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-mono font-semibold text-foreground">
                          {v.version}{" "}
                          <span className="text-muted-foreground font-normal">(code {v.code})</span>
                        </span>
                        <span className="font-mono text-emerald-400 font-semibold">
                          {v.count} ({v.pct}%)
                        </span>
                      </div>
                      <div className="h-2 rounded-full bg-secondary overflow-hidden">
                        <div
                          className="h-full rounded-full bg-emerald-500 transition-all"
                          style={{ width: `${Math.max(4, v.pct)}%` }}
                        />
                      </div>
                    </div>
                  ))}

                  {telemetry.osBreakdown.length > 0 && (
                    <div className="pt-3 border-t border-border/40">
                      <p className="text-[11px] font-mono uppercase text-muted-foreground mb-2">
                        Android OS Distribution
                      </p>
                      <div className="flex flex-wrap gap-1.5">
                        {telemetry.osBreakdown.map((o) => (
                          <span
                            key={o.os}
                            className="inline-flex items-center gap-1.5 rounded-lg bg-secondary border border-border/60 px-2.5 py-1 text-[11px] font-mono"
                          >
                            <span className="text-foreground">{o.os}</span>
                            <span className="text-amber-400 font-bold">{o.count}</span>
                          </span>
                        ))}
                      </div>
                    </div>
                  )}

                  {telemetry.countryBreakdown && telemetry.countryBreakdown.some((c) => c.country && c.country !== "XX") && (
                    <div className="pt-3 border-t border-border/40">
                      <p className="text-[11px] font-mono uppercase text-muted-foreground mb-2">
                        Top Countries (Cloudflare Edge Geo)
                      </p>
                      <div className="flex flex-wrap gap-1.5">
                        {telemetry.countryBreakdown
                          .filter((c) => c.country && c.country !== "XX")
                          .map((c) => (
                            <span
                              key={c.country}
                              className="inline-flex items-center gap-1.5 rounded-lg bg-secondary border border-border/60 px-2.5 py-1 text-[11px] font-mono"
                            >
                              <span className="text-foreground">{c.country}</span>
                              <span className="text-emerald-400 font-bold">{c.count}</span>
                            </span>
                          ))}
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>

            {/* TOP MODELS & LIVE RECENT DEVICES */}
            <div className="glass rounded-2xl p-5 border border-border/60 space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                    <Cpu className="h-4 w-4 text-amber-400" />
                    Recent Active Devices (Live Feed)
                  </h3>
                  <p className="text-xs text-muted-foreground">
                    Latest devices opening MaQi (Guest vs Signed-In)
                  </p>
                </div>
                <Tag tone="warning">{telemetry?.recentDevices.length ?? 0} Shown</Tag>
              </div>

              {!telemetry || telemetry.recentDevices.length === 0 ? (
                <div className="p-6 text-center text-xs text-muted-foreground">
                  {loading ? "Loading live D1 device telemetry..." : "No active device heartbeats yet."}
                </div>
              ) : (
                <div className="divide-y divide-border/50 rounded-xl border border-border/60 max-h-[320px] overflow-y-auto">
                  {telemetry.recentDevices.slice(0, 15).map((dev) => (
                    <div
                      key={dev.deviceId}
                      className="p-2.5 flex items-center justify-between gap-2 text-xs hover:bg-white/[0.02]"
                    >
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5">
                          <span
                            className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase ${
                              dev.isGuest
                                ? "bg-amber-500/15 text-amber-400 border border-amber-500/30"
                                : "bg-emerald-500/15 text-emerald-400 border border-emerald-500/30"
                            }`}
                          >
                            {dev.isGuest ? "Guest" : "Signed-In"}
                          </span>
                          <span className="font-semibold text-foreground truncate">
                            {dev.deviceModel}
                          </span>
                        </div>
                        <p className="text-[10px] font-mono text-muted-foreground truncate mt-0.5">
                          v{dev.appVersion} · {dev.androidRelease} · {dev.deviceId.slice(0, 8)}...
                        </p>
                      </div>
                      <span className="text-[10px] font-mono text-muted-foreground shrink-0">
                        {formatRelativeTime(dev.lastActiveTimestamp)}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* RECENT BROADCAST ALERTS */}
          <div className="glass rounded-2xl p-5 border border-border/60 space-y-3">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                <Bell className="h-4 w-4 text-amber-400" />
                Recent Push Alerts
              </h3>
            </div>

            {recentAlerts.length === 0 ? (
              <div className="p-4 text-center text-xs text-muted-foreground">
                No broadcast alerts sent yet. Use the Push Alerts tab to broadcast messages.
              </div>
            ) : (
              <div className="divide-y divide-border/60 rounded-xl border border-border/60 overflow-hidden">
                {recentAlerts.map((alert) => (
                  <div key={alert.id} className="p-3 flex items-center justify-between hover:bg-white/[0.02]">
                    <div className="space-y-0.5 min-w-0 pr-2">
                      <p className="text-xs font-semibold text-foreground truncate">{alert.title}</p>
                      <p className="text-[11px] text-muted-foreground truncate">{alert.body}</p>
                    </div>
                    <span className="text-[10px] font-mono text-muted-foreground shrink-0">
                      {alert.timestamp ? formatRelativeTime(alert.timestamp) : "Recent"}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </Ready>
    </>
  );
}
