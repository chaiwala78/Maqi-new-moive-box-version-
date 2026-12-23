import { useState, useEffect } from "react";
import {
  Send,
  Copy,
  Check,
  ExternalLink,
  Sparkles,
  Star,
  Film,
  Tv,
  Image as ImageIcon,
  MessageSquare,
  Search,
  Settings,
  Share2,
  X,
  Sliders,
  ArrowLeft,
} from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { toast } from "sonner";
import {
  getMovieBoxDetail,
  searchMovieBox,
  isMovieBoxTv,
  movieBoxTypeLabel,
  type MovieBoxItem,
} from "@/services/moviebox-service";
import { useBackHandler } from "@/lib/useBackHandler";

interface TelegramPostModalProps {
  open: boolean;
  onClose: () => void;
  initialItem?: MovieBoxItem | null;
}

const AUDIO_PRESETS = [
  "Hindi (Clean Audio)",
  "Dual Audio (Hindi + English)",
  "Multi-Audio (Hin · Eng · Tam · Tel)",
  "English (Original Audio)",
  "Japanese (English Subtitles)",
];

const QUALITY_PRESETS = [
  "1080p FHD · 720p HD · 480p",
  "4K Ultra HD (HDR)",
  "1080p Web-DL 60fps",
  "720p HD Clean",
];

const FORMAT_PRESETS = [
  "Full Movie (Single File)",
  "Season 1 Complete [All Episodes]",
  "New Episodes Added (1-8)",
  "Official Trailer & Teaser",
];

const HASHTAG_PRESETS = [
  "#Bollywood #HindiMovies #MaQiApp",
  "#Hollywood #DualAudio #WebSeries",
  "#Anime #HindiDubbed #Streaming",
  "#SouthHindiDubbed #Blockbuster",
];

