import { doc, getDoc, setDoc } from "firebase/firestore";
import { db, auth, ADMIN_EMAILS } from "@/lib/firebase";
import { DEMO_DATA } from "./demo-data";
import type { AdminData, CuratedList, HeroBanner, HomeSection, PublishResult, StreamingProvider } from "./types";

export interface AdminService {
  mode: "demo" | "live";
  load(): Promise<AdminData>;
  publish(data: AdminData): Promise<PublishResult>;
}

const ADMIN_CONFIG_COL = "configs";
const ADMIN_CONFIG_DOC = "admin_panel";

export const firebaseAdminService: AdminService = {
  mode: "live",

  async load(): Promise<AdminData> {
    try {
      const snap = await getDoc(doc(db, ADMIN_CONFIG_COL, ADMIN_CONFIG_DOC));
      if (!snap.exists()) {
        return structuredClone(DEMO_DATA);
      }
      const json = snap.data() || {};

      const providers: StreamingProvider[] = [];
      if (json.streaming_servers && typeof json.streaming_servers === "object") {
        for (const [key, srv] of Object.entries(json.streaming_servers as Record<string, any>)) {
          providers.push({
            id: srv.id || key,
            name: srv.name || key,
            movieTemplate: (srv.movie_template || srv.movie || "").replaceAll("{id}", "{tmdbId}"),
            tvTemplate: (srv.tv_template || srv.tv || "").replaceAll("{id}", "{tmdbId}"),
            enabled: srv.enabled !== false,
          });
        }
      }

      const sections: HomeSection[] = (json.home_sections || []).map((sec: any, idx: number) => ({
        id: sec.id || `sec_${idx}`,
        key: sec.id || `key_${idx}`,
        title: sec.title || `Section ${idx + 1}`,
        tab_name: sec.tab_name || sec.tab_title || sec.short_title || sec.nickname || "",
        enabled: sec.enabled !== false,
        badge: sec.badge || "",
        card_type: sec.card_type || "STANDARD",
        config: {
          itemLimit: sec.limit || 20,
          source: sec.endpoint || "trending",
        },
      }));

      const curated: CuratedList[] = (json.curated_collections || []).map((col: any, idx: number) => {
        const items = Array.isArray(col.items) ? col.items : [];
        const itemTypes: Record<string, "movie" | "tv"> = {};
        const itemSlugs: Record<string, string> = {};
        const tmdbIds = items
          .map((item: any) => {
            const id = String(item.subject_id || item.tmdb_id || item.id || "").trim();
            if (!id || id === "0") return "";
            const mt = item.media_type === "tv" || item.type === "tv" ? "tv" : "movie";
            itemTypes[id] = mt;
            if (item.detail_path) itemSlugs[id] = String(item.detail_path);
            return id;
          })
          .filter(Boolean);
        return {
          id: col.id || `col_${idx}`,
          name: col.title || col.name || `Collection ${idx + 1}`,
          description: col.subtitle || "",
          badge: col.badge || "",
          bannerImage: col.banner_image || "",
          themeColor: col.theme_color || "#E50914",
          enabled: col.enabled !== false,
          tmdbIds,
          itemTypes,
          itemSlugs,
        };
      });

      const rawHero = json.hero_items || json.hero_banner || [];
      const banners: HeroBanner[] = rawHero.map((item: any, idx: number) => {
        const clickUrl = item.click_url || "";
        const detectedType: HeroBanner["type"] =
          item.banner_type ||
          (item.type === "telegram" || (item.type === "promo" && clickUrl.includes("t.me"))
            ? "telegram"
            : item.type === "promo"
            ? "promo"
            : item.media_type === "tv"
            ? "series"
            : item.media_type === "anime"
            ? "anime"
            : "movie");
        const subjectId = item.subject_id ? String(item.subject_id) : "";
        const detailPath = item.detail_path ? String(item.detail_path) : "";
        return {
          id: item.id || `banner_${subjectId || item.tmdb_id || idx}_${idx}`,
          tmdbId: item.tmdb_id ? String(item.tmdb_id) : "",
          subjectId,
          detailPath,
          title: item.title || "",
          type: detectedType,
          tagline: item.subtitle || "",
          enabled: item.is_active !== false,
          imageUrl: item.image_url || "",
          clickUrl,
        };
      });

      return {
        catalog: [],
        curated,
        banners,
        sections,
        providers,
        admins: ADMIN_EMAILS.slice(0, 3).map((email, idx) => ({
          email,
          role: idx === 0 ? "owner" : "editor",
          addedAt: new Date().toISOString().slice(0, 10),
        })),
      };
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Failed to load Firestore config";
      console.warn("Firestore admin config load notice:", msg);
      throw new Error(
        msg.toLowerCase().includes("permission")
          ? "Firestore permission denied — sign in with your Firebase Admin Google account."
          : msg
      );
    }
  },

  async publish(data: AdminData): Promise<PublishResult> {
    try {
      const streaming_servers: Record<string, any> = {};
      for (const p of data.providers) {
        const upper = p.id.toUpperCase();
        streaming_servers[upper] = {
          id: upper,
          name: p.name,
          movie_template: p.movieTemplate.replaceAll("{tmdbId}", "{id}"),
          tv_template: p.tvTemplate.replaceAll("{tmdbId}", "{id}"),
          category: "MovieBox",
          badge: "HD",
          enabled: p.enabled,
        };
      }

      const home_sections = data.sections.map((s) => ({
        id: s.key || s.id,
        title: s.title,
        tab_name: s.tab_name?.trim() || null,
        endpoint: s.config.source,
        limit: s.config.itemLimit || 20,
        badge: s.badge ? s.badge.trim() : null,
        card_type: s.card_type || "STANDARD",
        enabled: s.enabled,
      }));

      const curated_collections = data.curated.map((c) => ({
        id: c.id,
        title: c.name,
        subtitle: c.description || "",
        badge: c.badge || "",
        banner_image: c.bannerImage || "",
        theme_color: c.themeColor || "#E50914",
        enabled: c.enabled !== false,
        items: c.tmdbIds.map((id, idx) => {
          const cleanId = id.trim();
          const mt = c.itemTypes?.[cleanId] || "movie";
          const slug = c.itemSlugs?.[cleanId]?.trim() || "";
          const isNumericLegacy = /^\d{1,10}$/.test(cleanId) && !slug;
          if (isNumericLegacy) {
            return {
              tmdb_id: parseInt(cleanId, 10) || 0,
              subject_id: null,
              detail_path: null,
              media_type: mt,
              type: mt,
              custom_badge: `RANK #${idx + 1}`,
            };
          }
          return {
            tmdb_id: 0,
            subject_id: cleanId,
            detail_path: slug || null,
            media_type: mt,
            type: "moviebox",
            custom_badge: `RANK #${idx + 1}`,
          };
        }),
      }));

      const hero_items = data.banners.map((b, idx) => {
        const subjectId = b.subjectId?.trim() || "";
        const detailPath = b.detailPath?.trim() || "";
        const legacyTmdbId = b.tmdbId?.trim() || "";
        const isPromo =
          b.type === "promo" ||
          b.type === "telegram" ||
          (!subjectId && !detailPath && !legacyTmdbId && Boolean(b.imageUrl));
        const isMovieBox = !isPromo && Boolean(subjectId || detailPath);
        return {
          id: b.id,
          type: isPromo ? "promo" : isMovieBox ? "moviebox" : "tmdb",
          banner_type: b.type,
          subject_id: isMovieBox ? subjectId || null : null,
          detail_path: isMovieBox ? detailPath || null : null,
          tmdb_id: !isPromo && !isMovieBox ? parseInt(legacyTmdbId, 10) || null : null,
          title: b.title || null,
          subtitle: b.tagline || null,
          media_type: b.type === "series" ? "tv" : b.type === "anime" ? "anime" : "movie",
          image_url: b.imageUrl?.trim() || null,
          click_url: b.clickUrl?.trim() || null,
          is_active: b.enabled,
          order: idx + 1,
        };
      });

      const payload = {
        streaming_servers,
        home_sections,
        curated_collections,
        hero_items,
        updatedAt: new Date().toISOString(),
        updatedBy: auth.currentUser?.email || "admin",
      };

      await setDoc(doc(db, ADMIN_CONFIG_COL, ADMIN_CONFIG_DOC), payload, { merge: true });

      return { status: "confirmed", at: new Date().toISOString() };
    } catch (err: any) {
      const msg = err instanceof Error ? err.message : "Publish failed";
      if (msg.toLowerCase().includes("permission")) {
        return {
          status: "error",
          message: "Firestore permission denied — sign in with your Firebase Admin Google account in Push Alerts / Header first.",
        };
      }
      return { status: "error", message: msg };
    }
  },
};

export const adminService: AdminService = firebaseAdminService;
