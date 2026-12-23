export type ContentType = "anime" | "movie" | "series" | "promo" | "telegram";
export type Visibility = "visible" | "hidden";

export interface CatalogItem {
  id: string;
  tmdbId: string;
  title: string;
  type: ContentType;
  visibility: Visibility;
  year?: string;
  overview?: string;
  imageKey?: string;
}

export interface CuratedList {
  id: string;
  name: string;
  description: string;
  badge?: string;
  bannerImage?: string;
  themeColor?: string;
  enabled?: boolean;
  tmdbIds: string[];
  itemTypes?: Record<string, "movie" | "tv">;
  itemSlugs?: Record<string, string>;
}

export interface HeroBanner {
  id: string;
  tmdbId: string;
  subjectId?: string;
  detailPath?: string;
  title: string;
  type: ContentType;
  tagline: string;
  enabled: boolean;
  imageKey?: string;
  imageUrl?: string;
  clickUrl?: string;
}

export interface HomeSection {
  id: string;
  key: string;
  title: string;
  tab_name?: string;
  enabled: boolean;
  badge?: string;
  card_type?: string;
  config: { itemLimit: number; source: string };
}

export interface StreamingProvider {
  id: string;
  name: string;
  movieTemplate: string;
  tvTemplate: string;
  enabled: boolean;
}

export interface AdminUser {
  email: string;
  role: "owner" | "editor";
  addedAt: string;
}

export interface AdminData {
  catalog: CatalogItem[];
  curated: CuratedList[];
  banners: HeroBanner[];
  sections: HomeSection[];
  providers: StreamingProvider[];
  admins: AdminUser[];
}

export type DataKey = keyof AdminData;

export interface LogEntry {
  id: string;
  at: string;
  action: string;
  target: string;
}

export type PublishResult =
  | { status: "demo" }
  | { status: "confirmed"; at: string }
  | { status: "error"; message: string };
