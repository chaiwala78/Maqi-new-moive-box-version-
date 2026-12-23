import { useEffect, useState } from "react";
import { createFileRoute } from "@tanstack/react-router";
import {
  Ban,
  PackageCheck,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Trash2,
  UserX,
} from "lucide-react";
import { toast } from "sonner";
import { Field, PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { pageHead } from "@/lib/head";
import {
  banDeviceOrUser,
  fetchBannedDevices,
  unbanDeviceOrUser,
  type BannedDevice,
} from "@/lib/firebase-ops";
import {
  auth,
  fetchDeviceTelemetryStats,
  loadAppUpdateConfig,
  onAuthStateChanged,
  publishAppUpdateConfig,
  type DeviceTelemetryStats,
} from "@/lib/firebase";
import { APP_UPDATE_DEFAULTS, type AppUpdateConfig } from "@/services/remote-config";

export const Route = createFileRoute("/security")({
  head: pageHead(
    "Security & Bans",
    "Device/UID blocklist enforcement and app version forced-update cutoff."
  ),
  component: SecurityPage,
});

function formatExpiry(expiresAt: number | null): string {
  if (!expiresAt) return "Permanent";
  if (expiresAt <= Date.now()) return "Expired";
  return new Date(expiresAt).toLocaleString();
}

function SecurityPage() {
  const [bans, setBans] = useState<BannedDevice[]>([]);
  const [telemetry, setTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [ota, setOta] = useState<AppUpdateConfig>(APP_UPDATE_DEFAULTS);
  const [loading, setLoading] = useState(false);
  const [permError, setPermError] = useState<string | null>(null);

  // Ban Form
  const [targetId, setTargetId] = useState("");
  const [targetType, setTargetType] = useState<"device" | "uid">("device");
  const [reason, setReason] = useState("");
  const [duration, setDuration] = useState<"24h" | "7d" | "30d" | "perm">("perm");
  const [submitting, setSubmitting] = useState(false);
  const [cutoffBusy, setCutoffBusy] = useState(false);

  async function loadAll() {
    setLoading(true);
    try {
      const [banRes, tel, otaCfg] = await Promise.all([
        fetchBannedDevices(),
        fetchDeviceTelemetryStats(),
        loadAppUpdateConfig(),
      ]);
      setBans(banRes.bans);
      setPermError(banRes.permissionError || null);
      setTelemetry(tel);
      setOta(otaCfg);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, () => void loadAll());
    void loadAll();
    return () => unsub();
  }, []);

  async function handleBan(e: React.FormEvent) {
    e.preventDefault();
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!targetId.trim()) {
      toast.error("Enter a Device ID or Firebase UID.");
      return;
    }
    const now = Date.now();
    const expiresAt =
      duration === "24h"
        ? now + 24 * 3600_000
        : duration === "7d"
        ? now + 7 * 86400_000
        : duration === "30d"
        ? now + 30 * 86400_000
        : null;
    setSubmitting(true);
    try {
      await banDeviceOrUser(targetId, targetType, reason, expiresAt);
      toast.success(`Blocked ${targetType.toUpperCase()} "${targetId.trim()}"`);
      setTargetId("");
      setReason("");
      void loadAll();
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Failed to ban");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleUnban(id: string) {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!window.confirm(`Unban "${id}"?`)) return;
    try {
      await unbanDeviceOrUser(id);
      setBans((prev) => prev.filter((b) => b.id !== id));
      toast.success(`Unbanned "${id}"`);
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Failed to unban");
    }
  }

  async function applyVersionCutoff(minCode: number) {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!window.confirm(`Force-update ALL devices below version code ${minCode}?`)) return;
    setCutoffBusy(true);
    try {
      const next: AppUpdateConfig = {
        ...ota,
        min_supported_version: minCode,
        force_update: true,
      };
      const res = await publishAppUpdateConfig(next);
      if (res.ok) {
        setOta(next);
        toast.success(`Minimum supported build set to code ${minCode}`);
      } else {
        toast.error(res.error || "Failed to update cutoff");
      }
    } finally {
      setCutoffBusy(false);
    }
  }

  return (
    <>
      <PageHeader
        title="Security"
        action={
          <Button
            size="sm"
            variant="outline"
            onClick={() => void loadAll()}
            disabled={loading}
            className="h-8 gap-1.5 text-xs cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </Button>
        }
      >
        Device bans and minimum version cutoff.
      </PageHeader>

      <Ready>
        <div className="space-y-6 pb-20">
          {permError && (
            <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 p-4 flex items-start gap-2.5">
              <ShieldAlert className="h-5 w-5 text-amber-400 shrink-0 mt-0.5" />
              <p className="text-xs text-foreground">{permError}</p>
            </div>
          )}

          {/* 1. Ban Form */}
          <form onSubmit={handleBan} className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <h2 className="text-sm font-semibold flex items-center gap-2">
              <Ban className="h-4 w-4 text-red-400" />
              Block Device ID or User UID
            </h2>
            <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
              <Field label="Target Type">
                <select
                  value={targetType}
                  onChange={(e) => setTargetType(e.target.value as "device" | "uid")}
                  className="w-full h-9 rounded-md border border-input bg-background px-3 text-xs font-mono"
                >
                  <option value="device">Device ID</option>
                  <option value="uid">Firebase UID</option>
                </select>
              </Field>
              <Field label="Device ID / UID">
                <Input
                  placeholder="Paste device UUID or UID..."
                  value={targetId}
                  onChange={(e) => setTargetId(e.target.value)}
                  className="font-mono text-xs"
                  required
                />
              </Field>
              <Field label="Duration">
                <select
                  value={duration}
                  onChange={(e) => setDuration(e.target.value as "24h" | "7d" | "30d" | "perm")}
                  className="w-full h-9 rounded-md border border-input bg-background px-3 text-xs font-mono"
                >
                  <option value="24h">24 Hours</option>
                  <option value="7d">7 Days</option>
                  <option value="30d">30 Days</option>
                  <option value="perm">Permanent</option>
                </select>
              </Field>
              <Field label="Reason">
                <Input
                  placeholder="e.g. Scraper / Abuse"
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                />
              </Field>
            </div>
            <div className="flex justify-end">
              <Button
                type="submit"
                disabled={submitting}
                className="gap-1.5 bg-red-600 hover:bg-red-700 text-white text-xs cursor-pointer"
              >
                <UserX className="h-3.5 w-3.5" />
                {submitting ? "Blocking..." : "Apply Block"}
              </Button>
            </div>
          </form>

          {/* 2. Active Blocklist */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-3">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold flex items-center gap-2">
                <ShieldCheck className="h-4 w-4 text-emerald-400" />
                Active Blocklist ({bans.length})
              </h2>
            </div>
            {bans.length === 0 ? (
              <p className="text-xs text-muted-foreground py-6 text-center">
                No blocked devices or users right now.
              </p>
            ) : (
              <div className="divide-y divide-border/50 rounded-xl border border-border/60">
                {bans.map((b) => (
                  <div
                    key={b.id}
                    className="p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs"
                  >
                    <div className="min-w-0 space-y-0.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <Tag tone="danger">{b.targetType.toUpperCase()}</Tag>
                        <code className="font-mono text-foreground truncate">{b.id}</code>
                        <Tag tone={b.expiresAt ? "warning" : "muted"}>
                          {formatExpiry(b.expiresAt)}
                        </Tag>
                      </div>
                      <p className="text-muted-foreground">
                        {b.reason} · by {b.bannedBy}
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => void handleUnban(b.id)}
                      className="h-7 text-xs gap-1 text-emerald-400 border-emerald-500/30 hover:bg-emerald-500/10 shrink-0 cursor-pointer"
                    >
                      <Trash2 className="h-3 w-3" /> Unban
                    </Button>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* 3. Quick-Pick from Recent Active Devices */}
          {telemetry && telemetry.recentDevices.length > 0 && (
            <section className="glass rounded-2xl p-5 border border-border/60 space-y-3">
              <h3 className="text-sm font-semibold">Recent Devices (Quick-Select to Ban)</h3>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-2 max-h-60 overflow-y-auto">
                {telemetry.recentDevices.slice(0, 12).map((d) => (
                  <div
                    key={d.deviceId}
                    className="rounded-xl border border-border/50 bg-secondary/30 p-2.5 flex items-center justify-between gap-2 text-xs"
                  >
                    <div className="min-w-0">
                      <p className="font-medium text-foreground truncate">{d.deviceModel}</p>
                      <p className="font-mono text-[10px] text-muted-foreground truncate">
                        v{d.appVersion} · {d.deviceId}
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() => {
                        setTargetType("device");
                        setTargetId(d.deviceId);
                        window.scrollTo({ top: 0, behavior: "smooth" });
                      }}
                      className="h-7 text-[11px] text-red-400 hover:bg-red-500/10 shrink-0 cursor-pointer"
                    >
                      Select
                    </Button>
                  </div>
                ))}
              </div>
            </section>
          )}

          {/* 4. App Version Distribution & Forced Cutoff */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <h2 className="text-sm font-semibold flex items-center gap-2">
                  <PackageCheck className="h-4 w-4 text-indigo-400" />
                  App Version Distribution &amp; Forced Cutoff
                </h2>
                <p className="text-xs text-muted-foreground">
                  Current min supported build code:{" "}
                  <code className="text-amber-300 font-bold">{ota.min_supported_version}</code>{" "}
                  ({ota.force_update ? "Force Update ON" : "Soft Update"})
                </p>
              </div>
            </div>

            {!telemetry || telemetry.versionBreakdown.length === 0 ? (
              <p className="text-xs text-muted-foreground py-4 text-center">
                No version telemetry available yet.
              </p>
            ) : (
              <div className="space-y-3">
                {telemetry.versionBreakdown.map((v) => (
                  <div key={v.version} className="space-y-1.5">
                    <div className="flex items-center justify-between text-xs gap-2">
                      <span className="font-mono text-foreground font-semibold">
                        {v.version} (code {v.code}) — {v.count} devices ({v.pct}%)
                      </span>
                      {v.code > 0 && (
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={cutoffBusy || ota.min_supported_version === v.code}
                          onClick={() => void applyVersionCutoff(v.code)}
                          className="h-7 text-[11px] cursor-pointer"
                        >
                          {ota.min_supported_version === v.code
                            ? "Current Cutoff"
                            : `Set Min >= ${v.code}`}
                        </Button>
                      )}
                    </div>
                    <div className="h-2 rounded-full bg-secondary overflow-hidden">
                      <div
                        className="h-full rounded-full bg-indigo-500 transition-all"
                        style={{ width: `${Math.max(4, v.pct)}%` }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      </Ready>
    </>
  );
}
