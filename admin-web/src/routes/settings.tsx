import { useState, useEffect } from "react";
import { createFileRoute, Link } from "@tanstack/react-router";
import { PageHeader, Tag, Empty } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "@/components/ui/tabs";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogFooter,
} from "@/components/ui/dialog";
import { resetDemo, useAdmin } from "@/services/store";
import { pageHead } from "@/lib/head";
import {
  Activity,
  Check,
  CheckCircle2,
  Clock,
  Copy,
  Database,
  Download,
  ExternalLink,
  Eye,
  Globe2,
  Layers,
  Plus,
  RefreshCw,
  ShieldCheck,
  SlidersHorizontal,
  Smartphone,
  Trash2,
  Zap,
} from "lucide-react";
import { toast } from "sonner";
import {
  db,
  rtdb,
  firebaseConfig,
  fetchDeviceTelemetryStats,
  loadLiveRemoteConfig,
  type DeviceTelemetryStats,
} from "@/lib/firebase";
import { FIRESTORE_RULES_TEXT, RTDB_RULES_TEXT } from "@/lib/firebase-rules";
import type { RemoteConfig } from "@/services/remote-config";
import {
  collection,
  getDocs,
  doc,
  setDoc,
  deleteDoc,
  limit,
  query,
} from "firebase/firestore";
import { ref, get } from "firebase/database";

export const Route = createFileRoute("/settings")({
  head: pageHead(
    "Cloud Hub & Systems",
    "Firebase health telemetry, MovieBox remote overrides, Security Rules deployment, and Firestore DB explorer."
  ),
  component: CloudSettingsPage,
});

interface FirestoreDoc {
  id: string;
  data: Record<string, any>;
}

