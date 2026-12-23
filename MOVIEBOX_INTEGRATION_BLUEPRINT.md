# MaQi × MovieBox — Complete Engineering Blueprint & Migration Guide

This document consolidates **100% of the MovieBox architecture, reverse-engineered endpoints, India-region configuration, clean-catalog engine, UI wiring, and playback pipeline** built in this project so it can be cleanly merged into the newer MaQi UI/UX repository without losing any functionality.

---

## 1. Architecture Overview (Zero TMDB, Zero GitHub Anime JSON)

All catalog, search, details, dubs, recommendations, OTT platform hubs, and HD direct playback are powered natively by MovieBox India (`DIRECT_UPSTREAM` mode with automatic multi-mirror failover and optional `CUSTOM_FASTAPI` fallback).

### Core Isolated Engine (4 Self-Contained Files)
Located in `app/src/main/java/com/example/data/moviebox/`:
1. **`MovieBoxModels.kt`** — Data models for `MovieBoxSubject`, `MovieBoxShelf`, `MovieBoxDetail`, `MovieBoxSeason`, `MovieBoxEpisode`, `MovieBoxCast`, `MovieBoxDubVariant`, `MovieBoxStreamOption`, `MovieBoxCaption`, `MovieBoxPlayResult`, `MovieBoxSubjectType`, `MovieBoxEngineMode`.
2. **`MovieBoxClient.kt`** — Native Kotlin OkHttp BFF client with:
   - Multi-mirror failover: `https://h5-api.aoneroom.com`, `https://h5.aoneroom.com`, `https://moviebox.ph`, `https://netfilm.world`
   - India region routing: `X-Forwarded-For: 49.36.128.10` (India Jio IP) + `X-Client-Info: {"timezone":"Asia/Kolkata"}` + `Accept-Language: en-IN,en;q=0.9,hi;q=0.8`
   - Automatic guest session/cookie bootstrap (`CookieJar` capturing `account`/JWT cookies to unlock 360p–1080p MP4 streams)
   - Verified CDN playback header: `Referer: https://netfilm.world/` (enables HTTP 206 `video/mp4` streaming on `hakunaymatata.com` inside native ExoPlayer)
   - Strict clean-content guard (`isCleanPlayableSubject`) stripping `subjectType` `4/5/6/8/9` (promos, kids songs, music videos/OSTs, gaming walkthroughs, sports clips) and adult/erotic/hentai/Vivamax/Nollywood entries
3. **`MovieBoxCatalogBridge.kt`** — Deterministic adapter mapping `MovieBoxSubject` / `MovieBoxDetail` into MaQi's native `Anime` & `DynamicHomeSection` models using a collision-free FNV-1a Int ID namespace (`1_000_000_000 .. 1_899_999_999`) with persistent `SharedPreferences` lookup (`maqi_moviebox_subject_index_v1`) so Watchlist, Continue Watching, Search, and Deep Links survive app restarts.
4. **`MovieBoxHomeCategories.kt`** — Enum & state definitions for:
   - `HomeCategoryTab` (`ALL`, `MOVIES`, `SERIES`, `BOLLYWOOD`, `SOUTH`, `K_DRAMA`, `C_DRAMA`, `SHORT_TV`)
   - `AnimeFilterTab` (`ALL`, `TOP_ANIME`, `LATEST`, `ACTION`, `ADVENTURE`, `ROMANCE`, `MOVIES`)
   - `CuratedShelfSpec` & `CategoryFeedState` (`heroItems`, `shelves`, `items`, pagination & error state)

---

## 2. All Verified Live MovieBox Endpoints Implemented

