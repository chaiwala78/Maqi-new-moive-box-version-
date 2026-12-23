import { useState, useMemo } from "react";
import {
  ResponsiveContainer,
  AreaChart,
  Area,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Cell,
} from "recharts";
import {
  Activity,
  Users,
  Smartphone,
  Sparkles,
  UserCheck,
  UserX,
  PackageCheck,
  Cpu,
} from "lucide-react";
import { cn } from "@/lib/utils";
import type { DailyActivityPoint } from "@/lib/firebase";

interface VersionItem {
  version: string;
  code: number;
  count: number;
  pct: number;
}

interface ModelItem {
  model: string;
  count: number;
}

interface FirebaseAnalyticsWidgetProps {
  totalDevices?: number;
  guestCount?: number;
  registeredCount?: number;
  activeTodayCount?: number;
  active7dCount?: number;
  activeNowCount?: number;
  newTodayCount?: number;
  guestPercentage?: number;
  dailyTrend?: DailyActivityPoint[];
  versionBreakdown?: VersionItem[];
  topModels?: ModelItem[];
  telemetrySource?: string | undefined;
  className?: string;
}

type TabType = "activity" | "versions" | "devices";

const BAR_COLORS = ["#E50914", "#6366F1", "#10B981", "#F59E0B", "#EC4899", "#06B6D4", "#8B5CF6", "#14B8A6"];

