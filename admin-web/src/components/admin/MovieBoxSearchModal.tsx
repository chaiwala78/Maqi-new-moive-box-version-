import { useState, useEffect, useRef } from "react";
import {
  Search,
  Copy,
  Film,
  Star,
  Check,
  GalleryHorizontal,
  FolderPlus,
  Loader2,
  ArrowLeft,
  X,
  Flame,
  Send,
} from "lucide-react";
import { toast } from "sonner";
import { Dialog, DialogContent } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  MOVIEBOX_CATEGORIES,
  fetchMovieBoxCatalog,
  searchMovieBox,
  isMovieBoxTv,
  movieBoxTypeLabel,
  type MovieBoxCategory,
  type MovieBoxItem,
} from "@/services/moviebox-service";
import { mutate, uid, useAdmin } from "@/services/store";
import type { HeroBanner } from "@/services/types";
import { useBackHandler } from "@/lib/useBackHandler";
import { TelegramPostModal } from "@/components/admin/TelegramPostModal";

interface MovieBoxSearchModalProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  target?: "banner" | "curated" | "any";
  onSelect?: (item: MovieBoxItem) => void;
  selectOnly?: boolean;
  defaultQuery?: string;
}

export function MovieBoxSearchModal({
  open,
  onOpenChange,
  onSelect,
  selectOnly = false,
  defaultQuery = "",
}: MovieBoxSearchModalProps) {
  const adminState = useAdmin();
  const [query, setQuery] = useState(defaultQuery);
  const [category, setCategory] = useState<MovieBoxCategory>("trending");
  const [results, setResults] = useState<MovieBoxItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [selectedCollectionId, setSelectedCollectionId] = useState<string>("");
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const reqSeqRef = useRef(0);
  const debounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const [telegramItem, setTelegramItem] = useState<MovieBoxItem | null>(null);
  const [telegramOpen, setTelegramOpen] = useState(false);

  useBackHandler(open, () => onOpenChange(false), "moviebox_search_modal");

  useEffect(() => {
    if (open) {
      if (defaultQuery) {
        setQuery(defaultQuery);
        void handleSearch(defaultQuery);
      } else {
        void loadCategory(category);
      }
    }
    return () => {
      if (debounceRef.current) clearTimeout(debounceRef.current);
    };
  }, [open, defaultQuery]);

  async function loadCategory(cat: MovieBoxCategory) {
    const seq = ++reqSeqRef.current;
    setLoading(true);
    try {
      const items = await fetchMovieBoxCatalog(cat, 1, 24);
      if (seq === reqSeqRef.current) setResults(items);
    } catch (err: any) {
      if (seq === reqSeqRef.current) {
        toast.error(`MovieBox load failed: ${err?.message || "Unavailable"}`);
      }
    } finally {
      if (seq === reqSeqRef.current) setLoading(false);
    }
  }

  async function handleSearch(q: string) {
    if (!q.trim()) {
      void loadCategory(category);
      return;
    }
    const seq = ++reqSeqRef.current;
    setLoading(true);
    try {
      const items = await searchMovieBox(q, 1);
      if (seq === reqSeqRef.current) setResults(items);
    } catch (err: any) {
      if (seq === reqSeqRef.current) {
        toast.error(`MovieBox search failed: ${err?.message || "Unavailable"}`);
      }
    } finally {
      if (seq === reqSeqRef.current) setLoading(false);
    }
  }

  function handleAddToBanners(item: MovieBoxItem) {
    if (selectOnly && onSelect) {
      onSelect(item);
      onOpenChange(false);
      return;
    }
    const isTv = isMovieBoxTv(item);
    const banner: HeroBanner = {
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
      tagline: item.description
        ? item.description.slice(0, 140)
        : "Now streaming on MaQi",
      imageUrl: item.backdropUrl || item.posterUrl,
      clickUrl: "",
      enabled: true,
    };

    mutate("banners", (prev) => [banner, ...prev], "Added MovieBox Banner", item.title);
    toast.success(`'${item.title}' added to Hero Banners`);
    onSelect?.(item);
    onOpenChange(false);
  }

  function handleAddToCurated(item: MovieBoxItem, collectionId?: string) {
    if (selectOnly && onSelect) {
      onSelect(item);
      return;
    }
    const collections = adminState.draft?.curated || [];
    if (collections.length === 0) {
      toast.error("No collections found. Create one in Sections first.");
      return;
    }

    const targetCol = collectionId
      ? collections.find((c) => c.id === collectionId)
      : collections[0];
    if (!targetCol) {
      toast.error("Select a valid collection.");
      return;
    }

    const idStr = item.subjectId || item.detailPath;
    if (targetCol.tmdbIds.includes(idStr)) {
      toast.info(`'${item.title}' is already in '${targetCol.name}'.`);
      return;
    }

    mutate(
      "curated",
      (prev) =>
        prev.map((c) =>
          c.id === targetCol.id
            ? {
                ...c,
                tmdbIds: [idStr, ...c.tmdbIds],
                itemTypes: {
                  ...(c.itemTypes || {}),
                  [idStr]: isMovieBoxTv(item) ? "tv" : "movie",
                },
                itemSlugs: {
                  ...(c.itemSlugs || {}),
                  ...(item.detailPath ? { [idStr]: item.detailPath } : {}),
                },
              }
            : c
        ),
      "Added MovieBox title to Collection",
      item.title
    );

    toast.success(`Added '${item.title}' to '${targetCol.name}'`);
    onSelect?.(item);
  }

  function copyId(id: string) {
    navigator.clipboard?.writeText(id);
    setCopiedId(id);
    toast.success(`Copied Subject ID ${id}`);
    setTimeout(() => setCopiedId(null), 2000);
  }

  const collections = adminState.draft?.curated || [];

  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="fixed inset-0 sm:inset-auto sm:top-1/2 sm:left-1/2 sm:-translate-x-1/2 sm:-translate-y-1/2 w-full h-full sm:h-[90vh] sm:max-w-2xl sm:rounded-3xl border-0 sm:border border-white/10 bg-[#0B0E14] text-foreground p-0 flex flex-col overflow-hidden shadow-2xl">
          <div className="p-3.5 sm:p-4 border-b border-white/5 bg-[#12161f] flex items-center justify-between shrink-0">
            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={() => onOpenChange(false)}
                aria-label="Back"
                className="flex h-10 w-10 items-center justify-center rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 transition active:scale-95 cursor-pointer"
              >
                <ArrowLeft className="h-5 w-5" />
              </button>
              <div>
                <h2 className="text-sm sm:text-base font-bold text-white flex items-center gap-2">
                  MovieBox Search
                  <span className="text-[9px] font-mono font-medium px-2 py-0.5 rounded-full bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                    HMAC Edge
                  </span>
                </h2>
                <p className="text-[11px] text-neutral-400">
                  Import live titles into Banners, Shelves, or Telegram
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={() => onOpenChange(false)}
              aria-label="Close"
              className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-400 hover:text-white hover:bg-white/5 transition"
            >
              <X className="h-5 w-5" />
            </button>
          </div>

          <div className="p-3 sm:p-4 pb-2 space-y-2.5 bg-[#0B0E14] border-b border-white/5 shrink-0">
            <div className="relative">
              <Search className="h-4 w-4 text-muted-foreground absolute left-3.5 top-3" />
              <Input
                type="text"
                placeholder="Search MovieBox (e.g. Pushpa 2, Solo Leveling, Stranger Things)..."
                value={query}
                onChange={(e) => {
                  const next = e.target.value;
                  setQuery(next);
                  if (debounceRef.current) clearTimeout(debounceRef.current);
                  debounceRef.current = setTimeout(() => {
                    void handleSearch(next);
                  }, 300);
                }}
                className="h-10 pl-10 pr-16 text-xs bg-neutral-900 border-white/10 text-white placeholder:text-neutral-500 rounded-xl font-sans"
              />
              <div className="absolute right-2 top-2 flex items-center gap-1">
                {query && (
                  <button
                    type="button"
                    onClick={() => {
                      setQuery("");
                      void loadCategory(category);
                    }}
                    className="h-6 w-6 rounded-md flex items-center justify-center text-neutral-400 hover:text-white hover:bg-white/10"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                )}
                {loading && <Loader2 className="h-4 w-4 text-primary animate-spin" />}
              </div>
            </div>

            <div className="flex items-center justify-between gap-2 overflow-x-auto no-scrollbar pb-0.5">
              <div className="flex items-center gap-1.5 shrink-0">
                {MOVIEBOX_CATEGORIES.map((cat) => (
                  <button
                    key={cat.id}
                    type="button"
                    onClick={() => {
                      setCategory(cat.id);
                      setQuery("");
                      void loadCategory(cat.id);
                    }}
                    className={`px-2.5 py-1.5 rounded-lg text-xs font-semibold transition cursor-pointer border flex items-center gap-1 ${
                      !query && category === cat.id
                        ? "bg-primary text-white border-primary shadow-sm"
                        : "bg-neutral-900 text-muted-foreground border-white/5 hover:text-foreground"
                    }`}
                  >
                    {cat.id === "trending" && <Flame className="h-3 w-3" />}
                    {cat.label}
                  </button>
                ))}
              </div>

              {collections.length > 0 && !selectOnly && (
                <div className="flex items-center gap-1 text-xs shrink-0 bg-neutral-900 border border-white/10 rounded-xl px-2 py-1">
                  <span className="text-[10px] text-muted-foreground">Shelf:</span>
                  <select
                    value={selectedCollectionId || collections[0]?.id}
                    onChange={(e) => setSelectedCollectionId(e.target.value)}
                    className="bg-transparent text-xs text-white focus:outline-none cursor-pointer max-w-[130px] truncate"
                  >
                    {collections.map((c) => (
                      <option key={c.id} value={c.id} className="bg-neutral-900">
                        {c.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>
          </div>

          <div className="flex-1 overflow-y-auto p-3 sm:p-4 space-y-3 overscroll-contain">
            {loading && results.length === 0 ? (
              <div className="py-20 text-center text-xs text-muted-foreground flex flex-col items-center justify-center gap-2">
                <Loader2 className="h-7 w-7 text-primary animate-spin" />
                <span className="font-medium">Fetching MovieBox catalog...</span>
              </div>
            ) : results.length === 0 ? (
              <div className="py-20 text-center text-xs text-muted-foreground border border-dashed border-white/10 rounded-2xl p-6">
                No MovieBox titles found{query ? ` for "${query}"` : ""}.
              </div>
            ) : (
              results.map((item) => {
                const year = item.releaseDate.slice(0, 4);
                const idKey = item.subjectId || item.detailPath;

                return (
                  <div
                    key={idKey}
                    className="p-3 rounded-2xl border border-white/5 bg-[#12161f] hover:border-white/10 transition-all flex flex-col gap-3 shadow-md"
                  >
                    <div className="flex items-start gap-3">
                      <div className="h-24 w-16 sm:h-28 sm:w-20 rounded-xl overflow-hidden bg-neutral-950 shrink-0 border border-white/10 shadow-sm relative">
                        {item.posterUrl ? (
                          <img
                            src={item.posterUrl}
                            alt={item.title}
                            className="h-full w-full object-cover"
                            loading="lazy"
                          />
                        ) : (
                          <div className="h-full w-full flex items-center justify-center text-neutral-600">
                            <Film className="h-6 w-6" />
                          </div>
                        )}
                        <span className="absolute bottom-1 right-1 text-[9px] font-mono px-1 rounded bg-black/70 text-neutral-300">
                          {movieBoxTypeLabel(item)}
                        </span>
                      </div>

                      <div className="min-w-0 flex-1 space-y-1">
                        <div className="flex items-center gap-1.5 flex-wrap">
                          <h3 className="font-bold text-sm text-white truncate max-w-[200px] sm:max-w-sm">
                            {item.title}
                          </h3>
                          {year && (
                            <span className="text-xs font-mono text-neutral-400">({year})</span>
                          )}
                        </div>

                        <div className="flex items-center gap-2 pt-0.5 flex-wrap">
                          {item.rating > 0 && (
                            <span className="inline-flex items-center gap-1 text-[11px] font-bold text-amber-400 bg-amber-500/10 px-1.5 py-0.5 rounded border border-amber-500/20">
                              <Star className="h-2.5 w-2.5 fill-amber-400" />
                              {item.rating.toFixed(1)}
                            </span>
                          )}

                          <button
                            type="button"
                            onClick={() => copyId(idKey)}
                            className="inline-flex items-center gap-1 font-mono text-[10px] text-neutral-400 bg-white/5 hover:bg-white/10 px-1.5 py-0.5 rounded border border-white/5 transition max-w-[180px]"
                            title="Copy MovieBox Subject ID"
                          >
                            <span className="truncate">{idKey}</span>
                            {copiedId === idKey ? (
                              <Check className="h-2.5 w-2.5 shrink-0 text-emerald-400" />
                            ) : (
                              <Copy className="h-2.5 w-2.5 shrink-0" />
                            )}
                          </button>

                          {item.genre && (
                            <span className="text-[10px] text-neutral-400 truncate max-w-[160px]">
                              {item.genre}
                            </span>
                          )}
                        </div>

                        <p className="text-[11px] text-neutral-400 line-clamp-2 leading-relaxed pt-0.5">
                          {item.description || item.detailPath || "MovieBox catalog entry."}
                        </p>
                      </div>
                    </div>

                    <div className="grid grid-cols-3 gap-1.5 pt-1 border-t border-white/5">
                      <Button
                        type="button"
                        size="sm"
                        onClick={() => handleAddToBanners(item)}
                        className="h-9 text-[11px] font-semibold bg-red-600 hover:bg-red-500 text-white rounded-xl gap-1 shadow-sm active:scale-95 transition cursor-pointer"
                      >
                        <GalleryHorizontal className="h-3 w-3" />
                        To Banner
                      </Button>

                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        onClick={() => handleAddToCurated(item, selectedCollectionId)}
                        className="h-9 text-[11px] font-semibold bg-neutral-800 hover:bg-neutral-700 text-neutral-200 border border-white/5 rounded-xl gap-1 active:scale-95 transition cursor-pointer"
                      >
                        <FolderPlus className="h-3 w-3 text-amber-400" />
                        To Shelf
                      </Button>

                      <Button
                        type="button"
                        size="sm"
                        onClick={() => {
                          setTelegramItem(item);
                          setTelegramOpen(true);
                        }}
                        className="h-9 text-[11px] font-semibold bg-sky-600 hover:bg-sky-500 text-white rounded-xl gap-1 shadow-sm active:scale-95 transition cursor-pointer"
                      >
                        <Send className="h-3 w-3" />
                        Telegram
                      </Button>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </DialogContent>
      </Dialog>

      <TelegramPostModal
        open={telegramOpen}
        onClose={() => setTelegramOpen(false)}
        initialItem={telegramItem}
      />
    </>
  );
}
