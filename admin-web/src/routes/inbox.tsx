import { useEffect, useMemo, useState } from "react";
import { createFileRoute, Link } from "@tanstack/react-router";
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  EyeOff,
  Film,
  Inbox,
  RefreshCw,
  ShieldAlert,
  Trash2,
  Wrench,
} from "lucide-react";
import { toast } from "sonner";
import { PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { pageHead } from "@/lib/head";
import {
  deleteUserReport,
  fetchUserReports,
  updateUserReportStatus,
  type ReportKind,
  type ReportStatus,
  type UserReport,
} from "@/lib/firebase-ops";
import { auth, onAuthStateChanged } from "@/lib/firebase";

export const Route = createFileRoute("/inbox")({
  head: pageHead(
    "Reports & Requests",
    "Broken stream reports and user movie/anime requests from MaQi Android."
  ),
  component: InboxPage,
});

function timeAgo(ts: number): string {
  if (!ts) return "—";
  const sec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (sec < 60) return `${sec}s ago`;
  if (sec < 3600) return `${Math.floor(sec / 60)}m ago`;
  if (sec < 86400) return `${Math.floor(sec / 3600)}h ago`;
  return `${Math.floor(sec / 86400)}d ago`;
}

function InboxPage() {
  const [reports, setReports] = useState<UserReport[]>([]);
  const [loading, setLoading] = useState(false);
  const [permError, setPermError] = useState<string | null>(null);
  const [tab, setTab] = useState<"all" | ReportKind>("all");
  const [statusFilter, setStatusFilter] = useState<"all" | ReportStatus>("pending");
  const [search, setSearch] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);

  async function loadReports(showToast = false) {
    setLoading(true);
    try {
      const res = await fetchUserReports();
      setReports(res.reports);
      setPermError(res.permissionError || null);
      if (showToast && !res.permissionError) {
        toast.success(`Loaded ${res.reports.length} report(s)`);
      }
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, () => void loadReports(false));
    void loadReports(false);
    return () => unsub();
  }, []);

  const counts = useMemo(() => {
    return {
      total: reports.length,
      pending: reports.filter((r) => r.status === "pending").length,
      broken: reports.filter((r) => r.kind === "broken_stream" && r.status === "pending").length,
      requests: reports.filter((r) => r.kind === "request" && r.status === "pending").length,
      fixed: reports.filter((r) => r.status === "fixed").length,
    };
  }, [reports]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return reports.filter((r) => {
      if (tab !== "all" && r.kind !== tab) return false;
      if (statusFilter !== "all" && r.status !== statusFilter) return false;
      if (q) {
        const hay = `${r.title} ${r.contentId || ""} ${r.serverName || ""} ${r.note || ""}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [reports, tab, statusFilter, search]);

  async function handleStatus(id: string, next: ReportStatus) {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    setBusyId(id);
    try {
      await updateUserReportStatus(id, next);
      setReports((prev) =>
        prev.map((r) => (r.id === id ? { ...r, status: next, updatedAt: Date.now() } : r))
      );
      toast.success(`Marked as ${next}`);
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Update failed");
    } finally {
      setBusyId(null);
    }
  }

  async function handleDelete(id: string, title: string) {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!window.confirm(`Delete report "${title}" permanently?`)) return;
    setBusyId(id);
    try {
      await deleteUserReport(id);
      setReports((prev) => prev.filter((r) => r.id !== id));
      toast.success("Report deleted");
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Delete failed");
    } finally {
      setBusyId(null);
    }
  }

  return (
    <>
      <PageHeader
        title="Inbox"
        action={
          <Button
            size="sm"
            onClick={() => void loadReports(true)}
            disabled={loading}
            className="h-8 gap-1.5 text-xs bg-red-600 hover:bg-red-700 text-white cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </Button>
        }
      >
        Broken streams and title requests.
      </PageHeader>

      <Ready>
        <div className="space-y-5 pb-20">
          {permError && (
            <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 p-4 flex items-start gap-2.5">
              <ShieldAlert className="h-5 w-5 text-amber-400 shrink-0 mt-0.5" />
              <p className="text-xs text-foreground">{permError}</p>
            </div>
          )}

          {/* KPI Strip */}
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <div className="glass rounded-2xl p-4 border border-border/60">
              <span className="text-[11px] text-muted-foreground flex items-center gap-1.5">
                <Clock className="h-3.5 w-3.5 text-amber-400" /> Pending Queue
              </span>
              <p className="mt-1.5 font-display text-2xl font-bold text-amber-400">{counts.pending}</p>
            </div>
            <div className="glass rounded-2xl p-4 border border-border/60">
              <span className="text-[11px] text-muted-foreground flex items-center gap-1.5">
                <AlertTriangle className="h-3.5 w-3.5 text-red-400" /> Broken Streams
              </span>
              <p className="mt-1.5 font-display text-2xl font-bold text-red-400">{counts.broken}</p>
            </div>
            <div className="glass rounded-2xl p-4 border border-border/60">
              <span className="text-[11px] text-muted-foreground flex items-center gap-1.5">
                <Film className="h-3.5 w-3.5 text-indigo-400" /> Content Requests
              </span>
              <p className="mt-1.5 font-display text-2xl font-bold text-indigo-400">{counts.requests}</p>
            </div>
            <div className="glass rounded-2xl p-4 border border-border/60">
              <span className="text-[11px] text-muted-foreground flex items-center gap-1.5">
                <CheckCircle2 className="h-3.5 w-3.5 text-emerald-400" /> Fixed Total
              </span>
              <p className="mt-1.5 font-display text-2xl font-bold text-emerald-400">{counts.fixed}</p>
            </div>
          </div>

          {/* Filters */}
          <div className="glass rounded-2xl p-3.5 border border-border/60 flex flex-col md:flex-row gap-3 md:items-center justify-between">
            <div className="flex flex-wrap items-center gap-1.5">
              {(["all", "broken_stream", "request"] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setTab(t)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-medium transition cursor-pointer ${
                    tab === t
                      ? "bg-primary text-primary-foreground"
                      : "bg-secondary text-muted-foreground hover:text-foreground"
                  }`}
                >
                  {t === "all" ? "All Types" : t === "broken_stream" ? "Broken Streams" : "Requests"}
                </button>
              ))}
              <span className="mx-1 text-border">|</span>
              {(["pending", "fixed", "ignored", "all"] as const).map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setStatusFilter(st)}
                  className={`px-2.5 py-1 rounded-lg text-[11px] font-mono uppercase transition cursor-pointer ${
                    statusFilter === st
                      ? "bg-white/15 text-foreground border border-white/20"
                      : "text-muted-foreground hover:text-foreground"
                  }`}
                >
                  {st}
                </button>
              ))}
            </div>
            <Input
              placeholder="Filter title, ID, server..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              className="md:w-64 h-9 text-xs"
            />
          </div>

          {/* List */}
          {filtered.length === 0 ? (
            <div className="glass rounded-2xl p-10 text-center space-y-2 border border-border/60">
              <Inbox className="h-8 w-8 text-muted-foreground mx-auto opacity-60" />
              <p className="text-sm font-medium text-foreground">
                {loading ? "Loading user reports..." : "Inbox is clean!"}
              </p>
              <p className="text-xs text-muted-foreground">
                Reports and requests submitted from the Android app appear here in real time.
              </p>
            </div>
          ) : (
            <div className="space-y-2.5">
              {filtered.map((item) => (
                <div
                  key={item.id}
                  className="glass rounded-2xl p-4 border border-border/60 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <Tag tone={item.kind === "broken_stream" ? "danger" : "primary"}>
                        {item.kind === "broken_stream" ? "Broken Stream" : "Request"}
                      </Tag>
                      <Tag
                        tone={
                          item.status === "fixed"
                            ? "ok"
                            : item.status === "ignored"
                            ? "muted"
                            : "warning"
                        }
                      >
                        {item.status}
                      </Tag>
                      <span className="font-semibold text-sm text-foreground truncate">
                        {item.title}
                      </span>
                      {item.season || item.episode ? (
                        <span className="font-mono text-[11px] text-amber-400">
                          S{item.season || 1}E{item.episode || 1}
                        </span>
                      ) : null}
                    </div>
                    {item.note && (
                      <p className="text-xs text-muted-foreground">{item.note}</p>
                    )}
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] font-mono text-muted-foreground">
                      {item.mediaType && <span>{item.mediaType}</span>}
                      {item.contentId && <span>ID: {item.contentId}</span>}
                      {item.serverName && <span>Server: {item.serverName}</span>}
                      {item.appVersion && <span>v{item.appVersion}</span>}
                      <span>{timeAgo(item.createdAt)}</span>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5 shrink-0">
                    <Link
                      to="/overrides"
                      className="inline-flex h-8 items-center gap-1 rounded-lg border border-indigo-500/30 bg-indigo-500/10 px-2.5 text-[11px] font-medium text-indigo-300 hover:bg-indigo-500/20"
                    >
                      <Wrench className="h-3 w-3" /> Override
                    </Link>
                    {item.status !== "fixed" && (
                      <Button
                        size="sm"
                        variant="outline"
                        disabled={busyId === item.id}
                        onClick={() => void handleStatus(item.id, "fixed")}
                        className="h-8 text-[11px] gap-1 border-emerald-500/30 text-emerald-400 hover:bg-emerald-500/10 cursor-pointer"
                      >
                        <CheckCircle2 className="h-3 w-3" /> Fix
                      </Button>
                    )}
                    {item.status !== "ignored" && (
                      <Button
                        size="sm"
                        variant="ghost"
                        disabled={busyId === item.id}
                        onClick={() => void handleStatus(item.id, "ignored")}
                        className="h-8 text-[11px] gap-1 text-muted-foreground cursor-pointer"
                      >
                        <EyeOff className="h-3 w-3" /> Ignore
                      </Button>
                    )}
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busyId === item.id}
                      onClick={() => void handleDelete(item.id, item.title)}
                      className="h-8 px-2 text-red-400 hover:bg-red-500/10 cursor-pointer"
                      aria-label="Delete report"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </Ready>
    </>
  );
}
