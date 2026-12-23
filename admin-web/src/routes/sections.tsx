import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import { Layers, Palette, Pencil, Plus, Settings2, Sparkles, Trash2, X, Search, ArrowLeft } from "lucide-react";
import { toast } from "sonner";
import { ConfirmDelete, Empty, Field, OrderButtons, PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { move, mutate, uid, useAdmin } from "@/services/store";
import type { CuratedList, HomeSection } from "@/services/types";
import { pageHead } from "@/lib/head";
import { MovieBoxSearchModal } from "@/components/admin/MovieBoxSearchModal";
import { isMovieBoxTv } from "@/services/moviebox-service";
import { useBackHandler } from "@/lib/useBackHandler";

export const Route = createFileRoute("/sections")({
  head: pageHead("Sections & Curated", "Manage dynamic home categories and curated collections for MaQi."),
  component: SectionsPage,
});

function SectionsPage() {
  const s = useAdmin();
  const [tab, setTab] = useState<"sections" | "curated">("sections");
  const [editingSection, setEditingSection] = useState<HomeSection | null>(null);
  const [editingCollection, setEditingCollection] = useState<CuratedList | null>(null);

  const sectionsCount = s.draft?.sections?.length ?? 0;
  const curatedCount = s.draft?.curated?.length ?? 0;

  return (
    <>
      <PageHeader
        title="Sections & Collections"
        action={
          tab === "sections" ? (
            <Button
              onClick={() =>
                setEditingSection({
                  id: `sec_${uid()}`,
                  key: "",
                  title: "",
                  tab_name: "",
                  enabled: true,
                  badge: "",
                  card_type: "STANDARD",
                  config: { itemLimit: 20, source: "/trending" },
                })
              }
            >
              <Plus className="mr-1.5 h-4 w-4" /> Add Section
            </Button>
          ) : (
            <Button
              onClick={() =>
                setEditingCollection({
                  id: `col_${uid()}`,
                  name: "",
                  description: "",
                  badge: "FEATURED",
                  themeColor: "#E50914",
                  bannerImage: "",
                  enabled: true,
                  tmdbIds: [],
                })
              }
            >
              <Plus className="mr-1.5 h-4 w-4" /> Add Collection
            </Button>
          )
        }
      >
        Home rows and curated spotlight lists.
      </PageHeader>

      <Tabs value={tab} onValueChange={(v) => setTab(v as any)} className="space-y-4">
        <TabsList className="glass grid w-full grid-cols-2">
          <TabsTrigger value="sections" className="gap-2">
            <Layers className="h-4 w-4" />
            <span>Home Sections</span>
            <span className="rounded-full bg-secondary px-2 py-0.5 text-xs text-muted-foreground">{sectionsCount}</span>
          </TabsTrigger>
          <TabsTrigger value="curated" className="gap-2">
            <Sparkles className="h-4 w-4" />
            <span>Curated Collections</span>
            <span className="rounded-full bg-secondary px-2 py-0.5 text-xs text-muted-foreground">{curatedCount}</span>
          </TabsTrigger>
        </TabsList>

        {/* ================= TAB 1: HOME SECTIONS ================= */}
        <TabsContent value="sections">
          <Ready>
            {s.draft?.sections.length ? (
              <ul className="space-y-2.5">
                {s.draft.sections.map((x, i, arr) => (
                  <li key={x.id} className="glass flex items-center gap-3 rounded-2xl p-3.5">
                    <OrderButtons
                      index={i}
                      length={arr.length}
                      onMove={(d) => mutate("sections", (a) => move(a, i, d), "Reordered section", x.title)}
                    />
                    <span className="w-6 font-mono text-xs text-muted-foreground">#{i + 1}</span>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2 flex-wrap">
                        <p className="truncate text-sm font-semibold">{x.title}</p>
                        {x.tab_name && (
                          <span className="rounded bg-sky-500/15 border border-sky-500/30 px-1.5 py-0.5 text-[10px] font-medium text-sky-400">
                            Tab: {x.tab_name}
                          </span>
                        )}
                        {x.badge && (
                          <span className="rounded bg-primary/20 px-1.5 py-0.5 text-[10px] font-bold text-primary uppercase">
                            {x.badge}
                          </span>
                        )}
                        {!x.enabled && <Tag tone="warning">Hidden</Tag>}
                      </div>
                      <p className="mt-0.5 truncate font-mono text-[11px] text-muted-foreground">
                        {x.key} · {x.config.source} · max {x.config.itemLimit} items
                      </p>
                    </div>

                    <Switch
                      checked={x.enabled}
                      aria-label="Enabled"
                      onCheckedChange={(v) =>
                        mutate(
                          "sections",
                          (a) => a.map((y) => (y.id === x.id ? { ...y, enabled: v } : y)),
                          v ? "Enabled section" : "Disabled section",
                          x.title
                        )
                      }
                    />

                    <div className="flex items-center gap-1">
                      <Button
                        variant="ghost"
                        size="icon"
                        className="h-8 w-8"
                        aria-label="Edit"
                        onClick={() => setEditingSection(x)}
                      >
                        <Pencil className="h-4 w-4" />
                      </Button>
                      <ConfirmDelete
                        what={x.title}
                        onConfirm={() =>
                          mutate(
                            "sections",
                            (a) => a.filter((y) => y.id !== x.id),
                            "Deleted section",
                            x.title
                          )
                        }
                      />
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <Empty>No home sections found. Tap 'Add Section' above to create one.</Empty>
            )}
          </Ready>
        </TabsContent>

        {/* ================= TAB 2: CURATED COLLECTIONS ================= */}
        <TabsContent value="curated">
          <Ready>
            {s.draft?.curated.length ? (
              <ul className="space-y-3">
                {s.draft.curated.map((col, i, arr) => {
                  const theme = col.themeColor || "#E50914";
                  return (
                    <li key={col.id} className="glass flex items-start gap-3 rounded-2xl p-3.5">
                      <OrderButtons
                        index={i}
                        length={arr.length}
                        onMove={(d) => mutate("curated", (a) => move(a, i, d), "Reordered collection", col.name)}
                      />
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-mono text-xs text-muted-foreground">#{i + 1}</span>
                          <span
                            className="h-3 w-3 rounded-full border border-border shrink-0"
                            style={{ backgroundColor: theme }}
                            title={`Theme color: ${theme}`}
                          />
                          <p className="truncate text-sm font-semibold">{col.name}</p>
                          {col.badge && (
                            <span
                              className="rounded px-1.5 py-0.5 text-[10px] font-bold uppercase tracking-wider text-foreground"
                              style={{ backgroundColor: theme }}
                            >
                              {col.badge}
                            </span>
                          )}
                          <Tag tone="muted">{col.tmdbIds.length} titles</Tag>
                          {col.enabled === false && <Tag tone="warning">Hidden</Tag>}
                        </div>

                        {col.description && (
                          <p className="mt-1 text-xs text-muted-foreground">{col.description}</p>
                        )}

                        <div className="mt-2 flex flex-wrap gap-1.5 font-mono text-[11px] text-muted-foreground">
                          <span className="rounded bg-secondary px-2 py-0.5">ID: {col.id}</span>
                          {col.tmdbIds.length > 0 && (
                            <span className="rounded bg-secondary px-2 py-0.5">
                              MovieBox: {col.tmdbIds.slice(0, 4).join(", ")}
                              {col.tmdbIds.length > 4 ? ` +${col.tmdbIds.length - 4} more` : ""}
                            </span>
                          )}
                        </div>
                      </div>

                      <Switch
                        checked={col.enabled !== false}
                        aria-label="Enabled"
                        onCheckedChange={(v) =>
                          mutate(
                            "curated",
                            (a) => a.map((c) => (c.id === col.id ? { ...c, enabled: v } : c)),
                            v ? "Enabled collection" : "Disabled collection",
                            col.name
                          )
                        }
                      />

                      <div className="flex flex-col gap-1">
                        <Button
                          variant="ghost"
                          size="icon"
                          className="h-8 w-8"
                          aria-label="Edit"
                          onClick={() => setEditingCollection(col)}
                        >
                          <Pencil className="h-4 w-4" />
                        </Button>
                        <ConfirmDelete
                          what={col.name}
                          onConfirm={() =>
                            mutate(
                              "curated",
                              (a) => a.filter((c) => c.id !== col.id),
                              "Deleted collection",
                              col.name
                            )
                          }
                        />
                      </div>
                    </li>
                  );
                })}
              </ul>
            ) : (
              <Empty>No curated collections found. Tap 'Add Collection' above to create one.</Empty>
            )}
          </Ready>
        </TabsContent>
      </Tabs>

      {/* SECTION MODAL (ADD / EDIT) */}
      {editingSection && (
        <SectionEditorModal
          key={editingSection.id}
          item={editingSection}
          onClose={() => setEditingSection(null)}
        />
      )}

      {/* CURATED COLLECTION MODAL (ADD / EDIT) */}
      {editingCollection && (
        <CuratedCollectionModal
          key={editingCollection.id}
          item={editingCollection}
          onClose={() => setEditingCollection(null)}
        />
      )}
    </>
  );
}

function SectionEditorModal({
  item,
  onClose,
}: {
  item: HomeSection;
  onClose: () => void;
}) {
  const [title, setTitle] = useState(item.title);
  const [tabName, setTabName] = useState(item.tab_name || "");
  const [key, setKey] = useState(item.key);
  const [limit, setLimit] = useState(String(item.config.itemLimit || 20));
  const [source, setSource] = useState(item.config.source || "");
  const [badge, setBadge] = useState(item.badge || "");
  const [cardType, setCardType] = useState(item.card_type || "STANDARD");

  // 📱 Mobile Back Button & Gesture Support
  useBackHandler(true, onClose, "section_editor");

  function save(): void {
    if (!title.trim()) {
      toast.error("Section title is required.");
      return;
    }
    const cleanKey = key.trim() || title.toLowerCase().replace(/[^a-z0-9]+/g, "_");
    const n = Number(limit);
    if (!Number.isInteger(n) || n < 1 || n > 100) {
      toast.error("Item limit must be 1–100.");
      return;
    }
    if (!source.trim()) {
      toast.error("Backend source endpoint is required.");
      return;
    }

    const updated: HomeSection = {
      id: item.id || cleanKey,
      key: cleanKey,
      title: title.trim(),
      tab_name: tabName.trim() || undefined,
      enabled: item.enabled !== false,
      badge: badge.trim(),
      card_type: cardType,
      config: {
        itemLimit: n,
        source: source.trim(),
      },
    };

    mutate(
      "sections",
      (a) => {
        const exists = a.some((x) => x.id === item.id);
        if (exists) {
          return a.map((x) => (x.id === item.id ? updated : x));
        }
        return [...a, updated];
      },
      item.title ? "Updated section" : "Added new section",
      updated.title
    );

    toast.success("Saved to draft");
    onClose();
  }

  return (
    <Sheet open onOpenChange={(o) => !o && onClose()}>
      <SheetContent side="bottom" className="mx-auto max-w-lg max-h-[85vh] overflow-y-auto rounded-t-2xl">
        <SheetHeader className="text-left space-y-1">
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              aria-label="Back"
              className="flex h-9 w-9 items-center justify-center rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 transition active:scale-95 cursor-pointer"
            >
              <ArrowLeft className="h-4 w-4" />
            </button>
            <div>
              <SheetTitle className="text-base sm:text-lg font-bold">{item.title ? `Edit: ${item.title}` : "Add New Home Section"}</SheetTitle>
              <SheetDescription className="text-xs text-muted-foreground">Configure dynamic movies &amp; series shelf.</SheetDescription>
            </div>
          </div>
        </SheetHeader>
        <div className="space-y-4 px-4 pb-6 pt-3">
          <Field label="Section Title">
            <Input
              placeholder="e.g. ⚡ Action Hits or South Blockbusters"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>

          <Field
            label="Hero Top Tab Name (Optional)"
            hint="Short label for Hero Banner scrolling tabs (e.g. 'Latest', 'Movies', 'Anime', 'Action')"
          >
            <Input
              placeholder="e.g. Latest (Leave empty for auto-generated short name)"
              value={tabName}
              onChange={(e) => setTabName(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 gap-3 min-[420px]:grid-cols-2">
            <Field label="Section ID / Key" hint="Internal key for app">
              <Input
                placeholder="action_hits"
                className="font-mono text-xs"
                value={key}
                onChange={(e) => setKey(e.target.value)}
              />
            </Field>

            <Field label="Item Limit" hint="Max titles loaded (1–100)">
              <Input inputMode="numeric" value={limit} onChange={(e) => setLimit(e.target.value)} />
            </Field>
          </div>

          <Field
            label="Backend Source Endpoint"
            hint="MovieBox edge route (e.g. /trending, /movies, /tv-series, /animation, /kdrama, /cdrama, /short-drama)"
          >
            <Input className="font-mono text-xs" value={source} onChange={(e) => setSource(e.target.value)} />
          </Field>

          <div className="grid grid-cols-1 gap-3 min-[420px]:grid-cols-2">
            <Field label="Badge Label (Optional)" hint="e.g. HOT, NEW, 4K">
              <Input
                placeholder="HOT"
                className="uppercase text-xs"
                value={badge}
                onChange={(e) => setBadge(e.target.value)}
              />
            </Field>

            <Field label="Card Style">
              <select
                className="w-full h-9 rounded-md border border-input bg-background px-3 py-1 text-xs shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring"
                value={cardType}
                onChange={(e) => setCardType(e.target.value)}
              >
                <option value="STANDARD">STANDARD (Vertical Poster)</option>
                <option value="SMALL">SMALL (Compact)</option>
              </select>
            </Field>
          </div>

          <div className="flex gap-2 pt-2">
            <Button variant="secondary" className="flex-1" onClick={onClose}>
              Cancel
            </Button>
            <Button className="flex-1" onClick={save}>
              Save to draft
            </Button>
          </div>
        </div>
      </SheetContent>
    </Sheet>
  );
}

function CuratedCollectionModal({
  item,
  onClose,
}: {
  item: CuratedList;
  onClose: () => void;
}) {
  const [id, setId] = useState(item.id);
  const [name, setName] = useState(item.name);
  const [description, setDescription] = useState(item.description || "");
  const [badge, setBadge] = useState(item.badge || "ACTION");
  const [themeColor, setThemeColor] = useState(item.themeColor || "#E50914");
  const [bannerImage, setBannerImage] = useState(item.bannerImage || "");
  const [idsInput, setIdsInput] = useState(item.tmdbIds.join(", "));
  const [itemTypes, setItemTypes] = useState<Record<string, "movie" | "tv">>(item.itemTypes || {});
  const [itemSlugs, setItemSlugs] = useState<Record<string, string>>(item.itemSlugs || {});
  const [pickerOpen, setPickerOpen] = useState(false);

  useBackHandler(true, onClose, "collection_editor");

  function save(): void {
    if (!name.trim()) {
      toast.error("Collection title is required.");
      return;
    }
    const cleanId = id.trim() || name.toLowerCase().replace(/[^a-z0-9]+/g, "_");
    const parsedIds = idsInput
      .split(/[,\s]+/)
      .map((x) => x.trim())
      .filter((x) => /^[a-zA-Z0-9._~-]{1,200}$/.test(x));

    const updated: CuratedList = {
      id: cleanId,
      name: name.trim(),
      description: description.trim(),
      badge: badge.trim().toUpperCase(),
      themeColor: themeColor.trim() || "#E50914",
      bannerImage: bannerImage.trim(),
      enabled: item.enabled !== false,
      tmdbIds: Array.from(new Set(parsedIds)),
      itemTypes,
      itemSlugs,
    };

    mutate(
      "curated",
      (a) => {
        const exists = a.some((c) => c.id === item.id);
        if (exists) {
          return a.map((c) => (c.id === item.id ? updated : c));
        }
        return [updated, ...a];
      },
      item.name ? "Updated collection" : "Added collection",
      updated.name
    );

    toast.success("Saved to draft");
    onClose();
  }

  return (
    <Sheet open onOpenChange={(o) => !o && onClose()}>
      <SheetContent side="bottom" className="mx-auto max-w-xl max-h-[85vh] overflow-y-auto rounded-t-2xl">
        <SheetHeader className="text-left space-y-1">
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              aria-label="Back"
              className="flex h-9 w-9 items-center justify-center rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 transition active:scale-95 cursor-pointer"
            >
              <ArrowLeft className="h-4 w-4" />
            </button>
            <div>
              <SheetTitle className="text-base sm:text-lg font-bold">{item.name ? `Edit: ${item.name}` : "Add New Curated Collection"}</SheetTitle>
              <SheetDescription className="text-xs text-muted-foreground">
                Featured shelves and ranking lists on the home screen.
              </SheetDescription>
            </div>
          </div>
        </SheetHeader>

        <div className="space-y-4 px-4 pb-6 pt-3">
          <div className="grid grid-cols-1 gap-3 min-[420px]:grid-cols-2">
            <Field label="Collection Title">
              <Input
                placeholder="e.g. Action Blockbusters"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>

            <Field label="Collection ID" hint="Unique key (e.g. action_hits)">
              <Input
                placeholder="action_blockbusters"
                value={id}
                className="font-mono text-xs"
                onChange={(e) => setId(e.target.value)}
              />
            </Field>
          </div>

          <Field label="Subtitle / Tagline">
            <Input
              placeholder="e.g. High octane thrillers & battles"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 gap-3 min-[420px]:grid-cols-2">
            <Field label="Badge Text" hint="Small label on card (e.g. ACTION, SURVIVAL)">
              <Input
                placeholder="ACTION"
                value={badge}
                className="uppercase"
                onChange={(e) => setBadge(e.target.value)}
              />
            </Field>

            <Field label="Theme Color" hint="Hex color code">
              <div className="flex items-center gap-2">
                <input
                  type="color"
                  value={themeColor.startsWith("#") ? themeColor : "#E50914"}
                  onChange={(e) => setThemeColor(e.target.value)}
                  className="h-9 w-10 cursor-pointer rounded border border-border bg-transparent p-0.5"
                />
                <Input
                  placeholder="#E50914"
                  value={themeColor}
                  className="font-mono text-xs"
                  onChange={(e) => setThemeColor(e.target.value)}
                />
              </div>
            </Field>
          </div>

          <Field label="Banner Image URL (Optional)" hint="Header background image">
            <Input
              placeholder="https://..."
              value={bannerImage}
              className="text-xs"
              onChange={(e) => setBannerImage(e.target.value)}
            />
          </Field>

          <div>
            <div className="flex items-center justify-between pb-1.5">
              <label className="text-xs font-medium text-foreground">MovieBox Subject IDs / Slugs</label>
              <button
                type="button"
                onClick={() => setPickerOpen(true)}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-primary hover:underline cursor-pointer"
              >
                <Search className="h-3 w-3" /> Search MovieBox
              </button>
            </div>
            <textarea
              className="w-full min-h-[90px] rounded-md border border-input bg-transparent px-3 py-2 text-xs font-mono shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring"
              placeholder="3031523986904970440, ..."
              value={idsInput}
              onChange={(e) => setIdsInput(e.target.value)}
            />
            <p className="pt-1 text-[11px] text-muted-foreground">
              Comma-separated MovieBox Subject IDs or slugs. Order controls ranking in the app.
            </p>
          </div>

          <div className="flex gap-2 pt-3">
            <Button variant="secondary" className="flex-1" onClick={onClose}>
              Cancel
            </Button>
            <Button className="flex-1" onClick={save}>
              Save to draft
            </Button>
          </div>
        </div>

        {/* MOVIEBOX MODAL FOR CURATED COLLECTION */}
        <MovieBoxSearchModal
          open={pickerOpen}
          onOpenChange={setPickerOpen}
          target="curated"
          selectOnly
          onSelect={(selected) => {
            const idStr = selected.subjectId || selected.detailPath;
            setItemTypes((prev) => ({
              ...prev,
              [idStr]: isMovieBoxTv(selected) ? "tv" : "movie",
            }));
            if (selected.detailPath) {
              setItemSlugs((prev) => ({
                ...prev,
                [idStr]: selected.detailPath,
              }));
            }
            setIdsInput((prev) => {
              const current = prev.trim();
              if (!current) return idStr;
              const ids = current.split(/[,\s]+/).filter(Boolean);
              if (ids.includes(idStr)) return current;
              return `${current}, ${idStr}`;
            });
            toast.success(`Added "${selected.title}" to collection`);
          }}
        />
      </SheetContent>
    </Sheet>
  );
}
