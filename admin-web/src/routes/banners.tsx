import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import {
  Eye,
  Pencil,
  Plus,
  Send,
  ExternalLink,
  Image as ImageIcon,
  Film,
  Tv,
  Sparkles,
  Link as LinkIcon,
  CheckCircle2,
  AlertCircle,
  Search,
  ArrowLeft,
} from "lucide-react";
import { toast } from "sonner";
import { ConfirmDelete, Empty, Field, OrderButtons, PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { move, mutate, uid, useAdmin } from "@/services/store";
import type { ContentType, HeroBanner } from "@/services/types";
import { pageHead } from "@/lib/head";
import { MovieBoxSearchModal } from "@/components/admin/MovieBoxSearchModal";
import { isMovieBoxTv } from "@/services/moviebox-service";
import { useBackHandler } from "@/lib/useBackHandler";

export const Route = createFileRoute("/banners")({
  head: pageHead("Hero Banners", "Add custom Telegram banners, custom poster URLs, and MovieBox titles to MaQi home carousel."),
  component: BannersPage,
});

function BannerPreview({ b }: { b: HeroBanner }) {
  const isCustomImage = Boolean(b.imageUrl?.trim());
  const isTelegram = b.type === "telegram" || b.clickUrl?.includes("t.me");

  return (
    <div className="relative aspect-[16/9] w-full overflow-hidden rounded-2xl border border-white/10 bg-neutral-950 shadow-2xl">
      {isCustomImage ? (
        <img
          src={b.imageUrl}
          alt={b.title || "Custom Banner"}
          className="absolute inset-0 h-full w-full object-cover"
          onError={(e) => {
            (e.target as HTMLImageElement).src =
              "https://images.unsplash.com/photo-1574375927938-d5a98e8ffe85?q=80&w=1200&auto=format&fit=crop";
          }}
        />
      ) : (
        <div className="absolute inset-0 flex flex-col items-center justify-center bg-gradient-to-br from-neutral-900 to-black text-neutral-500">
          <ImageIcon className="h-10 w-10 mb-2 opacity-50" />
          <span className="text-xs font-mono">
            MovieBox {b.subjectId || b.detailPath || b.tmdbId || "N/A"} Backdrop
          </span>
        </div>
      )}

      {/* GRADIENT OVERLAY */}
      <div className="absolute inset-0 bg-gradient-to-t from-black via-black/40 to-transparent" />

      {/* BANNER CONTENT */}
      <div className="absolute bottom-0 left-0 right-0 p-4 sm:p-5 space-y-1.5">
        <div className="flex items-center gap-2">
          {isTelegram ? (
            <span className="inline-flex items-center gap-1 rounded-full bg-[#0088cc] px-2.5 py-0.5 text-[10px] font-bold text-white shadow-md">
              <Send className="h-2.5 w-2.5" /> TELEGRAM BANNER
            </span>
          ) : b.type === "promo" ? (
            <span className="inline-flex items-center gap-1 rounded-full bg-red-600 px-2.5 py-0.5 text-[10px] font-bold text-white shadow-md">
              <Sparkles className="h-2.5 w-2.5" /> PROMO / CUSTOM
            </span>
          ) : (
            <Tag tone="primary">{b.type.toUpperCase()}</Tag>
          )}

          {b.clickUrl && (
            <span className="text-[10px] font-mono text-neutral-300 truncate max-w-[200px]">
              {b.clickUrl}
            </span>
          )}
        </div>

        <p className="font-display text-xl sm:text-2xl font-bold text-white leading-tight drop-shadow-md">
          {b.title || "Untitled Banner"}
        </p>

        {b.tagline && (
          <p className="text-xs sm:text-sm text-neutral-300 line-clamp-2 max-w-lg drop-shadow">
            {b.tagline}
          </p>
        )}
      </div>
    </div>
  );
}

function BannersPage() {
  const s = useAdmin();
  const [editing, setEditing] = useState<HeroBanner | null>(null);
  const [preview, setPreview] = useState<HeroBanner | null>(null);
  const [pickerOpen, setPickerOpen] = useState(false);

  const banners = s.draft?.banners || [];

  return (
    <>
      <PageHeader
        title="Banners"
        action={
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPickerOpen(true)}
              className="text-xs gap-1.5 border-primary/30 text-primary hover:bg-primary/10"
            >
              <Search className="h-3.5 w-3.5" /> Search MovieBox
            </Button>
            <Button
              onClick={() =>
                setEditing({
                  id: `banner_${uid()}`,
                  tmdbId: "",
                  title: "Join Our Telegram Channel",
                  type: "telegram",
                  tagline: "Get daily updates, direct streaming links and request movies!",
                  imageUrl: "",
                  clickUrl: "https://t.me/",
                  enabled: true,
                })
              }
              className="bg-[#0088cc] hover:bg-[#0077b5] text-white text-xs gap-1.5 font-semibold"
            >
              <Send className="h-3.5 w-3.5" />
              Add Promo
            </Button>
            <Button
              onClick={() =>
                setEditing({
                  id: `banner_${uid()}`,
                  tmdbId: "",
                  title: "",
                  type: "movie",
                  tagline: "",
                  imageUrl: "",
                  clickUrl: "",
                  enabled: true,
                })
              }
              className="text-xs gap-1.5"
            >
              <Plus className="h-3.5 w-3.5" /> Add Banner
            </Button>
          </div>
        }
      >
        Home carousel order and promos.
      </PageHeader>

      <Ready>
        {banners.length > 0 ? (
          <ul className="space-y-3">
            {banners.map((b, i, arr) => {
              const isTelegram = b.type === "telegram" || b.clickUrl?.includes("t.me");
              const refId = b.subjectId || b.detailPath || b.tmdbId;
              const isPromo = b.type === "promo" || isTelegram || Boolean(b.imageUrl && !refId);

              return (
                <li
                  key={b.id}
                  className="glass flex flex-col sm:flex-row sm:items-center gap-3 rounded-2xl p-3 border border-border/60 hover:border-border transition-colors"
                >
                  <div className="flex items-center gap-2 shrink-0">
                    <OrderButtons
                      index={i}
                      length={arr.length}
                      onMove={(d) => mutate("banners", (a) => move(a, i, d), "Reordered banner", b.title)}
                    />
                    <button
                      onClick={() => setPreview(b)}
                      className="relative h-16 w-28 shrink-0 overflow-hidden rounded-xl bg-neutral-900 border border-white/10 group"
                      aria-label={`Preview ${b.title}`}
                    >
                      {b.imageUrl ? (
                        <img
                          src={b.imageUrl}
                          alt={b.title}
                          className="h-full w-full object-cover group-hover:scale-105 transition-transform"
                          onError={(e) => {
                            (e.target as HTMLImageElement).src =
                              "https://images.unsplash.com/photo-1574375927938-d5a98e8ffe85?q=80&w=400&auto=format&fit=crop";
                          }}
                        />
                      ) : (
                        <div className="h-full w-full flex items-center justify-center text-muted-foreground font-mono text-[10px] px-1 truncate">
                          {b.subjectId ? `MB ${b.subjectId.slice(-6)}` : b.tmdbId ? `#${b.tmdbId}` : "Banner"}
                        </div>
                      )}
                      <div className="absolute inset-0 bg-black/30 group-hover:bg-transparent transition-colors flex items-center justify-center">
                        <Eye className="h-4 w-4 text-white opacity-0 group-hover:opacity-100 transition-opacity" />
                      </div>
                    </button>
                  </div>

                  <div className="min-w-0 flex-1 space-y-1">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="font-mono text-xs font-bold text-muted-foreground">#{i + 1}</span>
                      <p className="truncate text-sm font-bold text-foreground">{b.title}</p>
                      {isTelegram ? (
                        <span className="inline-flex items-center gap-1 rounded bg-[#0088cc]/20 border border-[#0088cc]/40 px-2 py-0.2 text-[10px] font-mono text-[#0088cc] font-semibold">
                          <Send className="h-2.5 w-2.5" /> Telegram
                        </span>
                      ) : isPromo ? (
                        <span className="inline-flex items-center gap-1 rounded bg-red-600/20 border border-red-500/30 px-2 py-0.2 text-[10px] font-mono text-red-400 font-semibold">
                          Custom Promo
                        </span>
                      ) : (
                        <span className="text-[10px] font-mono text-muted-foreground uppercase bg-secondary px-1.5 py-0.2 rounded">
                          {b.type} ({b.subjectId ? `MB ${b.subjectId}` : b.detailPath || `Legacy #${b.tmdbId}`})
                        </span>
                      )}
                    </div>

                    {b.tagline && (
                      <p className="truncate text-xs text-muted-foreground">{b.tagline}</p>
                    )}

                    <div className="flex flex-wrap items-center gap-3 text-[11px] font-mono text-muted-foreground">
                      {b.imageUrl && (
                        <span className="truncate max-w-xs text-neutral-400 flex items-center gap-1">
                          <ImageIcon className="h-3 w-3 text-emerald-400 shrink-0" />
                          <span className="truncate">{b.imageUrl}</span>
                        </span>
                      )}
                      {b.clickUrl && (
                        <a
                          href={b.clickUrl}
                          target="_blank"
                          rel="noreferrer"
                          className="text-[#0088cc] hover:underline flex items-center gap-1 shrink-0"
                        >
                          <LinkIcon className="h-3 w-3" />
                          {b.clickUrl}
                        </a>
                      )}
                    </div>
                  </div>

                  <div className="flex items-center justify-between sm:justify-end gap-3 pt-2 sm:pt-0 border-t sm:border-t-0 border-border/40 shrink-0">
                    <label className="flex items-center gap-2 cursor-pointer text-xs">
                      <Switch
                        checked={b.enabled}
                        aria-label="Enabled"
                        onCheckedChange={(v) =>
                          mutate(
                            "banners",
                            (a) => a.map((x) => (x.id === b.id ? { ...x, enabled: v } : x)),
                            v ? "Enabled banner" : "Disabled banner",
                            b.title
                          )
                        }
                      />
                      <span className={b.enabled ? "text-emerald-400 font-medium" : "text-muted-foreground"}>
                        {b.enabled ? "Active" : "Disabled"}
                      </span>
                    </label>

                    <div className="flex items-center gap-1">
                      <Button
                        variant="ghost"
                        size="icon"
                        className="h-8 w-8 text-neutral-300 hover:text-white"
                        aria-label="Edit"
                        onClick={() => setEditing(b)}
                      >
                        <Pencil className="h-4 w-4" />
                      </Button>
                      <ConfirmDelete
                        what={b.title}
                        onConfirm={() =>
                          mutate("banners", (a) => a.filter((x) => x.id !== b.id), "Removed banner", b.title)
                        }
                      />
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        ) : (
          <Empty>
            <div className="space-y-3 text-center py-6">
              <p className="text-sm text-muted-foreground">No hero banners currently active.</p>
              <div className="flex items-center justify-center gap-2">
                <Button
                  size="sm"
                  onClick={() =>
                    setEditing({
                      id: `banner_${uid()}`,
                      tmdbId: "",
                      title: "Join Our Telegram Channel",
                      type: "telegram",
                      tagline: "Get daily updates, direct streaming links and request movies!",
                      imageUrl: "",
                      clickUrl: "https://t.me/",
                      enabled: true,
                    })
                  }
                  className="bg-[#0088cc] hover:bg-[#0077b5] text-white text-xs gap-1.5"
                >
                  <Send className="h-3.5 w-3.5" />
                  Add Telegram Banner
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() =>
                    setEditing({
                      id: `banner_${uid()}`,
                      tmdbId: "",
                      title: "",
                      type: "movie",
                      tagline: "",
                      imageUrl: "",
                      clickUrl: "",
                      enabled: true,
                    })
                  }
                  className="text-xs gap-1.5"
                >
                  <Plus className="h-3.5 w-3.5" /> Add Movie/TV Banner
                </Button>
              </div>
            </div>
          </Empty>
        )}
      </Ready>

      {editing && <BannerEditor key={editing.id} item={editing} onClose={() => setEditing(null)} />}

      {/* FULL BANNER PREVIEW MODAL */}
      <Sheet open={!!preview} onOpenChange={(o) => !o && setPreview(null)}>
        <SheetContent side="bottom" className="mx-auto max-w-2xl rounded-t-2xl bg-neutral-950 border border-white/10 p-6">
          <SheetHeader className="text-left pb-4">
            <SheetTitle className="text-base font-bold">Banner Live Preview</SheetTitle>
            <SheetDescription className="text-xs text-muted-foreground">
              Exact approximation of how this hero banner renders on Android phone screens.
            </SheetDescription>
          </SheetHeader>
          <div className="pb-4">{preview && <BannerPreview b={preview} />}</div>
        </SheetContent>
      </Sheet>

      {/* MOVIEBOX LIVE SEARCH MODAL */}
      <MovieBoxSearchModal
        open={pickerOpen}
        onOpenChange={setPickerOpen}
        target="banner"
        selectOnly
        onSelect={(item) => {
          const isTv = isMovieBoxTv(item);
          setEditing({
            id: `banner_${uid()}`,
            tmdbId: "",
            subjectId: item.subjectId,
            detailPath: item.detailPath,
            title: item.title,
            type: item.genre.toLowerCase().includes("anim")
              ? "anime"
              : isTv
              ? "series"
              : "movie",
            tagline: item.description ? item.description.slice(0, 140) : "",
            imageUrl: item.backdropUrl || item.posterUrl,
            clickUrl: "",
            enabled: true,
          });
        }}
      />
    </>
  );
}

function BannerEditor({ item, onClose }: { item: HeroBanner; onClose: () => void }) {
  const list = useAdmin().draft?.banners || [];
  const [f, setF] = useState<HeroBanner>(item);
  const [pickerOpen, setPickerOpen] = useState(false);
  const hasTitleRef = Boolean(item.subjectId || item.detailPath || item.tmdbId);
  const [bannerMode, setBannerMode] = useState<"telegram" | "moviebox">(
    item.type === "telegram" || item.clickUrl?.includes("t.me") || (!hasTitleRef && Boolean(item.imageUrl))
      ? "telegram"
      : "moviebox"
  );
  const isNew = !list.some((x) => x.id === item.id);

  useBackHandler(true, onClose, "banner_editor");

  function save(): void {
    if (!f.title.trim()) {
      toast.error("Banner title is required.");
      return;
    }

    if (bannerMode === "telegram") {
      if (!f.imageUrl?.trim()) {
        toast.error("Please enter a custom Poster Image URL.");
        return;
      }
      if (!f.clickUrl?.trim()) {
        toast.error("Please enter a Telegram / Action URL (e.g. https://t.me/yourchannel).");
        return;
      }
    } else {
      if (!f.subjectId?.trim() && !f.detailPath?.trim() && !f.tmdbId.trim()) {
        toast.error("MovieBox Subject ID or Slug is required.");
        return;
      }
    }

    const cleanBanner: HeroBanner = {
      ...f,
      id: f.id || `banner_${uid()}`,
      tmdbId: bannerMode === "telegram" ? "" : f.tmdbId.trim(),
      subjectId: bannerMode === "telegram" ? "" : f.subjectId?.trim() || "",
      detailPath: bannerMode === "telegram" ? "" : f.detailPath?.trim() || "",
      title: f.title.trim().slice(0, 120),
      tagline: f.tagline.trim().slice(0, 200),
      type: bannerMode === "telegram" ? "telegram" : f.type,
      imageUrl: f.imageUrl?.trim() || "",
      clickUrl: f.clickUrl?.trim() || "",
      enabled: f.enabled,
    };

    mutate(
      "banners",
      (a) => (isNew ? [...a, cleanBanner] : a.map((x) => (x.id === cleanBanner.id ? cleanBanner : x))),
      isNew ? "Added banner" : "Edited banner",
      cleanBanner.title
    );

    toast.success("Banner saved to draft. Publish to push to Android app.");
    onClose();
  }

  return (
    <Sheet open onOpenChange={(o) => !o && onClose()}>
      <SheetContent side="bottom" className="mx-auto max-h-[94vh] max-w-xl overflow-y-auto rounded-t-3xl bg-neutral-950 border border-white/10 p-6">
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
              <SheetTitle className="text-base sm:text-lg font-bold">
                {isNew ? "Create New Banner" : "Edit Hero Banner"}
              </SheetTitle>
              <SheetDescription className="text-xs text-muted-foreground">
                Configure Telegram banners or MovieBox titles for home carousel.
              </SheetDescription>
            </div>
          </div>
        </SheetHeader>

        <div className="space-y-4 pt-4">
          {/* BANNER MODE SWITCHER */}
          <div className="grid grid-cols-2 gap-2 p-1 rounded-xl bg-secondary border border-border">
            <button
              type="button"
              onClick={() => {
                setBannerMode("telegram");
                setF({
                  ...f,
                  type: "telegram",
                  title: f.title || "Join Our Telegram Channel",
                  tagline: f.tagline || "Get daily updates, direct streaming links and request movies!",
                  clickUrl: f.clickUrl || "https://t.me/",
                });
              }}
              className={`flex items-center justify-center gap-1.5 py-2 px-3 rounded-lg text-xs font-semibold transition-all ${
                bannerMode === "telegram"
                  ? "bg-[#0088cc] text-white shadow-lg"
                  : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <Send className="h-3.5 w-3.5" />
              Telegram / Custom Poster
            </button>

            <button
              type="button"
              onClick={() => {
                setBannerMode("moviebox");
                setF({
                  ...f,
                  type: f.type === "telegram" || f.type === "promo" ? "movie" : f.type,
                  title: f.title === "Join Our Telegram Channel" ? "" : f.title,
                });
              }}
              className={`flex items-center justify-center gap-1.5 py-2 px-3 rounded-lg text-xs font-semibold transition-all ${
                bannerMode === "moviebox"
                  ? "bg-primary text-white shadow-lg"
                  : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <Film className="h-3.5 w-3.5" />
              MovieBox Title
            </button>
          </div>

          {/* CUSTOM POSTER LINK INPUT (ONLY FOR TELEGRAM / CUSTOM BANNERS) */}
          {bannerMode === "telegram" && (
            <div className="space-y-1.5 text-left">
              <label className="text-[11px] font-semibold text-neutral-300 flex items-center gap-1.5">
                <ImageIcon className="h-3.5 w-3.5 text-emerald-400" />
                Custom Poster Image URL *
              </label>
              <Input
                type="url"
                placeholder="https://example.com/poster.jpg or https://i.ibb.co/..."
                value={f.imageUrl || ""}
                onChange={(e) => setF({ ...f, imageUrl: e.target.value })}
                className="h-10 text-xs font-mono bg-neutral-900 border-white/10"
                required
              />
              <p className="text-[10px] text-muted-foreground">
                Direct link of your custom image (JPG, PNG, WebP). It will display as the hero banner image.
              </p>
            </div>
          )}

          {/* TELEGRAM OR ACTION URL */}
          {bannerMode === "telegram" && (
            <div className="space-y-1.5 text-left">
              <label className="text-[11px] font-semibold text-[#0088cc] flex items-center gap-1.5">
                <Send className="h-3.5 w-3.5" />
                Telegram Channel / Click URL *
              </label>
              <Input
                type="url"
                placeholder="https://t.me/your_channel_name"
                value={f.clickUrl || ""}
                onChange={(e) => setF({ ...f, clickUrl: e.target.value })}
                className="h-10 text-xs font-mono bg-neutral-900 border-[#0088cc]/30 text-white"
                required
              />
              <p className="text-[10px] text-muted-foreground">
                When a user taps this banner in the app, this link will open immediately in the Telegram app / browser.
              </p>
            </div>
          )}

          {/* MOVIEBOX SUBJECT ID & SLUG */}
          {bannerMode === "moviebox" && (
            <div className="space-y-3">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="space-y-1.5 text-left">
                  <div className="flex items-center justify-between">
                    <label className="text-[11px] font-semibold text-neutral-300">MovieBox Subject ID *</label>
                    <button
                      type="button"
                      onClick={() => setPickerOpen(true)}
                      className="inline-flex items-center gap-1 text-[11px] font-medium text-primary hover:underline cursor-pointer"
                    >
                      <Search className="h-3 w-3" /> Search MovieBox
                    </button>
                  </div>
                  <Input
                    className="h-10 text-xs font-mono bg-neutral-900 border-white/10"
                    placeholder="e.g. 3031523986904970440"
                    value={f.subjectId || ""}
                    onChange={(e) => setF({ ...f, subjectId: e.target.value })}
                    required
                  />
                </div>

                <div className="space-y-1.5 text-left">
                  <label className="text-[11px] font-semibold text-neutral-300">Content Type</label>
                  <Select
                    value={f.type === "telegram" || f.type === "promo" ? "movie" : f.type}
                    onValueChange={(v) => setF({ ...f, type: v as ContentType })}
                  >
                    <SelectTrigger className="h-10 text-xs bg-neutral-900 border-white/10">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="movie">Movie</SelectItem>
                      <SelectItem value="series">Web Series</SelectItem>
                      <SelectItem value="anime">Anime</SelectItem>
                    </SelectContent>
                  </Select>
                </div>
              </div>

              <div className="space-y-1.5 text-left">
                <label className="text-[11px] font-semibold text-neutral-300">Detail Path / Slug (Recommended)</label>
                <Input
                  className="h-10 text-xs font-mono bg-neutral-900 border-white/10"
                  placeholder="e.g. pushpa-2-the-rule-hindi-..."
                  value={f.detailPath || ""}
                  onChange={(e) => setF({ ...f, detailPath: e.target.value })}
                />
              </div>

              <div className="space-y-1.5 text-left">
                <label className="text-[11px] font-semibold text-neutral-300">Backdrop Image URL (Auto-filled from MovieBox)</label>
                <Input
                  type="url"
                  className="h-10 text-xs font-mono bg-neutral-900 border-white/10"
                  placeholder="https://..."
                  value={f.imageUrl || ""}
                  onChange={(e) => setF({ ...f, imageUrl: e.target.value })}
                />
              </div>
            </div>
          )}

          {/* TITLE & TAGLINE */}
          <div className="space-y-1.5 text-left">
            <label className="text-[11px] font-semibold text-neutral-300">Banner Title *</label>
            <Input
              value={f.title}
              onChange={(e) => setF({ ...f, title: e.target.value })}
              placeholder={bannerMode === "telegram" ? "Join Our Telegram Channel" : "Title of the movie/show"}
              className="h-10 text-xs bg-neutral-900 border-white/10"
              required
            />
          </div>

          {/* TAGLINE / DESCRIPTION (ONLY FOR TELEGRAM MODE) */}
          {bannerMode === "telegram" && (
            <div className="space-y-1.5 text-left">
              <label className="text-[11px] font-semibold text-neutral-300">Tagline / Description</label>
              <Input
                value={f.tagline}
                onChange={(e) => setF({ ...f, tagline: e.target.value })}
                placeholder="Subtitle or catchphrase"
                className="h-10 text-xs bg-neutral-900 border-white/10"
              />
            </div>
          )}

          {/* ENABLED SWITCH */}
          <div className="flex items-center justify-between p-3 rounded-xl bg-secondary/40 border border-border/40">
            <div>
              <span className="text-xs font-semibold block text-foreground">Active in Carousel</span>
              <span className="text-[10px] text-muted-foreground">Deliver this banner to user devices</span>
            </div>
            <Switch checked={f.enabled} onCheckedChange={(v) => setF({ ...f, enabled: v })} />
          </div>

          {/* LIVE IMAGE PREVIEW BOX */}
          <div className="space-y-2 pt-2 text-left">
            <span className="text-[11px] font-mono text-muted-foreground uppercase flex items-center gap-1.5">
              <Eye className="h-3 w-3" /> Live Preview
            </span>
            <BannerPreview b={f} />
          </div>

          {/* ACTION BUTTONS */}
          <div className="flex items-center gap-2 pt-3">
            <Button type="button" variant="ghost" className="flex-1 text-xs" onClick={onClose}>
              Cancel
            </Button>
            <Button
              type="button"
              className={`flex-1 text-xs font-semibold text-white ${
                bannerMode === "telegram" ? "bg-[#0088cc] hover:bg-[#0077b5]" : "bg-red-600 hover:bg-red-700"
              }`}
              onClick={save}
            >
              Save to Draft
            </Button>
          </div>
        </div>

        {/* MOVIEBOX PICKER SUB-MODAL */}
        <MovieBoxSearchModal
          open={pickerOpen}
          onOpenChange={setPickerOpen}
          target="banner"
          selectOnly
          onSelect={(selected) => {
            const isTv = isMovieBoxTv(selected);
            setF((prev) => ({
              ...prev,
              tmdbId: "",
              subjectId: selected.subjectId,
              detailPath: selected.detailPath,
              title: selected.title,
              tagline: selected.description ? selected.description.slice(0, 140) : prev.tagline,
              type: selected.genre.toLowerCase().includes("anim")
                ? "anime"
                : isTv
                ? "series"
                : "movie",
              imageUrl: selected.backdropUrl || selected.posterUrl || prev.imageUrl,
            }));
            setPickerOpen(false);
          }}
        />
      </SheetContent>
    </Sheet>
  );
}
