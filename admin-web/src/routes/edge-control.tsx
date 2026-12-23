import { useEffect, useState } from "react";
import { createFileRoute } from "@tanstack/react-router";
import {
  Activity,
  CheckCircle2,
  Copy,
  Database,
  KeyRound,
  RefreshCw,
  Server,
  Sparkles,
  Trash2,
  Zap,
} from "lucide-react";
import { toast } from "sonner";
import { Field, PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { pageHead } from "@/lib/head";
import { loadLiveRemoteConfig, publishLiveRemoteConfig } from "@/lib/firebase";
import { REMOTE_CONFIG_DEFAULTS, type RemoteConfig } from "@/services/remote-config";

export const Route = createFileRoute("/edge-control")({
  head: pageHead(
    "Cloudflare Edge Control",
    "Live Worker fleet health, KV cache purge, failover priority, and server secret rotation helper."
  ),
  component: EdgeControlPage,
});

interface WorkerHealthRow {
  id: string;
  label: string;
  role: string;
  host: string;
  kvNamespace?: "ANIME_KV" | "maqi-appdata" | "maqi-v2-state";
  ok: boolean;
  httpStatus: number;
  latencyMs: number;
  colo: string;
  statusText: string;
}

interface EnvStatusRow {
  key: string;
  label: string;
  configured: boolean;
  length: number;
  strength: "missing" | "short" | "good" | "strong";
}

function EdgeControlPage() {
  const [workers, setWorkers] = useState<WorkerHealthRow[]>([]);
  const [fleetLoading, setFleetLoading] = useState(false);

  // KV Cache Purge
  const [kvNamespace, setKvNamespace] = useState<"ANIME_KV" | "maqi-appdata" | "maqi-v2-state">("maqi-appdata");
  const [kvPrefix, setKvPrefix] = useState("");
  const [kvKeys, setKvKeys] = useState<Array<{ name: string; expiration: number | null }>>([]);
  const [kvLoading, setKvLoading] = useState(false);
  const [kvPurging, setKvPurging] = useState(false);

  // Failover config
  const [remoteCfg, setRemoteCfg] = useState<RemoteConfig>(REMOTE_CONFIG_DEFAULTS);
  const [remoteCfgLoaded, setRemoteCfgLoaded] = useState(false);
  const [savingFailover, setSavingFailover] = useState(false);

  // Secret Rotation status
  const [envStatus, setEnvStatus] = useState<EnvStatusRow[]>([]);
  const [generatedSecret, setGeneratedSecret] = useState("");
  const [generating, setGenerating] = useState(false);

  async function refreshFleet() {
    setFleetLoading(true);
    try {
      const res = await fetch("/api/edge/fleet", { credentials: "include" });
      const data = (await res.json().catch(() => null)) as { workers?: WorkerHealthRow[]; error?: string } | null;
      if (!res.ok) {
        toast.error(data?.error || `Fleet check failed (${res.status})`);
        return;
      }
      setWorkers(data?.workers || []);
    } finally {
      setFleetLoading(false);
    }
  }

  async function loadSecurityStatus() {
    const res = await fetch("/api/edge/security-status", { credentials: "include" });
    const data = (await res.json().catch(() => null)) as { envStatus?: EnvStatusRow[] } | null;
    if (res.ok && data?.envStatus) setEnvStatus(data.envStatus);
  }

  async function loadKvKeys(ns = kvNamespace, prefix = kvPrefix) {
    setKvLoading(true);
    try {
      const q = new URLSearchParams({ namespace: ns });
      if (prefix.trim()) q.set("prefix", prefix.trim());
      const res = await fetch(`/api/edge/kv-keys?${q.toString()}`, { credentials: "include" });
      const data = (await res.json().catch(() => null)) as {
        keys?: Array<{ name: string; expiration: number | null }>;
        error?: string;
      } | null;
      if (!res.ok) {
        toast.error(data?.error || "Failed to list KV keys");
        return;
      }
      setKvKeys(data?.keys || []);
    } finally {
      setKvLoading(false);
    }
  }

  async function purgeKv(mode: "single" | "prefix" | "all", key?: string) {
    const label =
      mode === "single"
        ? `key "${key}"`
        : mode === "prefix"
        ? `all keys starting with "${kvPrefix.trim()}"`
        : `ALL cached keys (up to 1000) in ${kvNamespace}`;
    if (!window.confirm(`Purge ${label} from ${kvNamespace}?`)) return;
    setKvPurging(true);
    try {
      const res = await fetch("/api/edge/kv-purge", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          namespace: kvNamespace,
          mode,
          ...(mode === "single" ? { key } : {}),
          ...(mode === "prefix" ? { prefix: kvPrefix.trim() } : {}),
        }),
      });
      const data = (await res.json().catch(() => null)) as { message?: string; error?: string } | null;
      if (!res.ok) {
        toast.error(data?.error || "Purge failed");
        return;
      }
      toast.success(data?.message || "Cache purged!");
      void loadKvKeys();
    } finally {
      setKvPurging(false);
    }
  }

  async function handleSaveFailover() {
    if (
      !remoteCfgLoaded &&
      !window.confirm(
        "Live Remote Config hasn't loaded yet. Saving failover settings could overwrite live config with defaults. Continue?"
      )
    ) {
      return;
    }
    setSavingFailover(true);
    try {
      const res = await publishLiveRemoteConfig(remoteCfg);
      if (res.firestoreUpdated || res.rtdbUpdated || res.remoteConfigApiUpdated) {
        toast.success("Worker failover & priority updated live!");
      } else {
        toast.error("Sign in with Google Admin Auth to publish failover settings.");
      }
    } finally {
      setSavingFailover(false);
    }
  }

  async function handleGenerateSecret() {
    setGenerating(true);
    try {
      const res = await fetch("/api/edge/generate-secret", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ bytes: 32 }),
      });
      const data = (await res.json().catch(() => null)) as { secret?: string; error?: string } | null;
      if (res.ok && data?.secret) {
        setGeneratedSecret(data.secret);
        toast.success("Generated fresh 256-bit rotation key (not saved anywhere).");
      } else {
        toast.error(data?.error || "Failed to generate secret");
      }
    } finally {
      setGenerating(false);
    }
  }

  useEffect(() => {
    void refreshFleet();
    void loadSecurityStatus();
    void loadKvKeys("maqi-appdata", "");
    void loadLiveRemoteConfig().then((cfg) => {
      if (cfg) {
        setRemoteCfg({ ...REMOTE_CONFIG_DEFAULTS, ...cfg });
        setRemoteCfgLoaded(true);
      }
    });
  }, []);

  return (
    <>
      <PageHeader
        title="Edge Control"
        action={
          <Button
            size="sm"
            onClick={() => void refreshFleet()}
            disabled={fleetLoading}
            className="h-8 gap-1.5 text-xs bg-red-600 hover:bg-red-700 text-white cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${fleetLoading ? "animate-spin" : ""}`} />
            Ping All
          </Button>
        }
      >
        Worker health, KV cache, failover &amp; secrets.
      </PageHeader>

      <Ready>
        <div className="space-y-6 pb-20">
          {/* 1. Worker Fleet Monitor */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold flex items-center gap-2">
                  <Server className="h-4 w-4 text-emerald-400" />
                  Worker Fleet
                </h2>
              </div>
              <Tag tone={workers.length > 0 && workers.every((w) => w.ok) ? "ok" : "warning"}>
                {workers.filter((w) => w.ok).length}/{workers.length} Healthy
              </Tag>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              {workers.length === 0 ? (
                <p className="text-xs text-muted-foreground p-4">
                  {fleetLoading ? "Pinging edge fleet from Vercel..." : "No fleet data yet."}
                </p>
              ) : (
                workers.map((w) => (
                  <div
                    key={w.id}
                    className="rounded-xl border border-border/60 bg-secondary/40 p-3.5 space-y-1.5"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="min-w-0">
                        <p className="text-sm font-semibold text-foreground truncate">{w.label}</p>
                        <p className="font-mono text-[10px] text-muted-foreground truncate">{w.host}</p>
                      </div>
                      <Tag tone={w.ok ? "ok" : w.httpStatus === 404 ? "warning" : "danger"}>
                        {w.ok ? `${w.latencyMs}ms` : w.httpStatus || "ERR"}
                      </Tag>
                    </div>
                    <div className="flex items-center justify-between text-[11px] text-muted-foreground">
                      <span>{w.role}</span>
                      <span className="font-mono">{w.colo || w.statusText}</span>
                    </div>
                  </div>
                ))
              )}
            </div>
          </section>

          {/* 2. Cloudflare KV Cache Purge */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div>
                <h2 className="text-sm font-semibold flex items-center gap-2">
                  <Database className="h-4 w-4 text-amber-400" />
                  KV Cache
                </h2>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <select
                  value={kvNamespace}
                  onChange={(e) => {
                    const ns = e.target.value as "ANIME_KV" | "maqi-appdata" | "maqi-v2-state";
                    setKvNamespace(ns);
                    void loadKvKeys(ns, kvPrefix);
                  }}
                  className="h-8 rounded-md border border-input bg-background px-2.5 text-xs font-mono"
                >
                  <option value="ANIME_KV">ANIME_KV</option>
                  <option value="maqi-appdata">maqi-appdata</option>
                  <option value="maqi-v2-state">maqi-v2-state</option>
                </select>
                <Button
                  size="sm"
                  variant="destructive"
                  disabled={kvPurging}
                  onClick={() => void purgeKv("all")}
                  className="h-8 text-xs gap-1 cursor-pointer"
                >
                  <Trash2 className="h-3.5 w-3.5" /> Purge All
                </Button>
              </div>
            </div>

            <div className="flex flex-col sm:flex-row gap-2">
              <Input
                placeholder="Optional key prefix filter (e.g. anime: or home:)"
                value={kvPrefix}
                onChange={(e) => setKvPrefix(e.target.value)}
                className="font-mono text-xs h-9"
              />
              <Button
                size="sm"
                variant="outline"
                disabled={kvLoading}
                onClick={() => void loadKvKeys()}
                className="h-9 text-xs gap-1 shrink-0 cursor-pointer"
              >
                <Activity className="h-3.5 w-3.5" /> List Keys
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={kvPurging || !kvPrefix.trim()}
                onClick={() => void purgeKv("prefix")}
                className="h-9 text-xs gap-1 shrink-0 border-amber-500/40 text-amber-300 cursor-pointer"
              >
                <Zap className="h-3.5 w-3.5" /> Purge Prefix
              </Button>
            </div>

            <div className="rounded-xl border border-border/60 divide-y divide-border/50 max-h-64 overflow-y-auto">
              {kvKeys.length === 0 ? (
                <p className="p-4 text-center text-xs text-muted-foreground">
                  {kvLoading ? "Loading KV keys..." : `No cached keys found in ${kvNamespace}.`}
                </p>
              ) : (
                kvKeys.map((k) => (
                  <div
                    key={k.name}
                    className="px-3 py-2 flex items-center justify-between gap-2 text-xs hover:bg-white/[0.02]"
                  >
                    <span className="font-mono truncate text-foreground">{k.name}</span>
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={kvPurging}
                      onClick={() => void purgeKv("single", k.name)}
                      className="h-7 px-2 text-red-400 hover:bg-red-500/10 cursor-pointer shrink-0"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                ))
              )}
            </div>
          </section>

          {/* 3. Worker Failover / Priority Switch */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <h2 className="text-sm font-semibold flex items-center gap-2">
              <Zap className="h-4 w-4 text-indigo-400" />
              Worker Failover &amp; Priority Switch
            </h2>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <Field label="Primary Active Worker Priority">
                <select
                  value={remoteCfg.active_worker_priority}
                  onChange={(e) =>
                    setRemoteCfg((c) => ({ ...c, active_worker_priority: e.target.value }))
                  }
                  className="w-full h-9 rounded-md border border-input bg-background px-3 text-xs font-mono"
                >
                  <option value="maqi-moviebox">maqi-moviebox (Default Primary)</option>
                  <option value="direct_android">Direct Android (Bypass Workers)</option>
                </select>
              </Field>
              <Field label="Backup Worker URL (HTTPS)" hint="Optional failover relay">
                <Input
                  placeholder="https://..."
                  value={remoteCfg.backup_worker_url}
                  onChange={(e) => setRemoteCfg((c) => ({ ...c, backup_worker_url: e.target.value }))}
                  className="font-mono text-xs"
                />
              </Field>
            </div>
            <div className="flex justify-end">
              <Button
                size="sm"
                disabled={savingFailover}
                onClick={() => void handleSaveFailover()}
                className="bg-indigo-600 hover:bg-indigo-700 text-white text-xs cursor-pointer"
              >
                {savingFailover ? "Publishing..." : "Save Failover Priority Live"}
              </Button>
            </div>
          </section>

          {/* 4. Server Secret Rotation Helper */}
          <section className="glass rounded-2xl p-5 border border-border/60 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <h2 className="text-sm font-semibold flex items-center gap-2">
                  <KeyRound className="h-4 w-4 text-emerald-400" />
                  Secrets
                </h2>
              </div>
              <Button
                size="sm"
                variant="outline"
                disabled={generating}
                onClick={() => void handleGenerateSecret()}
                className="h-8 gap-1.5 text-xs cursor-pointer"
              >
                <Sparkles className="h-3.5 w-3.5" />
                Generate 256-bit Secret
              </Button>
            </div>

            {generatedSecret && (
              <div className="rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-3 flex items-center justify-between gap-2">
                <code className="font-mono text-[11px] text-emerald-300 break-all">
                  {generatedSecret}
                </code>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => {
                    navigator.clipboard.writeText(generatedSecret);
                    toast.success("Copied fresh secret to clipboard");
                  }}
                  className="h-8 px-2 text-emerald-300 cursor-pointer shrink-0"
                >
                  <Copy className="h-4 w-4" />
                </Button>
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
              {envStatus.map((s) => (
                <div
                  key={s.key}
                  className="rounded-xl border border-border/60 bg-secondary/40 p-3 flex items-center justify-between gap-2"
                >
                  <div className="min-w-0">
                    <p className="text-xs font-semibold text-foreground truncate">{s.label}</p>
                    <p className="font-mono text-[10px] text-muted-foreground truncate">{s.key}</p>
                  </div>
                  {s.configured ? (
                    <span className="inline-flex items-center gap-1 text-[10px] font-mono text-emerald-400 shrink-0">
                      <CheckCircle2 className="h-3 w-3" /> {s.length}ch
                    </span>
                  ) : (
                    <Tag tone="danger">Missing</Tag>
                  )}
                </div>
              ))}
            </div>
          </section>
        </div>
      </Ready>
    </>
  );
}
