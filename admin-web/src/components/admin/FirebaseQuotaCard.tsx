import { useEffect, useState } from "react";
import {
  Activity,
  Cloud,
  Database,
  RefreshCw,
  HardDrive,
  FileText,
  Gauge,
} from "lucide-react";
import { useAdmin } from "@/services/store";
import { fetchDeviceTelemetryStats, type DeviceTelemetryStats } from "@/lib/firebase";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";

const SPARK_LIMITS = {
  DAILY_READS: 50000,
  DAILY_WRITES: 20000,
  RTDB_CONNECTIONS: 100,
  STORAGE_MB: 1024, // 1 GB
};

const CF_FREE_LIMITS = {
  WORKER_REQUESTS_DAY: 100000,
  D1_WRITES_DAY: 100000,
  D1_READS_DAY: 5000000,
};

interface FirebaseQuotaCardProps {
  telemetry?: DeviceTelemetryStats | null;
  onRefreshTelemetry?: () => Promise<void> | void;
}

export function FirebaseQuotaCard({ telemetry: externalTelemetry, onRefreshTelemetry }: FirebaseQuotaCardProps) {
  const adminState = useAdmin();
  const [internalTelemetry, setInternalTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [loading, setLoading] = useState(false);
  const [lastChecked, setLastChecked] = useState("Just now");

  const telemetry = externalTelemetry ?? internalTelemetry;

  useEffect(() => {
    if (!externalTelemetry) {
      void fetchLiveQuota(false);
    } else {
      setLastChecked(new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }));
    }
  }, [externalTelemetry]);

  async function fetchLiveQuota(showToast = true) {
    setLoading(true);
    try {
      if (onRefreshTelemetry) {
        await onRefreshTelemetry();
      } else {
        const res = await fetchDeviceTelemetryStats();
        setInternalTelemetry(res);
      }
      setLastChecked(new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }));
      if (showToast) toast.success("Quota estimates updated from live Cloudflare D1 telemetry!");
    } catch (err) {
      console.warn("Quota fetch notice:", err);
    } finally {
      setLoading(false);
    }
  }

  const totalAccounts = telemetry?.registeredAccountsCount ?? 0;
  const totalDevices = telemetry?.totalDevices ?? 0;
  const activeToday = telemetry?.activeTodayCount ?? 0;
  const signedInDevices = telemetry?.signedInDevices ?? 0;
  const newToday = telemetry?.newTodayCount ?? 0;

  const colCount = adminState.draft?.curated?.length ?? 0;
  const secCount = adminState.draft?.sections?.length ?? 0;
  const banCount = adminState.draft?.banners?.length ?? 0;

  // v2 single-doc sync math (`users/{uid}/sync/state`):
  // - Guests: 0 Firestore reads/writes (public config served by maqi-config CDN!)
  // - Signed-in users (~35% ratio observed): 1 read/24h + 1/7th profile meta read/write + ~1-1.3 coalesced writes/day
  const signedInRatio = totalDevices > 0 ? signedInDevices / totalDevices : 0.35;
  const signedInActiveToday = Math.round(activeToday * signedInRatio);
  const estimatedDailyReads = Math.round(signedInActiveToday * 1.15);
  const estimatedDailyWrites = Math.round(newToday * 0.25 + signedInActiveToday * 1.25);
  const estimatedStorageKb = totalAccounts * 4 + totalDevices * 1 + colCount * 6 + secCount * 3 + banCount * 4;

  // 30k DAU Free Tier projection (at observed signed-in ratio, 0 live snapshot listeners, 0 RTDB sockets)
  const projected30kSignedIn = Math.round(30000 * (signedInRatio > 0 ? signedInRatio : 0.35));
  const projected30kReads = Math.round(projected30kSignedIn * 1.15);
  const projected30kWrites = Math.round(projected30kSignedIn * 1.25);
  const projected30kPct = Math.round((projected30kReads / SPARK_LIMITS.DAILY_READS) * 100);

  // Cloudflare Free Tier estimates (edge-pulse-94m2k with meta_counters + 30m /stats cache + 3 dropped indexes):
  // - ~1 /ping req per DAU + ~48 uncached /stats edge refreshes/day
  // - ~2 D1 row writes per active daily ping (devices + daily_active, 0 secondary index churn)
  // - ~48 * activeToday D1 reads on /stats cache miss + 1 read/ping dedupe check
  const estCfRequests = activeToday + 48;
  const estCfD1Writes = activeToday * 2 + newToday;
  const estCfD1Reads = activeToday + 48 * Math.max(1, activeToday);

  const readsPct = Math.min(100, Math.round((estimatedDailyReads / SPARK_LIMITS.DAILY_READS) * 1000) / 10);
  const writesPct = Math.min(100, Math.round((estimatedDailyWrites / SPARK_LIMITS.DAILY_WRITES) * 1000) / 10);
  const storageMb = Math.round((estimatedStorageKb / 1024) * 10) / 10;
  const storagePct = Math.min(100, Math.round((storageMb / SPARK_LIMITS.STORAGE_MB) * 1000) / 10);

  const cfReqPct = Math.min(100, Math.round((estCfRequests / CF_FREE_LIMITS.WORKER_REQUESTS_DAY) * 1000) / 10);
  const cfWritePct = Math.min(100, Math.round((estCfD1Writes / CF_FREE_LIMITS.D1_WRITES_DAY) * 1000) / 10);
  const cfReadPct = Math.min(100, Math.round((estCfD1Reads / CF_FREE_LIMITS.D1_READS_DAY) * 1000) / 10);

  return (
    <div className="glass rounded-2xl p-4 sm:p-5 border border-border/80 space-y-5">
      {/* HEADER */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pb-3 border-b border-border/60">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-amber-500/10 text-amber-500 border border-amber-500/20">
            <Database className="h-5 w-5" />
          </div>
          <div>
            <h3 className="text-sm font-semibold text-foreground">Free-Tier Capacity (v2 Single-Doc + D1)</h3>
            <p className="text-[11px] text-muted-foreground">
              Firebase Spark &amp; Cloudflare Free meters based on live DAU ({Math.round(signedInRatio * 100)}% signed-in)
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <span className="text-[10px] text-muted-foreground font-mono hidden sm:inline">
            Checked: {lastChecked}
          </span>
          <Button
            size="sm"
            variant="outline"
            onClick={() => void fetchLiveQuota(true)}
            disabled={loading}
            className="h-8 text-xs gap-1.5 border-white/10 hover:bg-secondary cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin text-amber-400" : ""}`} />
            Refresh
          </Button>
        </div>
      </div>

      {/* FIREBASE SPARK METERS */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <Activity className="h-3.5 w-3.5 text-blue-400" /> Firestore Reads
            </span>
            <span className="text-[11px] font-mono font-bold text-blue-400">{readsPct}%</span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-blue-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(estimatedDailyReads > 0 ? 3 : 0, readsPct)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{estimatedDailyReads.toLocaleString()} today</span>
            <span>Cap: 50,000/day</span>
          </div>
        </div>

        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <FileText className="h-3.5 w-3.5 text-emerald-400" /> Firestore Writes
            </span>
            <span className="text-[11px] font-mono font-bold text-emerald-400">{writesPct}%</span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-emerald-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(estimatedDailyWrites > 0 ? 2 : 0, writesPct)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{estimatedDailyWrites.toLocaleString()} today</span>
            <span>Cap: 20,000/day</span>
          </div>
        </div>

        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <Gauge className="h-3.5 w-3.5 text-amber-400" /> At 30,000 DAU
            </span>
            <span className="text-[11px] font-mono font-bold text-amber-400">~{projected30kPct}% R</span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-amber-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.min(100, projected30kPct)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>~{projected30kReads.toLocaleString()} R / ~{projected30kWrites.toLocaleString()} W</span>
            <span>RTDB: 0/100 WS</span>
          </div>
        </div>

        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <HardDrive className="h-3.5 w-3.5 text-purple-400" /> Stored Data
            </span>
            <span className="text-[11px] font-mono font-bold text-purple-400">{storagePct}%</span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-purple-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(storageMb > 0 ? 1 : 0, storagePct)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{storageMb} MB est.</span>
            <span>Cap: {SPARK_LIMITS.STORAGE_MB} MB</span>
          </div>
        </div>
      </div>

      {/* CLOUDFLARE FREE TIER METERS */}
      <div className="pt-3 border-t border-border/50 space-y-2.5">
        <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
          <Cloud className="h-3.5 w-3.5 text-orange-400" /> Cloudflare Workers &amp; D1 Free Tier
        </p>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-1.5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-medium text-foreground">Worker Requests</span>
              <span className="font-mono font-bold text-orange-400">{cfReqPct}%</span>
            </div>
            <div className="w-full bg-secondary h-1.5 rounded-full overflow-hidden">
              <div
                className="bg-orange-400 h-full rounded-full transition-all duration-500"
                style={{ width: `${Math.max(estCfRequests > 0 ? 2 : 0, cfReqPct)}%` }}
              />
            </div>
            <div className="flex justify-between text-[10px] text-muted-foreground font-mono">
              <span>~{estCfRequests.toLocaleString()} / day</span>
              <span>Cap: 100k</span>
            </div>
          </div>

          <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-1.5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-medium text-foreground">D1 Row Writes</span>
              <span className="font-mono font-bold text-emerald-400">{cfWritePct}%</span>
            </div>
            <div className="w-full bg-secondary h-1.5 rounded-full overflow-hidden">
              <div
                className="bg-emerald-400 h-full rounded-full transition-all duration-500"
                style={{ width: `${Math.max(estCfD1Writes > 0 ? 2 : 0, cfWritePct)}%` }}
              />
            </div>
            <div className="flex justify-between text-[10px] text-muted-foreground font-mono">
              <span>~{estCfD1Writes.toLocaleString()} / day</span>
              <span>Cap: 100k</span>
            </div>
          </div>

          <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-1.5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-medium text-foreground">D1 Row Reads</span>
              <span className="font-mono font-bold text-sky-400">{cfReadPct}%</span>
            </div>
            <div className="w-full bg-secondary h-1.5 rounded-full overflow-hidden">
              <div
                className="bg-sky-400 h-full rounded-full transition-all duration-500"
                style={{ width: `${Math.max(estCfD1Reads > 0 ? 2 : 0, cfReadPct)}%` }}
              />
            </div>
            <div className="flex justify-between text-[10px] text-muted-foreground font-mono">
              <span>~{estCfD1Reads.toLocaleString()} / day</span>
              <span>Cap: 5M</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
