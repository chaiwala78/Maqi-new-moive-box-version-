import { useEffect, useState } from "react";
import {
  Activity,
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
      if (showToast) toast.success("Firebase quota estimate updated from live device telemetry!");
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

  // Transparent deterministic estimate based strictly on real app throttles:
  // - Guest users: Remote Config primary + throttled Firestore broadcast/config reads (~2 reads/day when cache expires)
  // - Signed-in users (~25%): additional ~3 reads + ~2 writes for profile/watchlist/history sync
  // - app_devices write: only new installs + login transitions (7-day heartbeat)
  const signedInActiveToday =
    totalDevices > 0 ? Math.round((signedInDevices / totalDevices) * activeToday) : 0;
  const estimatedDailyReads = activeToday * 2 + signedInActiveToday * 3;
  const estimatedDailyWrites = newToday + signedInActiveToday * 2;
  const estimatedStorageKb = totalAccounts * 2 + totalDevices * 1 + colCount * 6 + secCount * 3 + banCount * 4;

  // Also calculate 10k DAU stress projection (assuming ~25% signed-in ratio, 0 persistent RTDB sockets)
  const projected10kReads = 10000 * 2 + Math.round(10000 * 0.25) * 3; // ~27,500 / 50,000
  const projected10kPct = Math.round((projected10kReads / SPARK_LIMITS.DAILY_READS) * 100);

  const readsPercentage = Math.min(
    100,
    Math.round((estimatedDailyReads / SPARK_LIMITS.DAILY_READS) * 1000) / 10
  );
  const writesPercentage = Math.min(
    100,
    Math.round((estimatedDailyWrites / SPARK_LIMITS.DAILY_WRITES) * 1000) / 10
  );
  const storageMb = Math.round((estimatedStorageKb / 1024) * 10) / 10;
  const storagePercentage = Math.min(
    100,
    Math.round((storageMb / SPARK_LIMITS.STORAGE_MB) * 1000) / 10
  );

  return (
    <div className="glass rounded-2xl p-4 sm:p-5 border border-border/80 space-y-4">
      {/* HEADER */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pb-3 border-b border-border/60">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-amber-500/10 text-amber-500 border border-amber-500/20">
            <Database className="h-5 w-5" />
          </div>
          <div>
            <h3 className="text-sm font-semibold text-foreground">Firebase Spark Usage</h3>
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

      {/* METERS GRID */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        {/* READS METER */}
        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <Activity className="h-3.5 w-3.5 text-blue-400" /> Est. Daily Reads
            </span>
            <span className="text-[11px] font-mono font-bold text-blue-400">
              {readsPercentage}%
            </span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-blue-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(estimatedDailyReads > 0 ? 3 : 0, readsPercentage)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{estimatedDailyReads.toLocaleString()} today</span>
            <span>Cap: 50,000/day</span>
          </div>
        </div>

        {/* WRITES METER */}
        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <FileText className="h-3.5 w-3.5 text-emerald-400" /> Est. Daily Writes
            </span>
            <span className="text-[11px] font-mono font-bold text-emerald-400">
              {writesPercentage}%
            </span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-emerald-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(estimatedDailyWrites > 0 ? 2 : 0, writesPercentage)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{estimatedDailyWrites.toLocaleString()} today</span>
            <span>Cap: 20,000/day</span>
          </div>
        </div>

        {/* 10K DAU PROJECTION METER */}
        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <Gauge className="h-3.5 w-3.5 text-amber-400" /> At 10,000 DAU
            </span>
            <span className="text-[11px] font-mono font-bold text-amber-400">
              ~{projected10kPct}% cap
            </span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-amber-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${projected10kPct}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>~{projected10kReads.toLocaleString()} reads</span>
            <span>RTDB: 0/100 WS</span>
          </div>
        </div>

        {/* STORAGE METER */}
        <div className="rounded-xl border border-border/60 bg-background/50 p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
              <HardDrive className="h-3.5 w-3.5 text-purple-400" /> Stored Data
            </span>
            <span className="text-[11px] font-mono font-bold text-purple-400">
              {storagePercentage}%
            </span>
          </div>
          <div className="w-full bg-secondary h-2 rounded-full overflow-hidden">
            <div
              className="bg-purple-500 h-full rounded-full transition-all duration-500"
              style={{ width: `${Math.max(storageMb > 0 ? 1 : 0, storagePercentage)}%` }}
            />
          </div>
          <div className="flex items-center justify-between text-[10px] text-muted-foreground font-mono">
            <span>{storageMb} MB est.</span>
            <span>Cap: {SPARK_LIMITS.STORAGE_MB} MB</span>
          </div>
        </div>
      </div>
    </div>
  );
}