| Method & Endpoint | Client Function | Used For |
|---|---|---|
| `GET /wefeed-h5api-bff/home` (fallback `/wefeed-h5-bff/web/home`) | `fetchHomeCatalog()` | Home `All` Hero Banner + India curated shelves (`operatingList`) |
| `GET /wefeed-h5api-bff/tab-operating?tabId=2&host=h5.aoneroom.com` | `fetchTabOperating(2)` | Official MovieBox **Movies** tab (Movie Hero + 20+ official shelves: *Trending Movie*, *Marvel Movies*, *DC Movies*, *IMDB TOP250*, *Top 200 Box Office*, *Adventure*, *Action*, *Horror*, *Romance*, *Comedies*, *Fantasy World*, *Epic Fantasy*, *Disaster*, *Zombies Attacking!*, *The End of The World*) |
| `POST /wefeed-h5-bff/web/filter` (fallback `/wefeed-h5api-bff/subject/filter`) | `fetchFilteredCatalog(...)` | Paginated infinite-scroll grids + curated themed shelves (`channelId`, `country`, `classify`, `genre`, `sort`, `page`, `perPage`) |
| `GET /wefeed-h5api-bff/platform/play-list?page={p}&perPage=5&platform={name}` | `fetchPlatformPlaylist(...)` | Official OTT platform hubs (`Netflix`, `PrimeVideo`, `Disney`, `Zee5`, `AppleTV`, `Hoichoi`, `Hulu`, `Viu`, `Showmax`). Note: `perPage` is number of monthly buckets (`1..5`), subjects live in `data.monthList[].subjects`. |
| `GET /wefeed-h5api-bff/subject/trending?page={p}&perPage=24` | `fetchTrending(...)` | Trending Movies & Series feed |
| `POST /wefeed-h5-bff/web/subject/search` + Nuxt SSR search | `search(...)` | Global & Anime keyword search |
| `POST /wefeed-h5api-bff/subject/search-suggest` | `fetchSearchSuggestions(...)` | Live type-ahead autocomplete |
| `GET /wefeed-h5api-bff/subject/everyone-search` | `fetchEveryoneSearch()` | Live **"Everyone is Searching"** clickable keyword pills on SearchScreen |
| `GET /wefeed-h5-bff/web/subject/search-rank` | `fetchSearchRank()` | Live **"Top Searched Movies"** & **"Top Searched Series"** ranked charts on SearchScreen |
| `GET /wefeed-h5api-bff/detail?detailPath=...` / `subjectId=...` | `fetchDetail(...)` | Full metadata, Cast, Seasons/Episodes, Audio Dubs (`dubs`), Trailer |
| `GET /wefeed-h5api-bff/subject/detail-rec?subjectId=...` | `fetchDetail(...)` | "More Like This" recommendations |
| `GET /wefeed-h5-bff/web/subject/play` + `download` + `caption` | `fetchPlaySources(...)` | Direct ad-free MP4 streams (360p/480p/720p/1080p) + `.srt`/`.vtt` subtitles |
| `GET /wefeed-h5api-bff/staff/subject-list?staffId=...` | `fetchStaffSubjects(...)` | Ready for Actor/Director filmography view |

### Verified `POST /filter` Channel IDs & Quirks
- **`channelId = 1`**: Movies
- **`channelId = 2`**: TV Series / Dramas
- **`channelId = 1006`**: Animation & Anime (`country = "Japan"` for pure Japanese Anime)
- **`channelId = 7`**: Short TV / Mini Dramas (mapped to series with `allowShortTv = true`)
- **`channelId = 1001`**: Kids & Cartoons (available if needed)
- **Avoid**: `tabId = 9` (18+/Adult), `channelId = 4/5/6/8/9/10` (promos, nursery rhymes, music videos, gaming clips, sports, recipes).
- **Important Sort Quirk**: Use `sort = "ForYou"` for deep catalog coverage (e.g., `India + Romance`, `India + Comedy`, `India Series`), because `sort = "Hottest"` only filters a smaller hot pool and can return `0` items for narrow country+genre combos. Also strip `Animation`/`Anime` genres on live-action Series shelves (`excludeAnimation = true`).

---

## 3. Feature Summary Built Across Screens

### A. Home Screen (`HomeScreen.kt` + `HomeHeroCarousel.kt`)
- **Top Glassmorphic Category Pill Bar** directly below Search Bar and above the Hero Banner:
  `All` · `Movies` · `Series` · `Bollywood` · `South` · `K-Drama` · `C-Drama` · `Short TV`
- Removed overlapping legacy `HeroDynamicHeaderTabs` from `HomeHeroCarousel` (`showOverlayTabs = false`).
- **`All` Mode**: Full India Home Hero Carousel + Continue Watching + Top 10 Trending + India Home curated shelves + Official OTT Platforms strip.
- **Category Hub Mode** (any pill other than `All`):
  1. Dedicated Category Hero Carousel
  2. Official MovieBox & Curated Horizontal Shelves (`CustomCategoryRow` with See All):
     - **Movies**: Official `tabId=2` shelves + *Bollywood Love Stories*, *Bollywood Action & Mass*, *Hindi Dubbed Hits*
     - **Series**: *Indian Web Series*, *Crime & Mind-Bending Thrillers*, *Romantic K-Dramas*, *Historical & Fantasy C-Dramas*, *Action & Mystery Series*, *Comedy & Feel-Good Series*
     - **Bollywood**: *Trending Bollywood*, *Bollywood Love Stories*, *Bollywood Action & Mass*, *Bollywood Comedy & Feel-Good*, *Bollywood Crime & Thrillers*, *Latest Bollywood*
     - **South**: *South Indian Blockbusters*, *Hindi Dubbed Blockbusters*, *South & Indian Action Hits*, *Thrillers & Suspense*, *Drama & Family Picks*
     - **K-Drama**: *Popular K-Dramas*, *Romantic K-Dramas*, *K-Drama Thrillers & Crime*, *K-Drama Action & Mystery*, *K-Drama Comedy & Slice of Life*, *Latest K-Dramas*
     - **C-Drama**: *Popular C-Dramas*, *Historical & Wuxia C-Dramas*, *Sweet Romance C-Dramas*, *Action & Adventure C-Dramas*, *Latest C-Dramas*
     - **Short TV**: *Popular Short Dramas*, *Trending Short Dramas*, *Latest Short TV*, *Romance Short Dramas*, *Drama & Twist Shorts*
  3. Endless 3-Column **"Explore All {Category}"** paginated grid at the bottom.
