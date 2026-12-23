import { createFileRoute } from "@tanstack/react-router";
import { useState, useEffect, useRef } from "react";
import {
  Search,
  Film,
  Star,
  Plus,
  Copy,
  ExternalLink,
  Sparkles,
  Layers,
  Flame,
  Send,
  Loader2,
} from "lucide-react";
import { PageHeader, Ready, Tag } from "@/components/admin/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { pageHead } from "@/lib/head";
import { toast } from "sonner";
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
import { TelegramPostModal } from "@/components/admin/TelegramPostModal";

export const Route = createFileRoute("/tools")({
  head: pageHead(
    "MovieBox & Telegram",
    "Browse and import live MovieBox titles via the HMAC-gated edge worker."
  ),
  component: MovieBoxToolsPage,
});

function MovieBoxToolsPage() {
  const adminState = useAdmin();
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState<MovieBoxCategory>("trending");
  const [results, setResults] = useState<MovieBoxItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [selectedCollectionId, setSelectedCollectionId] = useState("");
  const [telegramModalOpen, setTelegramModalOpen] = useState(false);
  const [selectedForTelegram, setSelectedForTelegram] = useState<MovieBoxItem | null>(null);
  const reqSeqRef = useRef(0);

  const curatedCollections = adminState.draft?.curated || [];

  useEffect(() => {
    void loadCategory("trending");
  }, []);

  useEffect(() => {
    if (curatedCollections.length > 0 && !selectedCollectionId) {
      setSelectedCollectionId(curatedCollections[0]!.id);
    }
  }, [curatedCollections, selectedCollectionId]);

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

  function handleAddBanner(item: MovieBoxItem) {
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
      tagline: item.description ? item.description.slice(0, 140) : "Now streaming on MaQi",
      imageUrl: item.backdropUrl || item.posterUrl,
      clickUrl: "",
      enabled: true,
    };

    mutate("banners", (prev) => [banner, ...prev], "Added MovieBox Banner", item.title);
    toast.success(`'${item.title}' added to Hero Banners`);
  }

  function handleAddToCurated(item: MovieBoxItem) {
    if (curatedCollections.length === 0) {
      toast.error("No curated collections exist. Create one in Sections first.");
      return;
    }
    const targetCol =
      curatedCollections.find((c) => c.id === selectedCollectionId) || curatedCollections[0]!;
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
    toast.success(`'${item.title}' added to '${targetCol.name}'`);
  }

  return (
    <>
      <PageHeader
        title="MovieBox & Telegram"
        action={
          <Button
            size="sm"
            onClick={() => {
              setSelectedForTelegram(results[0] || null);
              setTelegramModalOpen(true);
            }}
            className="text-xs gap-1.5 bg-sky-600 hover:bg-sky-500 text-white font-semibold cursor-pointer"
          >
            <Send className="h-3.5 w-3.5" />
            Telegram Post
          </Button>
        }
      >
        Live MovieBox catalog via HMAC edge worker.
      </PageHeader>

      <Ready>
        <div className="space-y-6 pb-20">
          <div className="glass rounded-2xl p-4 border border-border/60 space-y-3">
            <form
              onSubmit={(e) => {
                e.preventDefault();
                void handleSearch(query);
              }}
              className="flex gap-2"
            >
              <div className="relative flex-1">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted-foreground" />
                <Input
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  placeholder="Search MovieBox movies, series, anime, K-drama..."
                  className="pl-9 h-10 text-xs bg-neutral-900 border-white/10"
                />
              </div>
              <Button type="submit" disabled={loading} className="h-10 text-xs px-4 font-semibold gap-1.5">
                {loading ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Search className="h-3.5 w-3.5" />}
                Search
              </Button>
            </form>

            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-1 border-t border-border/40">
              <div className="flex items-center gap-1.5 overflow-x-auto no-scrollbar pb-0.5">
                {MOVIEBOX_CATEGORIES.map((cat) => (
                  <button
                    key={cat.id}
                    type="button"
                    onClick={() => {
                      setCategory(cat.id);
                      setQuery("");
                      void loadCategory(cat.id);
                    }}
                    className={`py-1.5 px-3 rounded-lg text-xs font-medium transition-all shrink-0 flex items-center gap-1 cursor-pointer ${
                      !query && category === cat.id
                        ? "bg-primary text-white"
                        : "bg-neutral-900/70 text-muted-foreground hover:text-foreground"
                    }`}
                  >
                    {cat.id === "trending" && <Flame className="h-3 w-3" />}
                    {cat.label}
                  </button>
                ))}
              </div>

              {curatedCollections.length > 0 && (
                <div className="flex items-center gap-2 shrink-0">
                  <span className="text-[11px] text-muted-foreground flex items-center gap-1">
                    <Layers className="h-3 w-3 text-primary" /> Shelf:
                  </span>
                  <select
                    value={selectedCollectionId}
                    onChange={(e) => setSelectedCollectionId(e.target.value)}
                    className="h-8 text-xs font-mono bg-neutral-900 border border-white/10 rounded-md px-2 text-foreground max-w-[180px]"
                  >
                    {curatedCollections.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>
          </div>

          {loading ? (
            <div className="py-20 text-center space-y-3">
              <div className="h-10 w-10 mx-auto rounded-full border-2 border-primary border-t-transparent animate-spin" />
              <p className="text-xs text-muted-foreground font-mono">Loading MovieBox catalog...</p>
            </div>
          ) : results.length > 0 ? (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
              {results.map((item) => {
                const year = item.releaseDate.slice(0, 4);
                const idKey = item.subjectId || item.detailPath;
                const img = item.backdropUrl || item.posterUrl;

                return (
                  <div
                    key={idKey}
                    className="glass rounded-2xl overflow-hidden border border-border/60 hover:border-border transition-all flex flex-col group"
                  >
                    <div className="relative aspect-[16/9] w-full bg-neutral-900 overflow-hidden">
                      {img ? (
                        <img
                          src={img}
                          alt={item.title}
                          className="h-full w-full object-cover group-hover:scale-105 transition-transform duration-300"
                          loading="lazy"
                        />
                      ) : (
                        <div className="h-full w-full flex items-center justify-center text-muted-foreground">
                          <Film className="h-8 w-8 opacity-40" />
                        </div>
                      )}

                      <div className="absolute inset-0 bg-gradient-to-t from-black via-black/30 to-transparent" />

                      <div className="absolute top-2 left-2 flex items-center gap-1.5">
                        <Tag tone="primary">{movieBoxTypeLabel(item)}</Tag>
                        {item.rating > 0 && (
                          <span className="inline-flex items-center gap-1 rounded-full bg-black/60 backdrop-blur px-2 py-0.5 text-[10px] font-bold text-amber-400 border border-amber-400/30">
                            <Star className="h-2.5 w-2.5 fill-amber-400" />
                            {item.rating.toFixed(1)}
                          </span>
                        )}
                      </div>

                      <div className="absolute bottom-2 left-2 right-2 flex items-center justify-between gap-2">
                        <span className="font-mono text-[10px] text-neutral-300 bg-black/60 backdrop-blur px-2 py-0.5 rounded border border-white/10 truncate max-w-[160px]">
                          {idKey}
                        </span>
                        {year && (
                          <span className="font-mono text-[10px] text-neutral-300 bg-black/60 backdrop-blur px-2 py-0.5 rounded border border-white/10 shrink-0">
                            {year}
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="p-3.5 flex-1 flex flex-col justify-between space-y-3">
                      <div>
                        <p className="font-bold text-sm text-foreground line-clamp-1">{item.title}</p>
                        <p className="text-[11px] text-muted-foreground line-clamp-2 mt-1">
                          {item.description || item.genre || item.detailPath || "MovieBox title"}
                        </p>
                      </div>

                      <div className="space-y-1.5 pt-1 border-t border-border/40">
                        <div className="grid grid-cols-2 gap-1.5">
                          <Button
                            size="sm"
                            onClick={() => handleAddBanner(item)}
                            className="h-8 text-[11px] gap-1 bg-red-600 hover:bg-red-700 text-white font-medium cursor-pointer"
                          >
                            <Sparkles className="h-3 w-3" />
                            To Banner
                          </Button>
                          <Button
                            size="sm"
                            variant="secondary"
                            onClick={() => handleAddToCurated(item)}
                            className="h-8 text-[11px] gap-1 hover:bg-muted font-medium cursor-pointer"
                          >
                            <Plus className="h-3 w-3" />
                            To Shelf
                          </Button>
                          <Button
                            size="sm"
                            onClick={() => {
                              setSelectedForTelegram(item);
                              setTelegramModalOpen(true);
                            }}
                            className="h-8 text-[11px] gap-1.5 bg-sky-600 hover:bg-sky-500 text-white font-medium col-span-2 cursor-pointer"
                          >
                            <Send className="h-3 w-3" />
                            Telegram Post
                          </Button>
                        </div>

                        <div className="flex items-center gap-1">
                          <Button
                            size="sm"
                            variant="ghost"
                            onClick={() => {
                              navigator.clipboard?.writeText(idKey);
                              toast.success(`Copied Subject ID ${idKey}`);
                            }}
                            className="h-6 text-[10px] text-muted-foreground hover:text-foreground flex-1"
                          >
                            <Copy className="h-2.5 w-2.5 mr-1" /> Copy ID
                          </Button>
                          {item.posterUrl && (
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() => {
                                navigator.clipboard?.writeText(item.posterUrl);
                                toast.success("Copied Poster URL");
                              }}
                              className="h-6 text-[10px] text-muted-foreground hover:text-foreground flex-1"
                            >
                              <ExternalLink className="h-2.5 w-2.5 mr-1" /> Poster
                            </Button>
                          )}
                        </div>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="py-20 text-center space-y-2 glass rounded-2xl border border-border/60">
              <Search className="h-8 w-8 text-muted-foreground mx-auto opacity-50" />
              <p className="text-sm font-medium text-foreground">No matching titles found on MovieBox</p>
              <p className="text-xs text-muted-foreground">Try another category tab or search keyword.</p>
            </div>
          )}
        </div>
      </Ready>

      <TelegramPostModal
        open={telegramModalOpen}
        onClose={() => setTelegramModalOpen(false)}
        initialItem={selectedForTelegram}
      />
    </>
  );
}
