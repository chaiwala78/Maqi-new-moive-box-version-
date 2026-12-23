import { useEffect, useState } from "react";
import { createFileRoute } from "@tanstack/react-router";
import {
  Ban,
  Link2,
  Pin,
  Plus,
  RefreshCw,
  ShieldAlert,
  Trash2,
  Wrench,
} from "lucide-react";
import { toast } from "sonner";
import { Field, PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Switch } from "@/components/ui/switch";
import { pageHead } from "@/lib/head";
import {
  deleteContentOverride,
  fetchContentOverrides,
  saveContentOverride,
  type ContentOverride,
} from "@/lib/firebase-ops";
import { auth, onAuthStateChanged } from "@/lib/firebase";

export const Route = createFileRoute("/overrides")({
  head: pageHead(
    "Content & Stream Overrides",
    "Pin custom stream URLs, hide/DMCA takedown titles, or boost trending titles remotely."
  ),
  component: OverridesPage,
});

function isValidOptionalHttps(raw: string): boolean {
  const t = raw.trim();
  if (!t) return true;
  try {
    const u = new URL(t);
    return u.protocol === "https:";
  } catch {
    return false;
  }
}

function OverridesPage() {
  const [items, setItems] = useState<ContentOverride[]>([]);
  const [loading, setLoading] = useState(false);
  const [permError, setPermError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  // Form
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [title, setTitle] = useState("");
  const [contentId, setContentId] = useState("");
  const [mediaType, setMediaType] = useState<"movie" | "tv" | "anime">("movie");
  const [season, setSeason] = useState("");
  const [episode, setEpisode] = useState("");
  const [streamUrl, setStreamUrl] = useState("");
  const [mirrorUrl, setMirrorUrl] = useState("");
  const [hidden, setHidden] = useState(false);
  const [dmcaReason, setDmcaReason] = useState("");
  const [pinned, setPinned] = useState(false);
  const [boostRank, setBoostRank] = useState("100");
  const [notes, setNotes] = useState("");

  async function loadItems() {
    setLoading(true);
    try {
      const res = await fetchContentOverrides();
      setItems(res.overrides);
      setPermError(res.permissionError || null);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, () => void loadItems());
    void loadItems();
    return () => unsub();
  }, []);

  function resetForm() {
    setEditingId(undefined);
    setTitle("");
    setContentId("");
    setMediaType("movie");
    setSeason("");
    setEpisode("");
    setStreamUrl("");
    setMirrorUrl("");
    setHidden(false);
    setDmcaReason("");
    setPinned(false);
    setBoostRank("100");
    setNotes("");
  }

  function loadIntoForm(it: ContentOverride) {
    setEditingId(it.id);
    setTitle(it.title);
    setContentId(it.contentId);
    setMediaType(it.mediaType);
    setSeason(it.season != null ? String(it.season) : "");
    setEpisode(it.episode != null ? String(it.episode) : "");
    setStreamUrl(it.streamUrl || "");
    setMirrorUrl(it.mirrorUrl || "");
    setHidden(it.hidden);
    setDmcaReason(it.dmcaReason || "");
    setPinned(it.pinned);
    setBoostRank(String(it.boostRank || 0));
    setNotes(it.notes || "");
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  async function handleSave(e: React.FormEvent) {
    e.preventDefault();
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!title.trim() || !contentId.trim()) {
      toast.error("Title and MovieBox Subject ID are required.");
      return;
    }
    if (!isValidOptionalHttps(streamUrl) || !isValidOptionalHttps(mirrorUrl)) {
      toast.error("Override Stream/Mirror URLs must start with https://");
      return;
    }
    setSaving(true);
    try {
      await saveContentOverride({
        ...(editingId ? { id: editingId } : {}),
        title: title.trim(),
        contentId: contentId.trim(),
        mediaType,
        season: season ? Number(season) : null,
        episode: episode ? Number(episode) : null,
        streamUrl: streamUrl.trim(),
        mirrorUrl: mirrorUrl.trim(),
        hidden,
        dmcaReason: dmcaReason.trim(),
        pinned,
        boostRank: Number(boostRank) || 0,
        notes: notes.trim(),
      });
      toast.success(editingId ? "Override updated live!" : "Override saved live!");
      resetForm();
      void loadItems();
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Failed to save override");
    } finally {
      setSaving(false);
    }
  }

  async function handleDelete(item: ContentOverride) {
    if (!auth.currentUser) {
      toast.error("Connect Google Admin Auth in the header first.");
      return;
    }
    if (!window.confirm(`Delete override for "${item.title}"?`)) return;
    try {
      await deleteContentOverride(item.id);
      setItems((prev) => prev.filter((x) => x.id !== item.id));
      toast.success("Override removed");
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Failed to delete");
    }
  }

  return (
    <>
      <PageHeader
        title="Overrides"
        action={
          <Button
            size="sm"
            variant="outline"
            onClick={() => void loadItems()}
            disabled={loading}
            className="h-8 gap-1.5 text-xs cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </Button>
        }
      >
        Custom mirrors, takedowns, and ranking boosts.
      </PageHeader>

      <Ready>
        <div className="space-y-6 pb-20">
          {permError && (
            <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 p-4 flex items-start gap-2.5">
              <ShieldAlert className="h-5 w-5 text-amber-400 shrink-0 mt-0.5" />
              <p className="text-xs text-foreground">{permError}</p>
            </div>
          )}

          {/* Create / Edit Override Form */}
          <form
            onSubmit={handleSave}
            className="glass rounded-2xl p-5 border border-border/60 space-y-4"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold flex items-center gap-2">
                <Wrench className="h-4 w-4 text-primary" />
                {editingId ? "Edit Override Rule" : "Add Content / Stream Override"}
              </h2>
              {editingId && (
                <Button type="button" size="sm" variant="ghost" onClick={resetForm} className="text-xs">
                  Cancel Edit
                </Button>
              )}
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <Field label="Title Name">
                <Input
                  placeholder="e.g. Solo Leveling S2"
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  required
                />
              </Field>
              <Field label="MovieBox Subject ID">
                <Input
                  placeholder="e.g. 3031523986904970440"
                  value={contentId}
                  onChange={(e) => setContentId(e.target.value)}
                  className="font-mono text-xs"
                  required
                />
              </Field>
              <Field label="Media Type">
                <select
                  value={mediaType}
                  onChange={(e) => setMediaType(e.target.value as "movie" | "tv" | "anime")}
                  className="w-full h-9 rounded-md border border-input bg-background px-3 text-xs font-mono"
                >
                  <option value="movie">Movie</option>
                  <option value="tv">TV Series</option>
                  <option value="anime">Anime</option>
                </select>
              </Field>
            </div>

            <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
              <Field label="Season (Optional)">
                <Input
                  type="number"
                  min={1}
                  placeholder="e.g. 1"
                  value={season}
                  onChange={(e) => setSeason(e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
              <Field label="Episode (Optional)">
                <Input
                  type="number"
                  min={1}
                  placeholder="e.g. 6"
                  value={episode}
                  onChange={(e) => setEpisode(e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
              <Field label="Boost Priority Rank">
                <Input
                  type="number"
                  value={boostRank}
                  onChange={(e) => setBoostRank(e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
              <div className="flex flex-col justify-end gap-2 pb-1">
                <label className="flex items-center justify-between text-xs gap-2">
                  <span className="flex items-center gap-1.5 text-amber-300">
                    <Pin className="h-3.5 w-3.5" /> Pin / Boost
                  </span>
                  <Switch checked={pinned} onCheckedChange={setPinned} />
                </label>
                <label className="flex items-center justify-between text-xs gap-2">
                  <span className="flex items-center gap-1.5 text-red-400">
                    <Ban className="h-3.5 w-3.5" /> Hide / DMCA
                  </span>
                  <Switch checked={hidden} onCheckedChange={setHidden} />
                </label>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <Field label="Primary Override Stream URL (HTTPS)" hint="Direct .m3u8 / .mp4 / embed URL">
                <Input
                  placeholder="https://..."
                  value={streamUrl}
                  onChange={(e) => setStreamUrl(e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
              <Field label="Backup Mirror URL (HTTPS)" hint="Fallback if primary fails">
                <Input
                  placeholder="https://..."
                  value={mirrorUrl}
                  onChange={(e) => setMirrorUrl(e.target.value)}
                  className="font-mono text-xs"
                />
              </Field>
            </div>

            {hidden && (
              <Field label="Hide / DMCA Takedown Reason">
                <Input
                  placeholder="e.g. Copyright complaint #123"
                  value={dmcaReason}
                  onChange={(e) => setDmcaReason(e.target.value)}
                />
              </Field>
            )}

            <Field label="Internal Admin Notes (Optional)">
              <Textarea
                rows={2}
                placeholder="Context for why this override was added..."
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                className="text-xs"
              />
            </Field>

            <div className="flex justify-end">
              <Button
                type="submit"
                disabled={saving}
                className="gap-1.5 bg-red-600 hover:bg-red-700 text-white text-xs font-semibold cursor-pointer"
              >
                <Plus className="h-3.5 w-3.5" />
                {saving ? "Saving..." : editingId ? "Update Override Live" : "Save Override Live"}
              </Button>
            </div>
          </form>

          {/* Existing Overrides */}
          <div className="space-y-2.5">
            <h3 className="text-xs font-mono uppercase tracking-wider text-muted-foreground">
              Active Override Rules ({items.length})
            </h3>
            {items.length === 0 ? (
              <div className="glass rounded-2xl p-8 text-center text-xs text-muted-foreground border border-border/60">
                {loading ? "Loading content overrides..." : "No active overrides configured yet."}
              </div>
            ) : (
              items.map((it) => (
                <div
                  key={it.id}
                  className="glass rounded-2xl p-4 border border-border/60 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-semibold text-sm text-foreground">{it.title}</span>
                      <span className="font-mono text-[11px] text-muted-foreground">
                        #{it.contentId} · {it.mediaType}
                        {it.season ? ` · S${it.season}` : ""}
                        {it.episode ? `E${it.episode}` : ""}
                      </span>
                      {it.hidden && <Tag tone="danger">Hidden / DMCA</Tag>}
                      {it.pinned && <Tag tone="warning">Pinned #{it.boostRank}</Tag>}
                      {it.streamUrl && (
                        <Tag tone="ok">
                          <Link2 className="inline h-3 w-3 mr-1" />
                          Custom Stream
                        </Tag>
                      )}
                    </div>
                    {it.streamUrl && (
                      <p className="font-mono text-[11px] text-emerald-400 truncate max-w-xl">
                        {it.streamUrl}
                      </p>
                    )}
                    {it.hidden && it.dmcaReason && (
                      <p className="text-xs text-red-300">Reason: {it.dmcaReason}</p>
                    )}
                    {it.notes && <p className="text-xs text-muted-foreground">{it.notes}</p>}
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => loadIntoForm(it)}
                      className="h-8 text-xs cursor-pointer"
                    >
                      Edit
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() => void handleDelete(it)}
                      className="h-8 px-2 text-red-400 hover:bg-red-500/10 cursor-pointer"
                      aria-label="Delete override"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </Ready>
    </>
  );
}