- `BackHandler` returns cleanly from any active category pill back to `All`.

### B. 100% MovieBox Anime Tab (`AnimeScreen.kt`)
- Completely removed legacy GitHub JSON / dead Cloudflare Ani-Worker catalog dependency from active startup, Anime tab, Anime Search, and Anime See-All.
- Pinned **`AnimeFilterPillBar`** above Anime Hero Carousel:
  `All` · `Top Anime` · `Latest` · `Action` · `Adventure` · `Romance` · `Movies`
- **`All` Mode**: Anime Hero Carousel + Continue Watching + Top 10 Anime Trending + MovieBox India Anime shelves (`Latest Anime`, `Action & Shonen`, `Adventure & Classics`, `Romance & Slice of Life`, `Animated Movies`) + endless 3-column `"Explore Anime Catalog"` grid.
- **Unified Routing**: Every Anime card (AnimeScreen, AnimeSearchScreen, AnimeMoreScreen, Watchlist) opens directly into MaQi's unified **`details/{animeId}`** screen and direct HD native ExoPlayer (`playerType = "MOVIEBOX_DIRECT"`).

### C. OTT Platforms (`OttProviderScreen.kt` + `AnimeViewModel.kt`)
- Tapping Netflix, Prime Video, Disney+ Hotstar / Jio Hotstar, Zee5, Apple TV+, etc. calls MovieBox's real `GET /wefeed-h5api-bff/platform/play-list` endpoint with full pagination.

### D. Search Screen (`SearchScreen.kt` + `AnimeViewModel.kt`)
- Live **"Everyone is Searching"** clickable keyword pills (`fetchEveryoneSearch()`).
- Live ranked **"Top Searched Movies"** & **"Top Searched Series"** horizontal poster carousels (`#1`, `#2`, `#3` badges + star ratings) via `fetchSearchRank()`.
- Live MovieBox autocomplete & full catalog search.

### E. Unified Details & Direct HD Playback (`AnimeDetailsScreen.kt`, `MediaPlayerScreen.kt`, `NativePlayerScreen.kt`)
- Kept MaQi's original `AnimeDetailsScreen` (no experimental replacement screen), upgraded with MovieBox Audio/Dub language selector pills (`movieBoxDubs` + `switchMovieBoxDub`), real seasons/episodes, cast, and recommendations.
- Direct ad-free HD native ExoPlayer streaming (`MOVIEBOX_DIRECT`) with quality switcher (360p/480p/720p/1080p), subtitle tracks (`.srt`/`.vtt`), and `Referer: https://netfilm.world/`.

---

## 4. Merge Strategy for the Newer UI/UX Repository

Because the entire MovieBox backend is cleanly decoupled inside `app/src/main/java/com/example/data/moviebox/`, merging the newer UI/UX repo into this project is fast and low-risk:

1. **Preserve the 4 MovieBox Engine files** (`data/moviebox/MovieBoxModels.kt`, `MovieBoxClient.kt`, `MovieBoxCatalogBridge.kt`, `MovieBoxHomeCategories.kt`) + `ResilientDns`.
2. **Import the newer UI/UX repo** (screens, components, theme, icons, animations, resources).
3. **Wire the 5 clean integration points** into the new UI's ViewModel & Screens:
   - `MovieBoxClient.init(ctx)` + `MovieBoxCatalogBridge.init(ctx)` in ViewModel `init`
   - Home top pill bar + `fetchHomeCatalog()` + `fetchTabOperating(2)` + curated `HomeCategoryTab` hubs
   - 100% MovieBox Anime tab (`AnimeFilterTab` + `channelId=1006` / `1`)
   - Official OTT `fetchPlatformPlaylist()` + Search `fetchEveryoneSearch()` / `fetchSearchRank()`
   - Unified Details (`fetchDetail` + `dubs`) & Native ExoPlayer (`MOVIEBOX_DIRECT` + `fetchPlaySources`)
4. **Compile & deliver a single clean Release APK** at `APK_DOWNLOAD/MaQi-Release.apk`.