function CloudSettingsPage() {
  const adminState = useAdmin();

  const [activeTab, setActiveTab] = useState<"health" | "firebase" | "audit">("health");
  const [healthLoading, setHealthLoading] = useState(false);
  const [firebaseStatus, setFirebaseStatus] = useState<"online" | "offline" | "checking">("checking");
  const [rtdbStatus, setRtdbStatus] = useState<"online" | "offline" | "checking">("checking");
  const [telemetry, setTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [remoteCfg, setRemoteCfg] = useState<Partial<RemoteConfig> | null>(null);
  const [copiedRule, setCopiedRule] = useState<"fs" | "rtdb" | null>(null);

  // Firestore DB Explorer
  const [selectedCollection, setSelectedCollection] = useState<string>("app_config");
  const [customCollectionName, setCustomCollectionName] = useState<string>("");
  const [docsList, setDocsList] = useState<FirestoreDoc[]>([]);
  const [docsLoading, setDocsLoading] = useState<boolean>(false);

  // Document View / Edit Modal
  const [inspectDoc, setInspectDoc] = useState<FirestoreDoc | null>(null);
  const [isEditingDoc, setIsEditingDoc] = useState(false);
  const [docJsonText, setDocJsonText] = useState("");
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [newDocId, setNewDocId] = useState("");
  const [newDocContent, setNewDocContent] = useState('{\n  "title": "Example",\n  "active": true\n}');

  // Realtime Database (RTDB) Node Inspector
  const [rtdbNodeName, setRtdbNodeName] = useState<string | null>(null);
  const [rtdbNodeJson, setRtdbNodeJson] = useState<string>("");
  const [rtdbNodeLoading, setRtdbNodeLoading] = useState(false);

  useEffect(() => {
    void refreshSystems();
    void loadCollectionDocs("app_config");
  }, []);

  async function handleInspectRtdbNode(node: string) {
    setRtdbNodeName(node);
    setRtdbNodeLoading(true);
    try {
      const snap = await get(ref(rtdb, node));
      setRtdbNodeJson(
        snap.exists()
          ? JSON.stringify(snap.val(), null, 2)
          : `// Node "/${node}" is empty or doesn't exist yet`
      );
    } catch (err: any) {
      setRtdbNodeJson(`// Error reading /${node}: ${err?.message || "Permission denied"}`);
    } finally {
      setRtdbNodeLoading(false);
    }
  }

  function handleDownloadBackupJson() {
    const payload = {
      exportedAt: new Date().toISOString(),
      projectId: firebaseConfig.projectId,
      remoteConfig: remoteCfg || {},
      storeDraft: adminState.draft || {},
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `maqi-backup-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    toast.success("Downloaded full MaQi configuration JSON backup");
  }

  async function refreshSystems() {
    setHealthLoading(true);
    try {
      await Promise.all([checkFirebaseHealth(), loadLiveOverview()]);
    } finally {
      setHealthLoading(false);
    }
  }

  async function loadLiveOverview() {
    const [telem, cfg] = await Promise.all([fetchDeviceTelemetryStats(), loadLiveRemoteConfig()]);
    setTelemetry(telem);
    setRemoteCfg(cfg);
  }

  async function checkFirebaseHealth() {
    try {
      await getDocs(query(collection(db, "app_config"), limit(1)));
      setFirebaseStatus("online");
    } catch {
      setFirebaseStatus("offline");
    }

    try {
      await get(ref(rtdb, "app_config"));
      setRtdbStatus("online");
    } catch {
      setRtdbStatus("offline");
    }
  }

  async function loadCollectionDocs(colName: string) {
    if (!colName.trim()) return;
    setDocsLoading(true);
    try {
      const colRef = collection(db, colName.trim());
      const q = query(colRef, limit(40));
      const snap = await getDocs(q);
      const items: FirestoreDoc[] = [];
      snap.forEach((d) => {
        items.push({ id: d.id, data: d.data() });
      });
      setDocsList(items);
      setSelectedCollection(colName);
    } catch (err: any) {
      toast.error(`Failed to load ${colName}: ${err.message}`);
    } finally {
      setDocsLoading(false);
    }
  }

  async function handleSaveEditedDoc() {
    if (!inspectDoc) return;
    try {
      const parsed: unknown = JSON.parse(docJsonText);
      if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
        toast.error("Document JSON must be an object (not an array or primitive).");
        return;
      }
      const docRef = doc(db, selectedCollection, inspectDoc.id);
      await setDoc(docRef, parsed as Record<string, unknown>);
      toast.success(`Document '${inspectDoc.id}' updated in Firestore!`);
      setInspectDoc(null);
      setIsEditingDoc(false);
      void loadCollectionDocs(selectedCollection);
    } catch (err: any) {
      toast.error(`JSON Parse Error or Save Failed: ${err.message}`);
    }
  }

  async function handleDeleteDoc(docId: string) {
    if (
      !window.confirm(
        `Are you sure you want to delete document '${docId}' from collection '${selectedCollection}'?`
      )
    ) {
      return;
    }
    try {
      await deleteDoc(doc(db, selectedCollection, docId));
      toast.success(`Document '${docId}' deleted successfully!`);
      if (inspectDoc?.id === docId) {
        setInspectDoc(null);
      }
      void loadCollectionDocs(selectedCollection);
    } catch (err: any) {
      toast.error(`Failed to delete document: ${err.message}`);
    }
  }

  async function handleCreateDoc() {
    if (!newDocId.trim()) {
      toast.error("Please provide a Document ID.");
      return;
    }
    try {
      const parsed: unknown = JSON.parse(newDocContent);
      if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
        toast.error("Document JSON must be an object (not an array or primitive).");
        return;
      }
      const docRef = doc(db, selectedCollection, newDocId.trim());
      await setDoc(docRef, parsed as Record<string, unknown>);
      toast.success(`Document '${newDocId}' created in '${selectedCollection}'!`);
      setIsCreateModalOpen(false);
      setNewDocId("");
      void loadCollectionDocs(selectedCollection);
    } catch (err: any) {
      toast.error(`Invalid JSON or Create Failed: ${err.message}`);
    }
  }

  function handleCopyJson(jsonString: string) {
    navigator.clipboard.writeText(jsonString);
    toast.success("JSON copied to clipboard!");
  }

  function copyRules(kind: "fs" | "rtdb") {
    navigator.clipboard.writeText(kind === "fs" ? FIRESTORE_RULES_TEXT : RTDB_RULES_TEXT);
    setCopiedRule(kind);
    toast.success(
      kind === "fs"
        ? "Firestore Rules copied! Paste into Firebase Console -> Firestore -> Rules."
        : "RTDB Rules copied! Paste into Firebase Console -> Realtime Database -> Rules."
    );
    setTimeout(() => setCopiedRule(null), 2500);
  }

  return (
    <>
      <PageHeader
        title="Systems"
        action={
          <Button
            size="sm"
            variant="outline"
            onClick={() => void refreshSystems()}
            disabled={healthLoading}
            className="h-8 gap-1.5 text-xs cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${healthLoading ? "animate-spin" : ""}`} />
            Refresh
          </Button>
        }
      />

      {/* TOP STATUS CARDS */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5 mb-6">
        {/* FIRESTORE STATUS */}
        <div className="glass rounded-2xl p-4 border border-border/60 flex items-start justify-between">
          <div className="space-y-1">
            <span className="text-[11px] font-mono uppercase text-muted-foreground flex items-center gap-1.5">
              <Database className="h-3.5 w-3.5 text-amber-500" />
              Firestore DB
            </span>
            <div className="flex items-center gap-2 pt-0.5">
              <span
                className={`h-2.5 w-2.5 rounded-full ${
                  firebaseStatus === "online"
                    ? "bg-emerald-500"
                    : firebaseStatus === "offline"
                    ? "bg-red-500"
                    : "bg-amber-500"
                }`}
              />
              <span className="font-semibold text-sm">
                {firebaseStatus === "online"
                  ? "Connected"
                  : firebaseStatus === "offline"
                  ? "Offline"
                  : "Checking"}
              </span>
            </div>
            <p className="text-[11px] font-mono text-muted-foreground truncate max-w-[150px]">
              {firebaseConfig.projectId}
            </p>
          </div>
          <div className="h-8 w-8 rounded-lg bg-emerald-500/10 text-emerald-400 flex items-center justify-center">
            <CheckCircle2 className="h-4 w-4" />
          </div>
        </div>

        {/* REALTIME DB */}
        <div className="glass rounded-2xl p-4 border border-border/60 flex items-start justify-between">
          <div className="space-y-1">
            <span className="text-[11px] font-mono uppercase text-muted-foreground flex items-center gap-1.5">
              <Zap className="h-3.5 w-3.5 text-blue-400" />
              Realtime Database
            </span>
            <div className="flex items-center gap-2 pt-0.5">
              <span
                className={`h-2.5 w-2.5 rounded-full ${
                  rtdbStatus === "online"
                    ? "bg-emerald-500"
                    : rtdbStatus === "offline"
                    ? "bg-red-500"
                    : "bg-amber-500"
                }`}
              />
              <span className="font-semibold text-sm">
                {rtdbStatus === "online"
                  ? "Connected"
                  : rtdbStatus === "offline"
                  ? "Offline"
                  : "Checking"}
              </span>
            </div>
            <p className="text-[11px] font-mono text-muted-foreground">
              {telemetry?.rtdbLatencyMs !== null && telemetry?.rtdbLatencyMs !== undefined
                ? `${telemetry.rtdbLatencyMs}ms · 0 persistent WS`
                : "asia-southeast1"}
            </p>
          </div>
          <div className="h-8 w-8 rounded-lg bg-blue-500/10 text-blue-400 flex items-center justify-center">
            <Activity className="h-4 w-4" />
          </div>
        </div>

        {/* TRACKED DEVICES */}
        <div className="glass rounded-2xl p-4 border border-border/60 flex items-start justify-between">
          <div className="space-y-1">
            <span className="text-[11px] font-mono uppercase text-muted-foreground flex items-center gap-1.5">
              <Smartphone className="h-3.5 w-3.5 text-emerald-400" />
              Telemetry Edge
            </span>
            <div className="flex items-center gap-2 pt-0.5">
              <span className="font-semibold text-sm text-foreground">
                {telemetry ? `${telemetry.totalDevices} Devices` : "Loading..."}
              </span>
            </div>
            <p className="text-[11px] font-mono text-muted-foreground">
              {telemetry
                ? `${telemetry.guestDevices} guest · ${telemetry.activeTodayCount} DAU${
                    telemetry.telemetrySource === "cloudflare-d1" ? " · Cloudflare D1" : ""
                  }`
                : "Cloudflare D1"}
            </p>
          </div>
          <div className="h-8 w-8 rounded-lg bg-emerald-500/10 text-emerald-400 flex items-center justify-center">
            <Smartphone className="h-4 w-4" />
          </div>
        </div>

        {/* MOVIEBOX REMOTE ENGINE */}
        <div className="glass rounded-2xl p-4 border border-border/60 flex items-start justify-between">
          <div className="space-y-1">
            <span className="text-[11px] font-mono uppercase text-muted-foreground flex items-center gap-1.5">
              <Globe2 className="h-3.5 w-3.5 text-purple-400" />
              MovieBox Engine
            </span>
            <div className="flex items-center gap-2 pt-0.5">
              <span className="font-semibold text-sm text-foreground">
                {remoteCfg?.moviebox_engine_mode || "AUTO (Direct)"}
              </span>
            </div>
            <p className="text-[11px] font-mono text-muted-foreground truncate max-w-[165px]">
              {remoteCfg?.moviebox_mirror_hosts || "Built-in mirrors active"}
            </p>
          </div>
          <div className="h-8 w-8 rounded-lg bg-purple-500/10 text-purple-400 flex items-center justify-center">
            <Globe2 className="h-4 w-4" />
          </div>
        </div>
      </div>

      {/* TABS NAVIGATION */}
      <Tabs value={activeTab} onValueChange={(v: any) => setActiveTab(v)} className="w-full pb-20">
        <TabsList className="mb-6 grid w-full grid-cols-3 max-w-lg bg-secondary/60 p-1 rounded-xl">
          <TabsTrigger value="health" className="text-xs gap-1.5">
            <ShieldCheck className="h-3.5 w-3.5" />
            Rules &amp; Status
          </TabsTrigger>
          <TabsTrigger value="firebase" className="text-xs gap-1.5">
            <Database className="h-3.5 w-3.5" />
            DB Explorer
          </TabsTrigger>
          <TabsTrigger value="audit" className="text-xs gap-1.5">
            <Clock className="h-3.5 w-3.5" />
            Backup &amp; Log
          </TabsTrigger>
        </TabsList>

        {/* ============================================================== */}
        {/* TAB 1: MOVIEBOX OVERRIDES, RULES & 10K DAU ARCHITECTURE         */}
        {/* ============================================================== */}
        <TabsContent value="health" className="space-y-6">
          {/* FIREBASE RULES DEPLOYMENT CARD */}
          <div className="glass rounded-2xl border border-border/60 p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <ShieldCheck className="h-4 w-4 text-emerald-400" />
                  Firebase Security Rules
                </h3>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => copyRules("fs")}
                  className="h-8 gap-1.5 text-xs cursor-pointer"
                >
                  {copiedRule === "fs" ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
                  Copy Firestore Rules
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => copyRules("rtdb")}
                  className="h-8 gap-1.5 text-xs cursor-pointer"
                >
                  {copiedRule === "rtdb" ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
                  Copy RTDB Rules
                </Button>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
              <div className="p-3.5 rounded-xl bg-secondary/40 border border-border/40 flex items-center justify-between">
                <div>
                  <p className="font-semibold text-foreground">Cloud Firestore Rules</p>
                  <p className="text-[11px] text-muted-foreground">Protects users, app_config, app_devices</p>
                </div>
                <a
                  href={`https://console.firebase.google.com/project/${firebaseConfig.projectId}/firestore/rules`}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 text-xs text-amber-400 hover:underline font-medium"
                >
                  Open Console <ExternalLink className="h-3 w-3" />
                </a>
              </div>

              <div className="p-3.5 rounded-xl bg-secondary/40 border border-border/40 flex items-center justify-between">
                <div>
                  <p className="font-semibold text-foreground">Realtime Database (RTDB) Rules</p>
                  <p className="text-[11px] text-muted-foreground">Allows connectionless telemetry_edge writes</p>
                </div>
                <a
                  href={`https://console.firebase.google.com/project/${firebaseConfig.projectId}/database/${firebaseConfig.projectId}-default-rtdb/rules`}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 text-xs text-blue-400 hover:underline font-medium"
                >
                  Open Console <ExternalLink className="h-3 w-3" />
                </a>
              </div>
            </div>
          </div>

          {/* MOVIEBOX REMOTE DOMAIN OVERRIDES STATUS */}
          <div className="glass rounded-2xl border border-border/60 p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <Globe2 className="h-4 w-4 text-purple-400" />
                  MovieBox Overrides
                </h3>
              </div>
              <Link
                to="/app-config"
                className="inline-flex items-center gap-1.5 rounded-lg bg-red-600 hover:bg-red-700 text-white px-3 py-1.5 text-xs font-semibold transition"
              >
                <SlidersHorizontal className="h-3.5 w-3.5" />
                Edit Overrides
              </Link>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 text-xs">
              <div className="p-3 rounded-xl bg-secondary/40 border border-border/40">
                <span className="text-[10px] font-mono uppercase text-muted-foreground block">Engine Mode</span>
                <span className="font-mono font-semibold text-foreground">
                  {remoteCfg?.moviebox_engine_mode || "AUTO (built-in)"}
                </span>
              </div>
              <div className="p-3 rounded-xl bg-secondary/40 border border-border/40">
                <span className="text-[10px] font-mono uppercase text-muted-foreground block">Mirror Hosts Override</span>
                <span className="font-mono text-foreground truncate block">
                  {remoteCfg?.moviebox_mirror_hosts || "Using built-in mirrors"}
                </span>
              </div>
              <div className="p-3 rounded-xl bg-secondary/40 border border-border/40">
                <span className="text-[10px] font-mono uppercase text-muted-foreground block">Mobile BFF Override</span>
                <span className="font-mono text-foreground truncate block">
                  {remoteCfg?.moviebox_mobile_hosts || "Using built-in BFF hosts"}
                </span>
              </div>
            </div>
          </div>
        </TabsContent>

        {/* ============================================================== */}
        {/* TAB 2: FIREBASE DATABASE BROWSER (NO CONSOLE NEEDED)          */}
        {/* ============================================================== */}
        <TabsContent value="firebase" className="space-y-6">
          <div className="glass rounded-2xl border border-border/60 p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <Database className="h-4 w-4 text-amber-500" />
                  Firestore Browser
                </h3>
              </div>
              <Button
                size="sm"
                onClick={() => setIsCreateModalOpen(true)}
                className="h-8 gap-1.5 text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold shrink-0 cursor-pointer"
              >
                <Plus className="h-3.5 w-3.5" />
                Add New Document
              </Button>
            </div>

            {/* PRESET COLLECTION PILLS */}
            <div className="flex flex-wrap items-center gap-2 pt-1">
              <span className="text-[11px] font-mono text-muted-foreground mr-1">Collections:</span>
              {[
                "app_config",
                "app_devices",
                "users",
                "configs",
                "broadcast_notifications",
                "fcm_tokens",
                "banners",
                "sections",
                "curated_collections",
              ].map((cName) => (
                <button
                  key={cName}
                  type="button"
                  onClick={() => loadCollectionDocs(cName)}
                  className={`px-3 py-1 rounded-lg text-xs font-mono transition-colors border cursor-pointer ${
                    selectedCollection === cName
                      ? "bg-amber-500/20 text-amber-300 border-amber-500/40 font-bold"
                      : "bg-secondary/40 text-muted-foreground border-border/40 hover:text-foreground"
                  }`}
                >
                  {cName}
                </button>
              ))}
            </div>

            {/* CUSTOM COLLECTION INPUT */}
            <div className="flex items-center gap-2 max-w-sm pt-1">
              <Input
                type="text"
                placeholder="Or enter custom collection name"
                value={customCollectionName}
                onChange={(e) => setCustomCollectionName(e.target.value)}
                className="h-8 text-xs font-mono"
              />
              <Button
                size="sm"
                variant="outline"
                onClick={() => loadCollectionDocs(customCollectionName)}
                disabled={!customCollectionName.trim() || docsLoading}
                className="h-8 text-xs shrink-0 cursor-pointer"
              >
                Fetch
              </Button>
            </div>
          </div>

          {/* DOCUMENTS LIST */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-foreground flex items-center gap-2">
                <Layers className="h-3.5 w-3.5 text-amber-400" />
                Collection: <code className="text-amber-300 font-mono">{selectedCollection}</code>
                <span className="text-muted-foreground font-normal">
                  ({docsList.length} documents loaded)
                </span>
              </span>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => loadCollectionDocs(selectedCollection)}
                disabled={docsLoading}
                className="h-7 text-xs gap-1 cursor-pointer"
              >
                <RefreshCw className={`h-3 w-3 ${docsLoading ? "animate-spin" : ""}`} /> Refresh
              </Button>
            </div>

            {docsLoading ? (
              <div className="p-8 text-center text-xs text-muted-foreground glass rounded-2xl animate-pulse">
                Loading Firestore documents from {selectedCollection}...
              </div>
            ) : docsList.length === 0 ? (
              <div className="p-8 text-center glass rounded-2xl border border-dashed border-border/60">
                <p className="text-xs text-muted-foreground">
                  No documents found in collection &apos;{selectedCollection}&apos;.
                </p>
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => setIsCreateModalOpen(true)}
                  className="mt-3 text-xs gap-1 cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" /> Create Document
                </Button>
              </div>
            ) : (
              <div className="divide-y divide-border/60 glass rounded-2xl border border-border/60 overflow-hidden">
                {docsList.map((docItem) => {
                  const previewKeys = Object.keys(docItem.data).slice(0, 4);
                  return (
                    <div
                      key={docItem.id}
                      className="p-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-3 hover:bg-white/[0.02] transition-colors"
                    >
                      <div className="min-w-0 space-y-1">
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-bold font-mono text-foreground truncate">
                            {docItem.id}
                          </span>
                        </div>
                        <p className="text-[11px] font-mono text-muted-foreground truncate max-w-xl">
                          {previewKeys.map((k) => `${k}: ${JSON.stringify(docItem.data[k])}`).join(" | ")}
                        </p>
                      </div>

                      <div className="flex items-center gap-1.5 shrink-0">
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() => {
                            setInspectDoc(docItem);
                            setDocJsonText(JSON.stringify(docItem.data, null, 2));
                            setIsEditingDoc(false);
                          }}
                          className="h-7 text-xs gap-1 cursor-pointer"
                        >
                          <Eye className="h-3 w-3" /> Inspect / Edit
                        </Button>
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() => handleDeleteDoc(docItem.id)}
                          className="h-7 text-xs text-red-400 hover:text-red-300 hover:bg-red-500/10 px-2 cursor-pointer"
                        >
                          <Trash2 className="h-3 w-3" />
                        </Button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* REALTIME DATABASE (RTDB) NODE INSPECTOR */}
          <div className="glass rounded-2xl border border-border/60 p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <Zap className="h-4 w-4 text-blue-400" />
                  RTDB Inspector
                </h3>
              </div>
              {rtdbNodeName && (
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => setRtdbNodeName(null)}
                  className="h-7 text-xs self-start sm:self-auto"
                >
                  Close Preview
                </Button>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {["app_config", "telemetry_edge", "configs", "users", "broadcast_notifications"].map(
                (node) => (
                  <button
                    key={node}
                    type="button"
                    onClick={() => void handleInspectRtdbNode(node)}
                    className={`px-3 py-1.5 rounded-lg text-xs font-mono border transition cursor-pointer flex items-center gap-1.5 ${
                      rtdbNodeName === node
                        ? "bg-blue-500/20 text-blue-300 border-blue-500/40 font-semibold"
                        : "bg-secondary/40 text-muted-foreground border-border/40 hover:text-foreground"
                    }`}
                  >
                    <Eye className="h-3 w-3" />/{node}
                  </button>
                )
              )}
            </div>

            {rtdbNodeName && (
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-mono text-blue-400">RTDB /{rtdbNodeName}</span>
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => handleCopyJson(rtdbNodeJson)}
                    className="h-7 text-[11px] gap-1 cursor-pointer"
                  >
                    <Copy className="h-3 w-3" /> Copy JSON
                  </Button>
                </div>
                <pre className="max-h-80 overflow-auto rounded-xl bg-black/80 p-3.5 font-mono text-[11px] text-neutral-300 border border-white/10">
                  {rtdbNodeLoading ? `Fetching /${rtdbNodeName}...` : rtdbNodeJson}
                </pre>
              </div>
            )}
          </div>
        </TabsContent>

        {/* ============================================================== */}
        {/* TAB 3: SYSTEM AUDIT & ACTIVITY LOG                            */}
        {/* ============================================================== */}
        <TabsContent value="audit" className="space-y-6">
          <div className="glass rounded-2xl border border-border/60 divide-y divide-border">
            <div className="p-4 flex items-center justify-between">
              <div>
                <span className="text-xs font-semibold block text-foreground">Data Service Mode</span>
                <span className="text-[11px] text-muted-foreground">
                  Connected directly to Firebase Firestore, RTDB &amp; Remote Config
                </span>
              </div>
              <Tag tone="primary">LIVE PRODUCTION</Tag>
            </div>

            <div className="p-4 flex items-center justify-between">
              <div>
                <span className="text-xs font-semibold block text-foreground">Security Clearance</span>
                <span className="text-[11px] text-muted-foreground">Admin Session Status</span>
              </div>
              <span className="text-xs font-mono text-emerald-400 flex items-center gap-1.5">
                <ShieldCheck className="h-3.5 w-3.5" />
                Zero-Trust Gatekeeper Verified
              </span>
            </div>

            <div className="p-4 flex items-center justify-between">
              <div>
                <span className="text-xs font-semibold block text-foreground">Local Browser Cache</span>
                <span className="text-[11px] text-muted-foreground">
                  Clear browser storage and reload live from Firebase
                </span>
              </div>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => {
                  if (window.confirm("Purge browser cache and reload fresh from Firebase?")) {
                    resetDemo();
                    toast.success("Cache cleared! Reloaded fresh data from Firebase.");
                  }
                }}
                className="text-xs text-red-400 hover:text-red-300 cursor-pointer"
              >
                Purge Local Cache
              </Button>
            </div>
          </div>

          {/* FULL CONFIG BACKUP JSON (COPY / DOWNLOAD) */}
          <div className="glass rounded-2xl border border-border/60 p-5 space-y-3">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
                  <Database className="h-4 w-4 text-primary" />
                  Full Configuration Backup JSON
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Export a snapshot of banners, sections, providers, curated lists, and Remote Config.
                </p>
              </div>
              <div className="flex items-center gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() =>
                    handleCopyJson(
                      JSON.stringify(
                        {
                          exportedAt: new Date().toISOString(),
                          projectId: firebaseConfig.projectId,
                          remoteConfig: remoteCfg || {},
                          storeDraft: adminState.draft || {},
                        },
                        null,
                        2
                      )
                    )
                  }
                  className="h-8 text-xs gap-1.5 cursor-pointer"
                >
                  <Copy className="h-3.5 w-3.5" /> Copy JSON
                </Button>
                <Button
                  size="sm"
                  onClick={handleDownloadBackupJson}
                  className="h-8 text-xs gap-1.5 cursor-pointer"
                >
                  <Download className="h-3.5 w-3.5" /> Download .json
                </Button>
              </div>
            </div>
            <pre className="max-h-60 overflow-auto rounded-xl bg-black/80 p-3 font-mono text-[11px] text-neutral-300 border border-white/10">
              {JSON.stringify(
                {
                  projectId: firebaseConfig.projectId,
                  banners: adminState.draft?.banners?.length ?? 0,
                  sections: adminState.draft?.sections?.length ?? 0,
                  providers: adminState.draft?.providers?.length ?? 0,
                  curated: adminState.draft?.curated?.length ?? 0,
                  remoteConfig: remoteCfg || {},
                },
                null,
                2
              )}
            </pre>
          </div>

          <div className="space-y-3">
            <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
              <Clock className="h-4 w-4 text-muted-foreground" />
              Activity Audit Trail
            </h3>

            {adminState.log.length > 0 ? (
              <ul className="divide-y divide-border glass rounded-2xl border border-border/60 overflow-hidden">
                {adminState.log.map((l) => (
                  <li
                    key={l.id}
                    className="flex flex-col gap-1 px-4 py-3 text-xs md:flex-row md:items-center md:justify-between"
                  >
                    <div className="flex items-center gap-2">
                      <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-secondary font-semibold uppercase">
                        {l.action}
                      </span>
                      <span className="text-foreground">{l.target}</span>
                    </div>
                    <time className="font-mono text-[11px] text-muted-foreground">
                      {new Date(l.at).toLocaleString()}
                    </time>
                  </li>
                ))}
              </ul>
            ) : (
              <Empty>No recent activity logged in this session.</Empty>
            )}
          </div>
        </TabsContent>
      </Tabs>

      {/* INSPECT / EDIT DOCUMENT MODAL */}
      <Dialog open={!!inspectDoc} onOpenChange={(open) => !open && setInspectDoc(null)}>
        <DialogContent className="glass sm:max-w-2xl border border-border/60 bg-neutral-950/95 backdrop-blur-2xl p-6">
          <DialogHeader className="text-left space-y-1">
            <div className="flex items-center gap-2">
              <Database className="h-4 w-4 text-amber-500" />
              <DialogTitle className="text-sm font-bold font-mono">
                {selectedCollection} / {inspectDoc?.id}
              </DialogTitle>
            </div>
            <DialogDescription className="text-xs text-muted-foreground">
              {isEditingDoc
                ? "Modify JSON fields and click Save to write live changes to Firestore."
                : "Inspecting raw document fields."}
            </DialogDescription>
          </DialogHeader>

          <div className="py-2">
            {isEditingDoc ? (
              <textarea
                value={docJsonText}
                onChange={(e) => setDocJsonText(e.target.value)}
                rows={14}
                className="w-full rounded-xl bg-black/80 p-3 font-mono text-xs text-amber-300 border border-amber-500/30 focus:outline-none focus:border-amber-500 selection:bg-amber-500 selection:text-black"
              />
            ) : (
              <pre className="max-h-96 overflow-y-auto rounded-xl bg-black/80 p-4 font-mono text-xs text-neutral-300 border border-white/5">
                {JSON.stringify(inspectDoc?.data, null, 2)}
              </pre>
            )}
          </div>

          <DialogFooter className="flex items-center justify-between sm:justify-between w-full pt-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() => handleCopyJson(docJsonText || JSON.stringify(inspectDoc?.data, null, 2))}
              className="h-8 gap-1.5 text-xs"
            >
              <Copy className="h-3 w-3" /> Copy JSON
            </Button>

            <div className="flex items-center gap-2">
              {isEditingDoc ? (
                <>
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={() => setIsEditingDoc(false)}
                    className="h-8 text-xs"
                  >
                    Cancel
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    onClick={handleSaveEditedDoc}
                    className="h-8 text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold"
                  >
                    Save Changes
                  </Button>
                </>
              ) : (
                <>
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={() => setInspectDoc(null)}
                    className="h-8 text-xs"
                  >
                    Close
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    onClick={() => setIsEditingDoc(true)}
                    className="h-8 text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold"
                  >
                    Edit Document
                  </Button>
                </>
              )}
            </div>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* CREATE NEW DOCUMENT MODAL */}
      <Dialog open={isCreateModalOpen} onOpenChange={setIsCreateModalOpen}>
        <DialogContent className="glass sm:max-w-lg border border-border/60 bg-neutral-950/95 backdrop-blur-2xl p-6">
          <DialogHeader className="text-left space-y-1">
            <div className="flex items-center gap-2">
              <Plus className="h-4 w-4 text-amber-500" />
              <DialogTitle className="text-sm font-bold">
                Add Document to &apos;{selectedCollection}&apos;
              </DialogTitle>
            </div>
            <DialogDescription className="text-xs text-muted-foreground">
              Create a new document with custom ID and initial JSON payload.
            </DialogDescription>
          </DialogHeader>

          <div className="space-y-3 py-2">
            <div className="space-y-1 text-left">
              <label className="text-[11px] font-medium text-neutral-300">Document ID *</label>
              <Input
                type="text"
                placeholder="e.g. update or banner_101"
                value={newDocId}
                onChange={(e) => setNewDocId(e.target.value)}
                className="h-9 text-xs font-mono"
                required
              />
            </div>

            <div className="space-y-1 text-left">
              <label className="text-[11px] font-medium text-neutral-300">Initial JSON Payload</label>
              <textarea
                value={newDocContent}
                onChange={(e) => setNewDocContent(e.target.value)}
                rows={8}
                className="w-full rounded-xl bg-black/80 p-3 font-mono text-xs text-neutral-300 border border-white/10 focus:outline-none focus:border-amber-500"
              />
            </div>
          </div>

          <DialogFooter className="pt-2 gap-2">
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={() => setIsCreateModalOpen(false)}
              className="text-xs"
            >
              Cancel
            </Button>
            <Button
              type="button"
              size="sm"
              onClick={handleCreateDoc}
              className="text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold"
            >
              Create in Firestore
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
