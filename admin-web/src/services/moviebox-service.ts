/**
 * MovieBox Catalog Client for MaQi Admin Studio.
 * Routes all requests through the authenticated Vercel `/api/moviebox` proxy
 * backed by the HMAC-gated `maqi-moviebox` Cloudflare Worker.
 */

export type MovieBoxCategory =
  | "trending"
  | "movies"
  | "tv"
  | "anime"
  | "kdrama"
  | "cdrama"
  | "short-drama";

export interface MovieBoxItem {
  subjectId: string;
  detailPath: string;
  title: string;
  posterUrl: string;
  backdropUrl: string;
  rating: number;
  releaseDate: string;
  genre: string;
  description: string;
  subjectType: number;
  hasResource: boolean;
}

export const MOVIEBOX_CATEGORIES: Array<{ id: MovieBoxCategory; label: string }> = [
  { id: "trending", label: "Trending" },
  { id: "movies", label: "Movies" },
  { id: "tv", label: "Series" },
  { id: "anime", label: "Anime" },
  { id: "kdrama", label: "K-Drama" },
  { id: "cdrama", label: "C-Drama" },
  { id: "short-drama", label: "Short Drama" },
];

export function isMovieBoxTv(item: Pick<MovieBoxItem, "subjectType">): boolean {
  return item.subjectType === 2 || item.subjectType === 7;
}

export function movieBoxTypeLabel(item: Pick<MovieBoxItem, "subjectType">): string {
  if (item.subjectType === 7) return "SHORT";
  if (item.subjectType === 2) return "SERIES";
  return "MOVIE";
}

function normalizeItem(raw: any): MovieBoxItem | null {
  if (!raw || typeof raw !== "object") return null;
  const obj = raw.subject && typeof raw.subject === "object" ? raw.subject : raw;
  const subjectId = String(obj.subject_id || obj.subjectId || obj.id || "").trim();
  const detailPath = String(obj.detailPath || obj.slug || obj.detail_path || "").trim();
  const title = String(obj.title || obj.name || "").trim();
  if (!title || (!subjectId && !detailPath)) return null;

  const posterUrl = String(
    obj.poster_url || obj.posterUrl || obj.cover?.url || obj.image?.url || ""
  ).trim();
  const backdropUrl = String(
    obj.backdrop_url || obj.backdropUrl || obj.stills?.url || obj.image?.url || posterUrl
  ).trim();
  const parsedRating = parseFloat(String(obj.rating ?? obj.imdbRatingValue ?? "0"));
  const subjectType = Number(obj.subject_type ?? obj.subjectType ?? 1) || 1;

  return {
    subjectId,
    detailPath,
    title,
    posterUrl,
    backdropUrl,
    rating: Number.isFinite(parsedRating) ? parsedRating : 0,
    releaseDate: String(obj.release_date || obj.releaseDate || "").trim(),
    genre: String(obj.genre || "").trim(),
    description: String(obj.description || "").trim(),
    subjectType,
    hasResource: obj.has_resource !== false && obj.hasResource !== false,
  };
}

function parseItemList(payload: any): MovieBoxItem[] {
  const rawItems = Array.isArray(payload?.items) ? payload.items : [];
  const out: MovieBoxItem[] = [];
  const seen = new Set<string>();
  for (const raw of rawItems) {
    const item = normalizeItem(raw);
    if (!item) continue;
    const dedupeKey = item.subjectId || item.detailPath;
    if (seen.has(dedupeKey)) continue;
    seen.add(dedupeKey);
    out.push(item);
  }
  return out;
}

export async function fetchMovieBoxCatalog(
  category: MovieBoxCategory = "trending",
  page = 1,
  perPage = 24
): Promise<MovieBoxItem[]> {
  const params = new URLSearchParams({
    action: category,
    page: String(page),
    per_page: String(perPage),
  });
  const res = await fetch(`/api/moviebox?${params.toString()}`, {
    credentials: "include",
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err?.error || `MovieBox HTTP ${res.status}`);
  }
  const data = await res.json();
  return parseItemList(data);
}

export async function searchMovieBox(query: string, page = 1): Promise<MovieBoxItem[]> {
  const q = query.trim();
  if (!q) return fetchMovieBoxCatalog("trending", 1, 24);

  const params = new URLSearchParams({
    action: "search",
    q,
    page: String(page),
  });
  const res = await fetch(`/api/moviebox?${params.toString()}`, {
    credentials: "include",
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err?.error || `MovieBox search HTTP ${res.status}`);
  }
  const data = await res.json();
  return parseItemList(data);
}

export async function getMovieBoxDetail(slugOrId: string): Promise<MovieBoxItem | null> {
  const id = slugOrId.trim();
  if (!id) return null;
  const params = new URLSearchParams({
    action: "detail",
    id,
  });
  try {
    const res = await fetch(`/api/moviebox?${params.toString()}`, {
      credentials: "include",
    });
    if (!res.ok) return null;
    const data = await res.json();
    return normalizeItem(data?.data?.subject || data?.subject || data);
  } catch {
    return null;
  }
}