export function FirebaseAnalyticsWidget({
  totalDevices = 0,
  guestCount = 0,
  registeredCount = 0,
  activeTodayCount = 0,
  active7dCount = 0,
  activeNowCount = 0,
  newTodayCount = 0,
  guestPercentage = 0,
  dailyTrend = [],
  versionBreakdown = [],
  topModels = [],
  telemetrySource,
  className,
}: FirebaseAnalyticsWidgetProps) {
  const [activeMetric, setActiveMetric] = useState<TabType>("activity");

  const peakDAU = useMemo(() => {
    if (dailyTrend.length === 0) return activeTodayCount;
    return Math.max(activeTodayCount, ...dailyTrend.map((d) => d.total));
  }, [dailyTrend, activeTodayCount]);

  const topVersion = versionBreakdown[0];
  const topModel = topModels[0];

  return (
    <div className={cn("glass rounded-2xl border border-border/60 overflow-hidden", className)}>
      {/* HEADER BAR */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 border-b border-border/40 bg-card/40">
        <div>
          <div className="flex items-center gap-2">
            <span className="flex h-6 w-6 items-center justify-center rounded-lg bg-red-500/10 text-red-500">
              <Activity className="h-3.5 w-3.5" />
            </span>
            <h3 className="text-sm font-semibold text-foreground">
              Real Device &amp; Audience Telemetry
            </h3>
            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/10 px-2 py-0.5 text-[10px] font-medium text-emerald-400">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 animate-pulse" />
              {telemetrySource === "cloudflare-d1" ? "Cloudflare D1 Live" : "Live Telemetry"}
            </span>
          </div>
          <p className="mt-0.5 text-xs text-muted-foreground">
            {telemetrySource === "cloudflare-d1"
              ? "Live device heartbeats from Cloudflare D1 (edge-metrics-v2), emulators excluded."
              : "Device heartbeats from active telemetry source (emulators excluded)."}
          </p>
        </div>

        {/* METRIC TAB SWITCHER */}
        <div className="inline-flex rounded-lg bg-muted/60 p-0.5 border border-border/40 text-xs self-start sm:self-auto">
          <button
            type="button"
            onClick={() => setActiveMetric("activity")}
            className={cn(
              "flex items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-all cursor-pointer",
              activeMetric === "activity"
                ? "bg-background text-foreground shadow-sm font-semibold"
                : "text-muted-foreground hover:text-foreground"
            )}
          >
            <Users className="h-3 w-3 text-indigo-400" />
            <span>7-Day Trend</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveMetric("versions")}
            className={cn(
              "flex items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-all cursor-pointer",
              activeMetric === "versions"
                ? "bg-background text-foreground shadow-sm font-semibold"
                : "text-muted-foreground hover:text-foreground"
            )}
          >
            <PackageCheck className="h-3 w-3 text-emerald-400" />
            <span>App Versions</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveMetric("devices")}
            className={cn(
              "flex items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-all cursor-pointer",
              activeMetric === "devices"
                ? "bg-background text-foreground shadow-sm font-semibold"
                : "text-muted-foreground hover:text-foreground"
            )}
          >
            <Cpu className="h-3 w-3 text-amber-400" />
            <span>Top Models</span>
          </button>
        </div>
      </div>

      {/* QUICK HIGHLIGHT STRIP */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-px bg-border/40 border-b border-border/40 text-xs">
        <div className="bg-background/80 p-3">
          <p className="text-[11px] text-muted-foreground flex items-center gap-1">
            <Activity className="h-3 w-3 text-indigo-400" />
            Active Today (24h DAU)
          </p>
          <div className="mt-1 flex items-baseline gap-1.5">
            <span className="text-lg font-bold font-display text-foreground">
              {activeTodayCount.toLocaleString()}
            </span>
            <span className="text-[10px] text-emerald-400 font-mono">
              {activeNowCount} in 30m
            </span>
          </div>
        </div>

        <div className="bg-background/80 p-3">
          <p className="text-[11px] text-muted-foreground flex items-center gap-1">
            <UserX className="h-3 w-3 text-amber-400" />
            Guest vs Signed-In
          </p>
          <div className="mt-1 flex items-baseline gap-1.5">
            <span className="text-lg font-bold font-display text-amber-400">
              {guestCount.toLocaleString()}
            </span>
            <span className="text-[10px] text-muted-foreground font-mono">
              {guestPercentage}% guest · {registeredCount} auth
            </span>
          </div>
        </div>

        <div className="bg-background/80 p-3">
          <p className="text-[11px] text-muted-foreground flex items-center gap-1">
            <UserCheck className="h-3 w-3 text-emerald-400" />
            7-Day Active (WAU)
          </p>
          <div className="mt-1 flex items-baseline gap-1.5">
            <span className="text-lg font-bold font-display text-foreground">
              {active7dCount.toLocaleString()}
            </span>
            <span className="text-[10px] text-muted-foreground font-mono">
              peak {peakDAU}/day
            </span>
          </div>
        </div>

        <div className="bg-background/80 p-3">
          <p className="text-[11px] text-muted-foreground flex items-center gap-1">
            <Sparkles className="h-3 w-3 text-red-400" />
            New Installs (24h)
          </p>
          <div className="mt-1 flex items-baseline gap-1.5">
            <span className="text-lg font-bold font-display text-foreground">
              +{newTodayCount.toLocaleString()}
            </span>
            <span className="text-[10px] text-muted-foreground font-mono truncate">
              {topVersion ? `top ${topVersion.version}` : "awaiting data"}
            </span>
          </div>
        </div>
      </div>

      {/* CHART CONTAINER */}
      <div className="p-4">
        {totalDevices === 0 ? (
          <div className="h-[220px] flex flex-col items-center justify-center text-center space-y-2 border border-dashed border-border/60 rounded-xl bg-secondary/20 p-6">
            <Smartphone className="h-7 w-7 text-muted-foreground opacity-60" />
            <p className="text-xs font-semibold text-foreground">
              No device telemetry records visible yet
            </p>
            <p className="text-[11px] text-muted-foreground max-w-md">
              Once Firebase Firestore + RTDB rules are published and real Android devices open MaQi, live Guest vs Signed-In counts, DAU/WAU charts, and APK version stats appear here automatically.
            </p>
          </div>
        ) : activeMetric === "activity" ? (
          <div>
            <div className="flex flex-wrap items-center justify-between gap-2 mb-3 text-xs">
              <div className="flex items-center gap-4 flex-wrap">
                <span className="flex items-center gap-1.5 font-medium text-foreground">
                  <span className="h-2.5 w-2.5 rounded-full bg-indigo-500" />
                  Total Active
                </span>
                <span className="flex items-center gap-1.5 font-medium text-amber-400">
                  <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
                  Guest Devices
                </span>
                <span className="flex items-center gap-1.5 font-medium text-emerald-400">
                  <span className="h-2.5 w-2.5 rounded-full bg-emerald-400" />
                  Signed-In Devices
                </span>
              </div>
              <span className="text-[11px] text-muted-foreground font-mono">
                Last 7 UTC Days
              </span>
            </div>

            <div className="h-[240px] w-full">
              <ResponsiveContainer width="100%" height="100%">
                <AreaChart data={dailyTrend} margin={{ top: 10, right: 10, left: -20, bottom: 0 }}>
                  <defs>
                    <linearGradient id="colorTotalReal" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="#6366F1" stopOpacity={0.4} />
                      <stop offset="95%" stopColor="#6366F1" stopOpacity={0.0} />
                    </linearGradient>
                    <linearGradient id="colorGuestsReal" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="#F59E0B" stopOpacity={0.35} />
                      <stop offset="95%" stopColor="#F59E0B" stopOpacity={0.0} />
                    </linearGradient>
                    <linearGradient id="colorRegReal" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="#10B981" stopOpacity={0.35} />
                      <stop offset="95%" stopColor="#10B981" stopOpacity={0.0} />
                    </linearGradient>
                  </defs>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.4)" vertical={false} />
                  <XAxis
                    dataKey="name"
                    stroke="hsl(var(--muted-foreground))"
                    fontSize={11}
                    tickLine={false}
                    axisLine={{ stroke: "hsl(var(--border) / 0.5)" }}
                  />
                  <YAxis
                    stroke="hsl(var(--muted-foreground))"
                    fontSize={11}
                    tickLine={false}
                    axisLine={false}
                    allowDecimals={false}
                  />
                  <Tooltip
                    content={({ active, payload, label }) => {
                      if (!active || !payload?.length) return null;
                      const d = payload[0].payload as DailyActivityPoint;
                      const ratio = d.total > 0 ? Math.round((d.guests / d.total) * 100) : 0;
                      return (
                        <div className="glass rounded-xl p-3 border border-border/80 shadow-2xl text-xs space-y-1.5 min-w-[175px] backdrop-blur-md">
                          <p className="font-semibold text-foreground border-b border-border/50 pb-1 font-mono">
                            {label} ({d.dayKey})
                          </p>
                          <div className="flex items-center justify-between gap-3 text-indigo-400">
                            <span>Total Active:</span>
                            <span className="font-bold font-mono">{d.total}</span>
                          </div>
                          <div className="flex items-center justify-between gap-3 text-amber-400">
                            <span>Guest Devices:</span>
                            <span className="font-bold font-mono">
                              {d.guests} ({ratio}%)
                            </span>
                          </div>
                          <div className="flex items-center justify-between gap-3 text-emerald-400">
                            <span>Signed-In:</span>
                            <span className="font-bold font-mono">{d.registered}</span>
                          </div>
                          <div className="pt-1 border-t border-border/40 text-[10px] text-muted-foreground flex justify-between">
                            <span>New installs:</span>
                            <span className="font-mono">+{d.newInstalls}</span>
                          </div>
                        </div>
                      );
                    }}
                  />
                  <Area type="monotone" dataKey="total" stroke="#6366F1" strokeWidth={2} fillOpacity={1} fill="url(#colorTotalReal)" />
                  <Area type="monotone" dataKey="guests" stroke="#F59E0B" strokeWidth={2} fillOpacity={1} fill="url(#colorGuestsReal)" />
                  <Area type="monotone" dataKey="registered" stroke="#10B981" strokeWidth={1.5} strokeDasharray="4 4" fillOpacity={1} fill="url(#colorRegReal)" />
                </AreaChart>
              </ResponsiveContainer>
            </div>
          </div>
        ) : activeMetric === "versions" ? (
          <div>
            <div className="flex items-center justify-between mb-3 text-xs">
              <span className="flex items-center gap-1.5 font-medium text-foreground">
                <PackageCheck className="h-3.5 w-3.5 text-emerald-400" />
                Installed APK Version Breakdown
              </span>
              <span className="text-[11px] text-muted-foreground font-mono">
                {versionBreakdown.length} release build(s)
              </span>
            </div>

            {versionBreakdown.length === 0 ? (
              <div className="h-[220px] flex items-center justify-center text-xs text-muted-foreground">
                No version telemetry reported yet.
              </div>
            ) : (
              <div className="h-[240px] w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart
                    data={versionBreakdown.slice(0, 8)}
                    layout="vertical"
                    margin={{ top: 5, right: 30, left: 20, bottom: 5 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.4)" horizontal={false} />
                    <XAxis
                      type="number"
                      stroke="hsl(var(--muted-foreground))"
                      fontSize={11}
                      tickLine={false}
                      allowDecimals={false}
                    />
                    <YAxis
                      type="category"
                      dataKey="version"
                      stroke="hsl(var(--foreground))"
                      fontSize={11}
                      tickLine={false}
                      axisLine={false}
                      width={72}
                    />
                    <Tooltip
                      content={({ active, payload }) => {
                        if (!active || !payload?.length) return null;
                        const d = payload[0].payload as VersionItem;
                        return (
                          <div className="glass rounded-xl p-3 border border-border/80 shadow-2xl text-xs space-y-1 min-w-[155px] backdrop-blur-md">
                            <p className="font-semibold text-foreground font-mono">
                              {d.version} (code {d.code})
                            </p>
                            <div className="flex items-center justify-between gap-3 text-emerald-400">
                              <span>Devices:</span>
                              <span className="font-bold font-mono">{d.count} ({d.pct}%)</span>
                            </div>
                          </div>
                        );
                      }}
                    />
                    <Bar dataKey="count" radius={[0, 6, 6, 0]}>
                      {versionBreakdown.slice(0, 8).map((entry, idx) => (
                        <Cell key={entry.version} fill={BAR_COLORS[idx % BAR_COLORS.length]} />
                      ))}
                    </Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>
        ) : (
          <div>
            <div className="flex items-center justify-between mb-3 text-xs">
              <span className="flex items-center gap-1.5 font-medium text-foreground">
                <Cpu className="h-3.5 w-3.5 text-amber-400" />
                Top Android Devices
              </span>
              <span className="text-[11px] text-muted-foreground font-mono">
                {topModel ? `Leader: ${topModel.model}` : "Real hardware only"}
              </span>
            </div>

            {topModels.length === 0 ? (
              <div className="h-[220px] flex items-center justify-center text-xs text-muted-foreground">
                No device models reported yet.
              </div>
            ) : (
              <div className="h-[240px] w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart
                    data={topModels.slice(0, 8)}
                    layout="vertical"
                    margin={{ top: 5, right: 30, left: 45, bottom: 5 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.4)" horizontal={false} />
                    <XAxis
                      type="number"
                      stroke="hsl(var(--muted-foreground))"
                      fontSize={11}
                      tickLine={false}
                      allowDecimals={false}
                    />
                    <YAxis
                      type="category"
                      dataKey="model"
                      stroke="hsl(var(--foreground))"
                      fontSize={10}
                      tickLine={false}
                      axisLine={false}
                      width={110}
                    />
                    <Tooltip
                      content={({ active, payload }) => {
                        if (!active || !payload?.length) return null;
                        const d = payload[0].payload as ModelItem;
                        return (
                          <div className="glass rounded-xl p-3 border border-border/80 shadow-2xl text-xs space-y-1 min-w-[155px] backdrop-blur-md">
                            <p className="font-semibold text-foreground">{d.model}</p>
                            <div className="flex items-center justify-between gap-3 text-amber-400">
                              <span>Devices:</span>
                              <span className="font-bold font-mono">{d.count}</span>
                            </div>
                          </div>
                        );
                      }}
                    />
                    <Bar dataKey="count" radius={[0, 6, 6, 0]}>
                      {topModels.slice(0, 8).map((entry, idx) => (
                        <Cell key={entry.model} fill={BAR_COLORS[idx % BAR_COLORS.length]} />
                      ))}
                    </Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>
        )}
      </div>

      {/* FOOTER FOOTNOTE */}
      <div className="px-4 py-2.5 bg-muted/20 border-t border-border/40 flex flex-wrap items-center justify-between gap-2 text-[11px] text-muted-foreground">
        <span className="flex items-center gap-1.5">
          <Smartphone className="h-3 w-3 text-indigo-400" />
          Live device counter synced with Android DeviceTelemetryManager
        </span>
        <span className="font-mono text-[10px]">
          {totalDevices} unique device(s) · {activeTodayCount} active today
        </span>
      </div>
    </div>
  );
}
