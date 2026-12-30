import { useEffect, useMemo, useState } from "react";
import { createFileRoute, Link } from "@tanstack/react-router";
import {
  AlertTriangle,
  Bug,
  RefreshCw,
  Search,
  ShieldAlert,
  Trash2,
  Wrench,
} from "lucide-react";
import { toast } from "sonner";
import { PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { pageHead } from "@/lib/head";
import {
  deletePlaybackError,
  deleteSearchEvent,
  fetchPlaybackErrors,
  fetchSearchEvents,
  type PlaybackErrorEvent,
  type SearchEvent,
} from "@/lib/firebase-ops";
import { auth, onAuthStateChanged } from "@/lib/firebase";

export const Route = createFileRoute("/telemetry")({
  head: pageHead(
    "Errors & Search Analytics",
    "Playback/extractor failures and top/zero-result search queries from MaQi Android."
  ),
  component: TelemetryPage,
});

function ago(ts: number): string {
  if (!ts) return "—";
  const s = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (s < 60) return `${s}s ago`;
  if (s < 3600) return `${Math.floor(s / 60)}m ago`;
  if (s < 86400) return `${Math.floor(s / 3600)}h ago`;
  return `${Math.floor(s / 86400)}d ago`;
}

function TelemetryPage() {
  const [errors, setErrors] = useState<PlaybackErrorEvent[]>([]);
  const [searches, setSearches] = useState<SearchEvent[]>([]);
  const [loading, setLoading] = useState(false);
  const [permError, setPermError] = useState<string | null>(null);

  async function loadAll(showToast = false) {
    setLoading(true);
    try {
      const [errRes, srchRes] = await Promise.all([
        fetchPlaybackErrors(),
        fetchSearchEvents(),
      ]);
      setErrors(errRes.errors);
      setSearches(srchRes.events);
      setPermError(errRes.permissionError || srchRes.permissionError || null);
      if (showToast) toast.success("Telemetry refreshed");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, () => void loadAll(false));
    void loadAll(false);
    return () => unsub();
  }, []);

  const topFailingTitles = useMemo(() => {
    const map = new Map<string, { title: string; count: number; server: string }>();
    for (const e of errors) {
      const key = e.title.toLowerCase();
      const prev = map.get(key);
      map.set(key, {
        title: e.title,
        count: (prev?.count || 0) + 1,
        server: e.serverName || prev?.server || "Unknown",
      });
    }
    return Array.from(map.values()).sort((a, b) => b.count - a.count).slice(0, 10);
  }, [errors]);

  const errorCategories = useMemo(() => {
    const map = new Map<string, number>();
    for (const e of errors) {
      map.set(e.category, (map.get(e.category) || 0) + 1);
    }
    return Array.from(map.entries()).sort((a, b) => b[1] - a[1]);
  }, [errors]);

  const sourceBreakdown = useMemo(() => {
    const counts: Record<string, number> = {
      "Mochi (MovieBox)": 0,
      "Kuro (Castle)": 0,
      Other: 0,
    };
    for (const e of errors) {
      const s = (e.serverName || "").toLowerCase();
      if (s.includes("castle") || s.includes("kuro")) {
        counts["Kuro (Castle)"] += 1;
      } else if (s.includes("moviebox") || s.includes("mochi") || s.includes("aoneroom") || s.includes("mbox")) {
        counts["Mochi (MovieBox)"] += 1;
      } else {
        counts.Other += 1;
      }
    }
    return Object.entries(counts);
  }, [errors]);

  const topQueries = useMemo(() => {
    const map = new Map<string, { query: string; count: number; zeroCount: number; category: string }>();
    for (const s of searches) {
      const key = s.query.toLowerCase();
      const prev = map.get(key);
      map.set(key, {
        query: s.query,
        count: (prev?.count || 0) + 1,
        zeroCount: (prev?.zeroCount || 0) + (s.resultCount === 0 ? 1 : 0),
        category: s.category || prev?.category || "Home",
      });
    }
    return Array.from(map.values()).sort((a, b) => b.count - a.count);
  }, [searches]);

  const zeroResultQueries = useMemo(
    () => topQueries.filter((q) => q.zeroCount > 0).sort((a, b) => b.zeroCount - a.zeroCount),
    [topQueries]
  );

  async function clearAllVisibleErrors() {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth first.");
      return;
    }
    if (!window.confirm(`Delete all ${errors.length} loaded playback error logs?`)) return;
    const results = await Promise.allSettled(errors.map((e) => deletePlaybackError(e.id)));
    const deletedIds = new Set(
      errors.filter((_, i) => results[i]?.status === "fulfilled").map((e) => e.id)
    );
    const failed = errors.length - deletedIds.size;
    setErrors((prev) => prev.filter((e) => !deletedIds.has(e.id)));
    if (failed > 0) {
      toast.error(`Deleted ${deletedIds.size}, failed to delete ${failed} error logs.`);
    } else {
      toast.success("Playback error logs cleared");
    }
  }

  async function clearAllVisibleSearches() {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth first.");
      return;
    }
    if (!window.confirm(`Delete all ${searches.length} loaded search events?`)) return;
    const results = await Promise.allSettled(searches.map((s) => deleteSearchEvent(s.id)));
    const deletedIds = new Set(
      searches.filter((_, i) => results[i]?.status === "fulfilled").map((s) => s.id)
    );
    const failed = searches.length - deletedIds.size;
    setSearches((prev) => prev.filter((s) => !deletedIds.has(s.id)));
    if (failed > 0) {
      toast.error(`Deleted ${deletedIds.size}, failed to delete ${failed} search logs.`);
    } else {
      toast.success("Search logs cleared");
    }
  }

  return (
    <>
      <PageHeader
        title="Errors & Search"
        action={
          <Button
            size="sm"
            onClick={() => void loadAll(true)}
            disabled={loading}
            className="h-8 gap-1.5 text-xs bg-red-600 hover:bg-red-700 text-white cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Sync
          </Button>
        }
      >
        Playback failures and zero-result searches.
      </PageHeader>

      <Ready>
        <div className="space-y-5 pb-20">
          {permError && (
            <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 p-4 flex items-start gap-2.5">
              <ShieldAlert className="h-5 w-5 text-amber-400 shrink-0 mt-0.5" />
              <p className="text-xs text-foreground">{permError}</p>
            </div>
          )}

          <Tabs defaultValue="errors" className="space-y-4">
            <TabsList>
              <TabsTrigger value="errors" className="text-xs gap-1.5">
                <Bug className="h-3.5 w-3.5" /> Playback Errors ({errors.length})
              </TabsTrigger>
              <TabsTrigger value="search" className="text-xs gap-1.5">
                <Search className="h-3.5 w-3.5" /> Search &amp; Zero-Results ({zeroResultQueries.length})
              </TabsTrigger>
            </TabsList>

            <TabsContent value="errors" className="space-y-4">
              {/* SOURCE HEALTH: MOCHI VS KURO */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                {sourceBreakdown.map(([label, count]) => {
                  const pct = errors.length > 0 ? Math.round((count / errors.length) * 100) : 0;
                  const toneColor =
                    label.startsWith("Mochi") ? "bg-indigo-500" : label.startsWith("Kuro") ? "bg-amber-500" : "bg-zinc-500";
                  return (
                    <div key={label} className="glass rounded-2xl p-3.5 border border-border/60 space-y-2">
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-semibold text-foreground">{label}</span>
                        <Tag tone={count === 0 ? "success" : count > 5 ? "danger" : "warning"}>
                          {count} err ({pct}%)
                        </Tag>
                      </div>
                      <div className="h-1.5 w-full rounded-full bg-secondary overflow-hidden">
                        <div className={`h-full rounded-full ${toneColor}`} style={{ width: `${Math.max(count > 0 ? 4 : 0, pct)}%` }} />
                      </div>
                    </div>
                  );
                })}
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="glass rounded-2xl p-4 border border-border/60 space-y-3">
                  <h3 className="text-sm font-semibold flex items-center gap-2">
                    <AlertTriangle className="h-4 w-4 text-red-400" /> Top Failing Titles
                  </h3>
                  {topFailingTitles.length === 0 ? (
                    <p className="text-xs text-muted-foreground py-4 text-center">No playback failures logged yet.</p>
                  ) : (
                    <div className="space-y-2">
                      {topFailingTitles.map((t) => (
                        <div key={t.title} className="flex items-center justify-between text-xs gap-2">
                          <span className="truncate font-medium text-foreground">{t.title}</span>
                          <div className="flex items-center gap-2 shrink-0">
                            <Tag tone="muted">{t.server}</Tag>
                            <Tag tone="danger">{t.count}x</Tag>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div className="glass rounded-2xl p-4 border border-border/60 space-y-3">
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-semibold">Error Categories</h3>
                    {errors.length > 0 && (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() => void clearAllVisibleErrors()}
                        className="h-7 text-[11px] text-red-400 hover:bg-red-500/10 gap-1 cursor-pointer"
                      >
                        <Trash2 className="h-3 w-3" /> Clear Logs
                      </Button>
                    )}
                  </div>
                  {errorCategories.length === 0 ? (
                    <p className="text-xs text-muted-foreground py-4 text-center">Clean slate — zero errors.</p>
                  ) : (
                    <div className="space-y-2">
                      {errorCategories.map(([cat, count]) => (
                        <div key={cat} className="space-y-1">
                          <div className="flex justify-between text-xs">
                            <span className="font-mono uppercase text-foreground">{cat}</span>
                            <span className="font-mono text-amber-400">{count}</span>
                          </div>
                          <div className="h-2 rounded-full bg-secondary overflow-hidden">
                            <div
                              className="h-full bg-red-500 rounded-full"
                              style={{ width: `${Math.max(5, Math.round((count / Math.max(1, errors.length)) * 100))}%` }}
                            />
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>

              <div className="glass rounded-2xl p-4 border border-border/60 space-y-2">
                <h3 className="text-sm font-semibold">Recent Error Feed</h3>
                {errors.length === 0 ? (
                  <p className="text-xs text-muted-foreground py-6 text-center">
                    No playback errors recorded yet.
                  </p>
                ) : (
                  <div className="divide-y divide-border/50 max-h-96 overflow-y-auto">
                    {errors.slice(0, 50).map((e) => (
                      <div key={e.id} className="py-2.5 flex items-start justify-between gap-2 text-xs">
                        <div className="min-w-0 space-y-0.5">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <Tag tone="danger">{e.category}</Tag>
                            <span className="font-semibold text-foreground">{e.title}</span>
                            {e.episodeInfo && (
                              <span className="font-mono text-amber-300 text-[11px]">{e.episodeInfo}</span>
                            )}
                          </div>
                          {e.message && <p className="text-muted-foreground break-words">{e.message}</p>}
                          <p className="font-mono text-[10px] text-muted-foreground">
                            {e.serverName} · {e.deviceModel} · v{e.appVersion}
                          </p>
                        </div>
                        <span className="font-mono text-[10px] text-muted-foreground shrink-0">
                          {ago(e.createdAt)}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </TabsContent>

            <TabsContent value="search" className="space-y-4">
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="glass rounded-2xl p-4 border border-red-500/30 space-y-3">
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-semibold text-red-300">Zero-Result Searches (Add First!)</h3>
                    <Link
                      to="/overrides"
                      className="text-[11px] text-indigo-300 hover:underline inline-flex items-center gap-1"
                    >
                      <Wrench className="h-3 w-3" /> Add Override
                    </Link>
                  </div>
                  {zeroResultQueries.length === 0 ? (
                    <p className="text-xs text-muted-foreground py-4 text-center">No zero-result searches logged yet.</p>
                  ) : (
                    <div className="divide-y divide-border/50 max-h-80 overflow-y-auto">
                      {zeroResultQueries.slice(0, 25).map((q) => (
                        <div key={q.query} className="py-2 flex items-center justify-between text-xs gap-2">
                          <span className="font-medium text-foreground truncate">{q.query}</span>
                          <div className="flex items-center gap-2 shrink-0">
                            <Tag tone="muted">{q.category}</Tag>
                            <Tag tone="danger">{q.zeroCount} misses</Tag>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div className="glass rounded-2xl p-4 border border-border/60 space-y-3">
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-semibold">Top Search Queries</h3>
                    {searches.length > 0 && (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() => void clearAllVisibleSearches()}
                        className="h-7 text-[11px] text-red-400 hover:bg-red-500/10 gap-1 cursor-pointer"
                      >
                        <Trash2 className="h-3 w-3" /> Clear Logs
                      </Button>
                    )}
                  </div>
                  {topQueries.length === 0 ? (
                    <p className="text-xs text-muted-foreground py-4 text-center">No search events logged yet.</p>
                  ) : (
                    <div className="divide-y divide-border/50 max-h-80 overflow-y-auto">
                      {topQueries.slice(0, 25).map((q) => (
                        <div key={q.query} className="py-2 flex items-center justify-between text-xs gap-2">
                          <span className="font-medium text-foreground truncate">{q.query}</span>
                          <div className="flex items-center gap-2 shrink-0">
                            <Tag tone="muted">{q.category}</Tag>
                            <Tag tone="primary">{q.count}x</Tag>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </TabsContent>
          </Tabs>
        </div>
      </Ready>
    </>
  );
}