export function TelegramPostModal({
  open,
  onClose,
  initialItem,
}: TelegramPostModalProps) {
  const [item, setItem] = useState<MovieBoxItem | null>(initialItem || null);
  const [loadingDetails, setLoadingDetails] = useState(false);

  useBackHandler(open, onClose, "telegram_post_modal");

  const [searchQuery, setSearchQuery] = useState("");
  const [searchResults, setSearchResults] = useState<MovieBoxItem[]>([]);
  const [searching, setSearching] = useState(false);
  const [activeTab, setActiveTab] = useState<"preview" | "customize">("preview");

  // Post Configuration State
  const [audio, setAudio] = useState(AUDIO_PRESETS[0]);
  const [quality, setQuality] = useState(QUALITY_PRESETS[0]);
  const [formatTag, setFormatTag] = useState(FORMAT_PRESETS[0]);
  const [includePlot, setIncludePlot] = useState(true);
  const [customPlot, setCustomPlot] = useState("");
  const [channelName, setChannelName] = useState(() => {
    if (typeof window !== "undefined") {
      return localStorage.getItem("maqi_tg_channel") || "@MaQi_Official";
    }
    return "@MaQi_Official";
  });
  const [appLink, setAppLink] = useState(() => {
    if (typeof window !== "undefined") {
      return (
        localStorage.getItem("maqi_tg_link") ||
        "https://t.me/MaQi_Official"
      );
    }
    return "https://t.me/MaQi_Official";
  });
  const [hashtags, setHashtags] = useState(HASHTAG_PRESETS[0]);
  const [copiedText, setCopiedText] = useState(false);
  const [copiedImage, setCopiedImage] = useState(false);

  // Sync initial item
  useEffect(() => {
    if (initialItem) {
      setItem(initialItem);
      setCustomPlot(initialItem.description || "");
      if (isMovieBoxTv(initialItem)) {
        setFormatTag("Season 1 Complete [All Episodes]");
      }
      void fetchFullDetails(initialItem);
    }
  }, [initialItem]);

  async function fetchFullDetails(target: MovieBoxItem) {
    const id = target.detailPath || target.subjectId;
    if (!id) return;
    setLoadingDetails(true);
    try {
      const full = await getMovieBoxDetail(id);
      if (full) {
        setItem((prev) => ({
          ...(prev || target),
          ...full,
          posterUrl: full.posterUrl || target.posterUrl,
          backdropUrl: full.backdropUrl || target.backdropUrl,
          genre: full.genre || target.genre,
          description: full.description || target.description,
          rating: full.rating || target.rating,
        }));
        if (full.description) setCustomPlot(full.description);
        if (isMovieBoxTv(full)) {
          setFormatTag("Season 1 Complete [All Episodes]");
        }
      }
    } catch {
      // keep existing metadata
    } finally {
      setLoadingDetails(false);
    }
  }

  async function handleSearch(e: React.FormEvent) {
    e.preventDefault();
    if (!searchQuery.trim()) return;
    setSearching(true);
    try {
      const res = await searchMovieBox(searchQuery, 1);
      setSearchResults(res.slice(0, 6));
    } catch (err: any) {
      toast.error(`Search error: ${err?.message || "Unavailable"}`);
    } finally {
      setSearching(false);
    }
  }

  function selectMovie(selected: MovieBoxItem) {
    setItem(selected);
    setCustomPlot(selected.description || "");
    if (isMovieBoxTv(selected)) {
      setFormatTag("Season 1 Complete [All Episodes]");
    } else {
      setFormatTag("Full Movie (Single File)");
    }
    setSearchResults([]);
    setSearchQuery("");
    void fetchFullDetails(selected);
  }

  function savePreferences() {
    try {
      localStorage.setItem("maqi_tg_channel", channelName);
      localStorage.setItem("maqi_tg_link", appLink);
      toast.success("Telegram channel signature saved");
    } catch {}
  }

  const title = item ? item.title : "Movie / Series Title";
  const year = item?.releaseDate ? `(${item.releaseDate.slice(0, 4)})` : "";
  const rating = item && item.rating > 0 ? item.rating.toFixed(1) : "N/A";
  const genres = item?.genre
    ? item.genre
    : item && isMovieBoxTv(item)
    ? "Drama, Series"
    : "Action, Thriller";

  const posterUrl = item?.posterUrl || item?.backdropUrl || "";

  const trimmedPlot =
    customPlot.length > 200
      ? customPlot.slice(0, 200).trim() + "..."
      : customPlot;

  // Final Formatted Post Text
  const postText = `🎬 ${title} ${year}
⭐ IMDb: ${rating}/10 | 🎭 ${genres}
🔊 Audio: ${audio}
🍿 Quality: ${quality}
📦 Format: ${formatTag}
${
  includePlot && trimmedPlot
    ? `\n📝 Storyline:\n${trimmedPlot}\n`
    : ""
}
📲 Watch Online & Download on MaQi App:
👉 ${appLink}
💬 Join Official Channel: ${channelName}

${hashtags}`;

  // Copy to clipboard
  function handleCopyPost() {
    navigator.clipboard?.writeText(postText).then(
      () => {
        setCopiedText(true);
        toast.success("Telegram post copied to clipboard! 📋");
        setTimeout(() => setCopiedText(false), 2500);
      },
      () => toast.error("Clipboard permission denied — copy manually from preview box.")
    );
  }

  // Copy poster URL
  function handleCopyPosterUrl() {
    if (!posterUrl) {
      toast.error("No poster available.");
      return;
    }
    navigator.clipboard?.writeText(posterUrl).then(
      () => {
        setCopiedImage(true);
        toast.success("High-res poster URL copied! 🖼️");
        setTimeout(() => setCopiedImage(false), 2500);
      },
      () => toast.error("Clipboard permission denied.")
    );
  }

  // Direct Telegram Share (Opens Telegram App)
  function handleShareToTelegram() {
    savePreferences();
    const tgUrl = `https://t.me/share/url?url=${encodeURIComponent(
      appLink
    )}&text=${encodeURIComponent(postText)}`;
    window.open(tgUrl, "_blank");
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="sm:max-w-xl max-h-[92vh] flex flex-col p-0 overflow-hidden border border-border bg-[#0B0E14] text-foreground rounded-3xl shadow-2xl">
        {/* HEADER */}
        <DialogHeader className="p-4 sm:p-5 pb-3 border-b border-white/5 bg-secondary/30 shrink-0">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onClose}
                aria-label="Back"
                className="flex h-9 w-9 items-center justify-center rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 transition active:scale-95 cursor-pointer mr-1"
              >
                <ArrowLeft className="h-4 w-4" />
              </button>
              <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-sky-500/20 text-sky-400 border border-sky-500/30">
                <Send className="h-4 w-4" />
              </div>
              <div>
                <DialogTitle className="text-base font-bold text-foreground flex items-center gap-2">
                  1-Tap Telegram Post Creator
                  <span className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-sky-500/10 text-sky-400 border border-sky-500/20">
                    Mobile First
                  </span>
                </DialogTitle>
                <DialogDescription className="text-xs text-muted-foreground">
                  Generate formatted posts with high-res poster, IMDb rating &amp; emojis for your Telegram channel.
                </DialogDescription>
              </div>
            </div>

            <button
              type="button"
              onClick={onClose}
              className="flex h-8 w-8 items-center justify-center rounded-lg text-neutral-400 hover:text-white hover:bg-white/5 transition"
            >
              <X className="h-4 w-4" />
            </button>
          </div>

          {/* VIEW SWITCHER TABS */}
          <div className="flex items-center gap-1 mt-3 bg-neutral-900/80 p-1 rounded-xl border border-white/5">
            <button
              type="button"
              onClick={() => setActiveTab("preview")}
              className={`flex-1 py-1.5 px-3 rounded-lg text-xs font-semibold transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "preview"
                  ? "bg-sky-500 text-white shadow-md shadow-sky-900/30"
                  : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <MessageSquare className="h-3.5 w-3.5" />
              Post Preview &amp; Copy
            </button>
            <button
              type="button"
              onClick={() => setActiveTab("customize")}
              className={`flex-1 py-1.5 px-3 rounded-lg text-xs font-semibold transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "customize"
                  ? "bg-sky-500 text-white shadow-md shadow-sky-900/30"
                  : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <Sliders className="h-3.5 w-3.5" />
              Customize &amp; Presets
            </button>
          </div>
        </DialogHeader>

        {/* SCROLLABLE BODY */}
        <div className="flex-1 overflow-y-auto p-4 sm:p-5 space-y-4">
          {/* QUICK MOVIE SEARCH BAR (IN-MODAL) */}
          <form onSubmit={handleSearch} className="relative">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted-foreground" />
            <Input
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search MovieBox title (e.g. Pushpa 2, Solo Leveling)..."
              className="h-9 pl-9 pr-20 text-xs bg-neutral-900 border-white/10 rounded-xl"
            />
            <Button
              type="submit"
              size="sm"
              disabled={searching}
              className="absolute right-1 top-1 h-7 text-[11px] px-2.5 bg-sky-600 hover:bg-sky-500 text-white rounded-lg cursor-pointer"
            >
              {searching ? "..." : "Search"}
            </Button>
          </form>

          {searchResults.length > 0 && (
            <div className="p-2 bg-neutral-900/95 border border-white/10 rounded-2xl space-y-1 shadow-2xl">
              <div className="flex items-center justify-between px-2 py-1 text-[10px] text-muted-foreground">
                <span>Select a title:</span>
                <button
                  type="button"
                  onClick={() => setSearchResults([])}
                  className="text-neutral-400 hover:text-white"
                >
                  <X className="h-3 w-3" />
                </button>
              </div>
              {searchResults.map((r) => (
                <button
                  key={`res-${r.subjectId || r.detailPath}`}
                  type="button"
                  onClick={() => selectMovie(r)}
                  className="w-full text-left p-2 rounded-xl hover:bg-white/5 transition flex items-center gap-2 text-xs cursor-pointer"
                >
                  <div className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-sky-500/10 text-sky-400 text-[9px] font-bold">
                    {movieBoxTypeLabel(r).slice(0, 2)}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold text-foreground truncate">{r.title}</p>
                    <p className="text-[10px] text-muted-foreground">
                      {r.releaseDate.slice(0, 4) || "MovieBox"} · ⭐ {r.rating > 0 ? r.rating.toFixed(1) : "N/A"}
                    </p>
                  </div>
                </button>
              ))}
            </div>
          )}

          {/* TAB 1: TELEGRAM POST PREVIEW (BUBBLE) */}
          {activeTab === "preview" && (
            <div className="space-y-4">
              {/* TELEGRAM SIMULATION MESSAGE CARD */}
              <div className="rounded-2xl border border-sky-500/20 bg-[#17212b] p-3.5 sm:p-4 text-neutral-100 shadow-xl space-y-3 relative overflow-hidden">
                {/* POSTER HERO PREVIEW */}
                {posterUrl ? (
                  <div className="relative w-full h-44 sm:h-52 rounded-xl overflow-hidden bg-neutral-950 border border-white/5">
                    <img
                      src={posterUrl}
                      alt={title}
                      className="w-full h-full object-cover"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-[#17212b] via-transparent to-transparent" />
                    <div className="absolute top-2 right-2">
                      <span className="text-[10px] font-bold bg-black/60 backdrop-blur px-2 py-0.5 rounded-full text-amber-400 border border-amber-400/30 flex items-center gap-1">
                        <Star className="h-2.5 w-2.5 fill-amber-400" /> {rating}
                      </span>
                    </div>
                  </div>
                ) : (
                  <div className="w-full h-24 rounded-xl bg-neutral-900 flex items-center justify-center text-muted-foreground text-xs">
                    <Film className="h-6 w-6 mr-2 opacity-50" />
                    No Poster Image
                  </div>
                )}

                {/* TELEGRAM MESSAGE BUBBLE TEXT */}
                <div className="font-sans text-xs sm:text-[13px] leading-relaxed whitespace-pre-line text-neutral-100 bg-[#0e1621] p-3.5 rounded-xl border border-white/5 select-all">
                  {postText}
                </div>

                <div className="flex items-center justify-between text-[10px] text-neutral-400 px-1 pt-1">
                  <span>Preview as Telegram Message</span>
                  <span className="font-mono">{new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })} ✓✓</span>
                </div>
              </div>

              {/* ACTION BUTTONS (LARGE TOUCH TARGETS FOR PHONE >= 44PX) */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-1">
                {/* 1-Tap Copy Full Post */}
                <Button
                  type="button"
                  onClick={handleCopyPost}
                  className="h-12 text-xs font-bold rounded-2xl bg-sky-500 hover:bg-sky-400 text-white shadow-lg shadow-sky-900/40 gap-2 active:scale-95 transition cursor-pointer"
                >
                  {copiedText ? (
                    <>
                      <Check className="h-4 w-4 text-white" />
                      Post Copied to Clipboard!
                    </>
                  ) : (
                    <>
                      <Copy className="h-4 w-4" />
                      1-Tap Copy Telegram Post
                    </>
                  )}
                </Button>

                {/* Direct Share to Telegram */}
                <Button
                  type="button"
                  variant="outline"
                  onClick={handleShareToTelegram}
                  className="h-12 text-xs font-bold rounded-2xl border-sky-500/40 bg-sky-500/10 hover:bg-sky-500/20 text-sky-400 gap-2 active:scale-95 transition cursor-pointer"
                >
                  <Send className="h-4 w-4" />
                  Open &amp; Share in Telegram App
                </Button>
              </div>

              {/* SECONDARY ROW */}
              <div className="flex items-center gap-2">
                {posterUrl && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={handleCopyPosterUrl}
                    className="h-9 text-xs text-muted-foreground hover:text-foreground flex-1 rounded-xl bg-white/5 hover:bg-white/10 gap-1.5 cursor-pointer"
                  >
                    {copiedImage ? (
                      <>
                        <Check className="h-3.5 w-3.5 text-emerald-400" /> Poster Link Copied
                      </>
                    ) : (
                      <>
                        <ImageIcon className="h-3.5 w-3.5 text-sky-400" /> Copy High-Res Poster URL
                      </>
                    )}
                  </Button>
                )}
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  onClick={() => setActiveTab("customize")}
                  className="h-9 text-xs text-muted-foreground hover:text-foreground px-3 rounded-xl bg-white/5 hover:bg-white/10 gap-1 cursor-pointer"
                >
                  <Sliders className="h-3.5 w-3.5 text-amber-400" /> Customize Details
                </Button>
              </div>
            </div>
          )}

          {/* TAB 2: CUSTOMIZE & PRESET CHIPS */}
          {activeTab === "customize" && (
            <div className="space-y-4">
              {/* AUDIO LANGUAGE PRESETS */}
              <div className="space-y-2">
                <label className="text-xs font-semibold text-foreground flex items-center justify-between">
                  <span>🔊 Audio Language</span>
                  <span className="text-[10px] text-muted-foreground">Tap to select</span>
                </label>
                <div className="flex flex-wrap gap-1.5">
                  {AUDIO_PRESETS.map((p) => (
                    <button
                      key={p}
                      type="button"
                      onClick={() => setAudio(p)}
                      className={`text-[11px] px-2.5 py-1.5 rounded-lg font-medium transition cursor-pointer border ${
                        audio === p
                          ? "bg-sky-500/20 text-sky-400 border-sky-500/50"
                          : "bg-neutral-900 text-muted-foreground hover:text-foreground border-white/5"
                      }`}
                    >
                      {p}
                    </button>
                  ))}
                </div>
                <Input
                  value={audio}
                  onChange={(e) => setAudio(e.target.value)}
                  placeholder="Or type custom audio..."
                  className="h-8 text-xs bg-neutral-900 border-white/10 rounded-lg font-sans"
                />
              </div>

              {/* QUALITY PRESETS */}
              <div className="space-y-2">
                <label className="text-xs font-semibold text-foreground flex items-center justify-between">
                  <span>🍿 Video Quality</span>
                  <span className="text-[10px] text-muted-foreground">Tap to select</span>
                </label>
                <div className="flex flex-wrap gap-1.5">
                  {QUALITY_PRESETS.map((q) => (
                    <button
                      key={q}
                      type="button"
                      onClick={() => setQuality(q)}
                      className={`text-[11px] px-2.5 py-1.5 rounded-lg font-medium transition cursor-pointer border ${
                        quality === q
                          ? "bg-sky-500/20 text-sky-400 border-sky-500/50"
                          : "bg-neutral-900 text-muted-foreground hover:text-foreground border-white/5"
                      }`}
                    >
                      {q}
                    </button>
                  ))}
                </div>
              </div>

              {/* FORMAT / EPISODE PRESETS */}
              <div className="space-y-2">
                <label className="text-xs font-semibold text-foreground flex items-center justify-between">
                  <span>📦 Format / Episode Info</span>
                  <span className="text-[10px] text-muted-foreground">Tap to select</span>
                </label>
                <div className="flex flex-wrap gap-1.5">
                  {FORMAT_PRESETS.map((f) => (
                    <button
                      key={f}
                      type="button"
                      onClick={() => setFormatTag(f)}
                      className={`text-[11px] px-2.5 py-1.5 rounded-lg font-medium transition cursor-pointer border ${
                        formatTag === f
                          ? "bg-sky-500/20 text-sky-400 border-sky-500/50"
                          : "bg-neutral-900 text-muted-foreground hover:text-foreground border-white/5"
                      }`}
                    >
                      {f}
                    </button>
                  ))}
                </div>
              </div>

              {/* CHANNEL SIGNATURE & FOOTER (SAVED TO LOCALSTORAGE) */}
              <div className="rounded-2xl border border-white/10 bg-neutral-900/60 p-3.5 space-y-3">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-foreground flex items-center gap-1.5">
                    <Settings className="h-3.5 w-3.5 text-sky-400" />
                    Channel Signature (Saved on phone)
                  </span>
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    onClick={savePreferences}
                    className="h-6 text-[10px] px-2 text-sky-400 hover:text-sky-300 hover:bg-sky-500/10"
                  >
                    Save Default
                  </Button>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
                  <div>
                    <label className="text-[10px] text-muted-foreground block mb-1">
                      Channel Username / Name:
                    </label>
                    <Input
                      value={channelName}
                      onChange={(e) => setChannelName(e.target.value)}
                      placeholder="@MaQi_Official"
                      className="h-8 text-xs bg-neutral-950 border-white/10 rounded-lg font-mono"
                    />
                  </div>

                  <div>
                    <label className="text-[10px] text-muted-foreground block mb-1">
                      App Download / Pinned Link:
                    </label>
                    <Input
                      value={appLink}
                      onChange={(e) => setAppLink(e.target.value)}
                      placeholder="https://t.me/MaQi_Official"
                      className="h-8 text-xs bg-neutral-950 border-white/10 rounded-lg font-mono"
                    />
                  </div>
                </div>
              </div>

              {/* HASHTAGS PRESETS */}
              <div className="space-y-2">
                <label className="text-xs font-semibold text-foreground">
                  🏷️ Hashtags
                </label>
                <div className="flex flex-wrap gap-1.5">
                  {HASHTAG_PRESETS.map((h) => (
                    <button
                      key={h}
                      type="button"
                      onClick={() => setHashtags(h)}
                      className={`text-[11px] px-2.5 py-1 rounded-lg transition cursor-pointer border ${
                        hashtags === h
                          ? "bg-amber-500/20 text-amber-400 border-amber-500/50"
                          : "bg-neutral-900 text-muted-foreground hover:text-foreground border-white/5"
                      }`}
                    >
                      {h}
                    </button>
                  ))}
                </div>
                <Input
                  value={hashtags}
                  onChange={(e) => setHashtags(e.target.value)}
                  className="h-8 text-xs bg-neutral-900 border-white/10 rounded-lg font-mono"
                />
              </div>

              {/* STORYLINE TOGGLE & EDIT */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-foreground">📝 Storyline / Overview</span>
                  <button
                    type="button"
                    onClick={() => setIncludePlot(!includePlot)}
                    className="text-[11px] text-sky-400 hover:underline cursor-pointer"
                  >
                    {includePlot ? "Exclude from post" : "Include in post"}
                  </button>
                </div>
                {includePlot && (
                  <textarea
                    value={customPlot}
                    onChange={(e) => setCustomPlot(e.target.value)}
                    rows={3}
                    placeholder="Short storyline summary..."
                    className="w-full text-xs bg-neutral-900 border border-white/10 rounded-xl p-2.5 text-foreground focus:outline-none focus:border-sky-500/50 resize-none font-sans"
                  />
                )}
              </div>

              {/* RETURN TO PREVIEW BUTTON */}
              <Button
                type="button"
                onClick={() => setActiveTab("preview")}
                className="w-full h-11 text-xs font-bold rounded-xl bg-sky-500 hover:bg-sky-400 text-white cursor-pointer"
              >
                Done Customizing &rarr; Back to Preview
              </Button>
            </div>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}
