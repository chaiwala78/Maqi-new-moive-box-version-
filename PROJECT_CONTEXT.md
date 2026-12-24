# MaQi Android App — Full Project Context

> Persistent architecture, UI/UX, backend, security, and backlog reference. Read this file after compaction or when resuming work so context is never lost.
> **Security rule:** Never store keystore passwords, Vercel/Cloudflare tokens, or API secrets in this file.

---

## 1. Identity & Current Build State
- **App Name:** `MaQi` | **Package:** `com.maqi.app` (source under `com.example.*`, wrapper `com.maqi.app.MaQiApplication`)
- **Current Version on Disk:** `versionCode = 8`, `versionName = "1.6"` (in `app/build.gradle.kts`)
- **SDK:** `minSdk = 24`, `compileSdk = 35`, `targetSdk = 35` | Kotlin + Jetpack Compose + Material 3 + Room + Media3 ExoPlayer + Firebase BOM
- **Status:** `v1.6` APK was built & signed (`APK_DOWNLOAD/MaQi-v1.6-Release.apk`, `9,470,626` bytes, SHA-256 `def41333196d516acb374a296b5ed8ab9997a86ae7a41266aba10135f8117c2b`), **but NOT released yet** — user wants more features/fixes finished before shipping the final `v1.6` OTA update.
- **Production Keystore Path:** `public/assets/aistudio/maqi-production.jks_b7758d1e.txt` (alias `maqi`, SHA-256 `CFB2095D5F69B054F0BF779157459D1990A86C0831FE1B3F15C2BB68B70A7448`, SHA-1 `1E4141B255E300296749AA2B2A7756CB3FCCA6F90`). Never modify `signingConfigs` in `app/build.gradle.kts` or `debug.keystore`.
- **Icons Constraint:** `app/libs/material-icons-slim.jar` is used instead of `material-icons-extended` to keep APK slim (~9 MB). Always verify any non-core icon exists in `material-icons-slim.jar` via `jar tf` before using (e.g., use `Icons.AutoMirrored.Filled.PlaylistAdd`, NOT `AddCircleOutline`).

---

## 2. UI / UX Design System
- **Visual Identity:** True OLED pitch-black cinematic streaming UI (`PureBlack #000000`, `DeepGrey #09090D`, `DarkCardGrey #101016`, `ObsidianCard #0B0B10`, subtle 10–16% white hairline borders).
- **Dynamic Character & Color Themes (`ui/theme/Theme.kt`):**
  - Default `WHITE` (Frost Minimalist `#FFFFFF`, `onPrimary = #09090B`), plus `CRIMSON/LUFFY (#E50914)`, `NEBULA/GOJO (#BD00FF)`, `JADE/TANJIRO (#00C853)`, `AZURE/SOLO (#00B0FF)`, `PHOENIX/NARUTO (#FF5722)`, `GOLD/SAITAMA (#FFD700)`, `ROSE/ANYA (#FF7BB0)`.
  - Persisted toggles in `AppThemeConfig` (`aniflux_profile_prefs`): `amoledBlack`, `blurTransparency` (default off for perf), `cardDepth`, `auroraMesh`, `animSpeed` (`off/fast/normal/smooth`), `navBarMode` (`CLASSIC/ADAPTIVE/ALWAYS_EXPANDED/ALWAYS_COMPACT`), `glassGlow`, `showLabels`, `haptic_feedback`.
- **Typography (`ui/theme/Type.kt`):** Local bundled `Mazzard H` (`Medium/SemiBold/Bold`) for hierarchy/body + `Plus Jakarta Sans` (`BadgeFontFamily` / `ModernGeometricFont`) for headings/badges.
- **Signature Motion & FX (`ui/components/`):**
  - `SplashScreen.kt`: Lottie (`maqi_splash_final.json`) + expanding orbital aperture ring morph exit (3.5s safety cap, tap-to-skip).
  - `MaQiMotionKit.kt`: `press3D`, `rememberDeviceTilt`, `captureContainerOrigin`, `MaQiVersionRing`, `MaQiMotion.duration()`.
  - `MaQiTopToast.kt`: Root-level Dynamic Island floating toast host (`zIndex(250f)`).
  - `MaQiPosterPeek` (`MaQiPosterPeekHost` at `zIndex(100f)`): Long-press poster peek preview across shelves.
  - `MaQiDetailHeaderKit.kt`: `maQiScrollAwayCover` + `MaQiDetailCollapsingTopBar`.
  - `MaQiHomeAtmosphere.kt`, `MaQiCardDepth.kt`, `MaQiVisualEffects.kt`, `LottieEmptyState.kt`, `ScrollToTopProgressButton.kt`.
- **Bottom Navigation Bar (`GlassmorphicBottomBar` in `MainActivity.kt`):** 4 tabs — `Home`, `Anime`, `Watchlist`, `Profile` (+ root-level `PersistentSearchBar` & dropdown).
- **Orientation:** Portrait locked globally (`ActivityInfo.SCREEN_ORIENTATION_PORTRAIT`); immersive sticky fullscreen + short-edges cutout managed inside `NativePlayerScreen`.

---

## 3. All Screens & Navigation Routes (`MainActivity.kt`)
| Route / Overlay | File | Purpose & UX Highlights |
|---|---|---|
| `Splash` | `SplashScreen.kt` | Lottie + orbital morph exit |
| `home` | `HomeScreen.kt` (1,756 L) | `PullToRefreshBox`, Hero carousel + overlaid `HomeHeroTextTabBar` (`Trending`, `Movies`, `Series`, `ShortTV`, `Kids`, `Indian`, `Hindi`, `Tamil`, `Telugu`), Continue Watching, OTT strip, Popular Mix squares, Tabbed Ranked Movies/Series, India Charts strip, Franchise/Collection shelves, Indian Stars strip, Fresh Drops stack, 3-col Most Trending infinite grid, Banner Ad slot |
| `anime` | `AnimeScreen.kt` (1,837 L) | Anime hero carousel, tabbed rankings, collection shelves, `AnimeFilterTab` (`ALL`), random picker peek |
| `search` | `SearchScreen.kt` (1,162 L) | Instant search, spell-correction `DidYouMeanBanner`, history, suggestions (`SearchSuggestionEngine`), zero-results **`Request "<query>"`** button (`ReportRequestDialog`), Banner Ad slot |
| `watchlist` | `WatchlistScreen.kt` (943 L) | `HorizontalPager` (`Movie` / `Series` / `Anime`), segmented `Pending / Completed` pill switcher, ash disintegration delete animation, progress bars |
| `profile` | `ProfileScreen.kt` (360 L) + `ui/screens/profile/*` | Account card, QR share (`ShareMaQiSheet` via ZXing), Watch Stats, Continue Watching strip, `ProfileAppearanceSheet`, `ProfileSettingsGroup` (Appearance, Haptics, **Request Movie / Anime**, User Guide, Telegram `@maQigc`, Developers, Terms, Privacy, Sign In/Out), Sub-screens (`DOWNLOADS`, `WATCH_HISTORY`, `DEVELOPERS`, `USER_GUIDE`) |
| `login` / `signup` | `LoginScreen.kt` / `SignUpScreen.kt` | Google Sign-In (`CredentialManager`) + Email/Auth + guest merge (`ProfileAuthBottomSheet` & `GuestSyncBottomSheet`) |
| `details/{animeId}` | `AnimeDetailsScreen.kt` (2,210 L) | TMDB/MovieBox rich details, collapsing header, Banner Ad |
| `anime_details/{animeId}?source={source}` | `AnimeWorkerDetailsScreen.kt` (2,291 L) | Anime/worker details, episodes, servers, Play Gate (`MaQiAdUnlockDialog`), Banner Ad |
| `ott_provider/{platformName}` | `OttProviderScreen.kt` | OTT brand catalog |
| `curated_collection/{collectionId}` | `CuratedCollectionScreen.kt` | Curated shelf list |
| `ranked_genre_movies/{genreId}?...` | `RankedGenreMoviesScreen.kt` | Ranked genre browse |
| `see_all` / `anime_more` | `SeeAllScreen.kt` / `AnimeMoreScreen.kt` | Paginated full lists |
| Fullscreen Overlay | `ShortTvReelsScreen.kt` (1,092 L) | Vertical swipe reels, ExoPlayer attached ONLY on settled page, auto-next/loop |
| Fullscreen Overlay | `NativePlayerScreen.kt` (3,407 L) | Media3 ExoPlayer (800ms instant start, 12–45s buffer), brightness/volume/seek gestures, screen lock, aspect ratio, speed, audio tracks, sidecar subtitles + style/delay customizer, PiP, Auto-Next Episode countdown, 6s buffering slow-stream `Retry / Switch` pill |
| Overlay | `DownloadsScreen.kt` (1,344 L) | `StorageTelemetryCard`, show-grouped completed episodes, in-progress rows with pause/resume/cancel, error modal retry |
| System Gates | `MainActivity.kt` | `OfflineOverlay`, `MandatoryUpdateScreen`, `MaintenanceScreen`, `AppUpdateDialog`, `AnnouncementDialog`, `GuestSyncBottomSheet`, `MaQiAdUnlockDialog` |

---

## 4. Data, Backend, Ads & Admin Ecosystem
- **State:** `AnimeViewModel.kt` (4,248 L — giant god-file) + `HomeViewModel.kt`.
- **Local DB:** Room `AnimeDatabase.kt` (`version = 5`) — **WARNING:** uses `.fallbackToDestructiveMigration()` (data loss risk on schema bump!).
- **Image Loading:** Coil configured in `MaQiApplication.createImageLoader()` with low-RAM detection (`isLowRamDevice || memoryClass <= 128`).
- **Networking & DNS:** OkHttp + `ResilientDns` (`1.1.1.1` / `8.8.8.8` DoH).
- **Content & Extractors (100% MovieBox India-powered catalog + playback):**
  - `data/moviebox/MovieBoxClient.kt` — Native OkHttp BFF with multi-mirror failover (`h5-api.aoneroom.com`, `h5.aoneroom.com`, `moviebox.ph`, `netfilm.world`), India IP/timezone routing (`Asia/Kolkata`, `en-IN`), guest cookie/JWT session bootstrap, clean-content guard (`isCleanPlayableSubject`), `Referer: https://netfilm.world/` for `hakunaymatata.com` HTTP 206 MP4/DASH streaming + `.srt/.vtt` subtitles.
    - *Mobile BFF primary + H5 fallback (rebuilt into Debug APK `49b8f7f2...`, final `v1.6` Release held back):*
      - `search()` calls `MovieBoxMobileBff.search()` (`search/v2`) FIRST (~1s on Indian 4G), with typo/suggest fallback + `rankResults()`.
      - `fetchDetail()` calls `MovieBoxMobileBff.fetchDetail()` FIRST (`subject-api/get` + `season-info` + `detail-rec`), fixing H5 `404` on `[Hindi]` dubs (`Loki [Hindi]` S1/S2 6+6 eps, `Naruto: Shippuden [Hindi]` S1 390 eps, real cast/trailer/dubs/recs).
      - `fetchStreamsAndSubtitles()` calls `MovieBoxMobileBff.fetchPlayInfoV2()` FIRST (`play-info/v2` + `get-stream-captions`, forwards `Cookie: <signCookie>` + `Referer`), fixing H5 `0 streams` and avoiding v1 `play-info` 23s/`824,720`-byte anti-leech decoy.
      - `parseStreamsFromJson()` fixed comma-separated `resolutions` parsing (`"1080,720,480"` → `maxOrNull()`) and filters decoy clips via `MovieBoxMobileBff.isDecoyStream()`.
  - `data/moviebox/MovieBoxMobileBff.kt` — Mobile BFF (`fetchHomeTabs`, `fetchTabOperating`, `postSubjectList`, `fetchSearchRank`, `fetchSearchSuggestions`, `ensureVisitorToken()` via `POST /wefeed-mobile-bff/user-api/visitor-login`, `executeAuthedJson()` auto-refresh on `401`/`441`, `search()` via `search/v2` with `perPage <= 20`, `fetchDetail()`, `fetchPlayInfoV2()`, `isDecoyStream()` blocking `macdn.aoneroom.com/other/` & 824 KB / 15–30s decoy clips) + remote mirror config (`applyRemoteConfig`).
  - `data/moviebox/MovieBoxCatalogBridge.kt` — Collision-free FNV-1a Int ID namespace (`1_000_000_000..1_899_999_999`) + `maqi_moviebox_subject_index_v1` persistence, title rebranding, deduplication, `sortDubsForIndia()`, `filterDetailRecommendations()`, `buildSeasonEpisodes()` cap bumped to `600`.
  - `data/moviebox/MovieBoxModels.kt` / `app/build.gradle.kts` / `NativePlayerScreen.kt` — Added `androidx-media3-exoplayer-dash:1.5.1`, `isDash` stream mapping, and explicit `MimeTypes.APPLICATION_MPD` / `APPLICATION_M3U8` in `buildConfiguredMediaItem()` (reads `streamType` from matching `StreamLink`).
  - `AnimeDetailsScreen.kt` — Keyed synopsis `remember` on `(anime.id, anime.displayTitle, anime.description)` to prevent stale synopsis leak across titles (e.g. Loki text leaking onto Naruto).
  - `AnimeViewModel.kt` / `SearchScreen.kt` — Fixed `"No Matches Found in Action"` by defaulting blank-query browse resets (`searchAnime("", null)` / Clear Filter) to `"Action"` instead of wiping `_searchResults` to `emptyList()`.
  - `data/moviebox/MovieBoxStreamBridge.kt` — Resolves MovieBox streams to `MOVIEBOX_DIRECT` player results.
  - `fetchStaffSubjects(staffId)`: Already wired via `MainActivity.kt:1008` → `AnimeViewModel.kt:881, 1236` (`openStaffFilmography`, with page-1 keyword search fallback); note H5-only for now.
  - `data/extractor/*`: `CoreAlpha`, `CoreBeta`, `CoreDelta`, `CoreGamma`, `CoreOmega`, `DirectStreamResolver`, `StreamExtractor`, `WebViewExtractorEngine` (note: `addJavascriptInterface` exposed on untrusted HTTP/HTTPS pages).
  - `data/downloader/*`: `DownloadManager`, `DownloadService` (foreground `dataSync`), `HlsDownloader` (byte-range resume + token refresh), `HlsParser`.
- **Security (`data/security/AppSecurityUtil.kt`):** XOR/SHA-256 masked endpoints, runtime Frida/Xposed/debuggable tamper guard, `Proxy.NO_PROXY` in release, `network_security_config.xml` trusts system CAs only in release (note: `cleartextTrafficPermitted="true"` is currently global).
- **Firebase & Auth (`maqi-f2c36`):** Auth, Firestore, Remote Config, Messaging (FCM), Crashlytics, Analytics, Perf, App Check (Play Integrity). Programmatic init via `FirebaseOptions.Builder()` in `ProfileSyncManager.kt` / `CrashlyticsManager.kt` (no `google-services.json` in repo). RTDB (`firebase-database`) is still used by `ProfileSyncManager.kt:710-727, 788-808` (`users/{uid}`) — note `AnimeViewModel.listenToCustomConfigs()` (`:4245`, `configs/heroCarousel`) is currently private & uncalled.
- **Firestore Rules (`firestore.rules`):** Strict default-deny. Open validated `create` on `user_reports`, `playback_errors`, `search_events`, plus open `create`/`update` on `app_devices` (legacy) and `fcm_tokens`; public `read` on `app_config`, `configs`, `content_overrides`, `broadcast_notifications`; single-doc `get` on `banned_devices/{id}`; user-scoped `/users/{uid}/**`; admin email whitelist.
- **Cloudflare Workers (`cloudflare_worker/`, subdomain `*.jojo219884.workers.dev`, account `jojo219884@gmail.com`):**
  - `maqi-moviebox` (`https://maqi-moviebox.jojo219884.workers.dev`) — `moviebox-worker.js` catalog/stream proxy + `/health` (used by `admin-web` `/api/moviebox`; Android mostly calls MovieBox directly).
  - `edge-pulse-94m2k` (`https://edge-pulse-94m2k.jojo219884.workers.dev`) — `telemetry-worker.js` HMAC-verified `/ping`, `/metrics`, `/health`, `DELETE /device/:id` (D1 metrics).
  - Note: `ANIME_DEPLOY_GUIDE.md` mentions an old `maqi-anime-edge` placeholder, not in active `WORKER_FLEET`.
- **Admin Panel (`admin-web/`, live at `https://vlt-ops-237973.vercel.app`):**
  - Always build with `NODE_ENV=production npm --prefix admin-web run build` (avoids `jsxDEV` HTTP 500).
  - Routes: `/`, `/inbox`, `/overrides`, `/notifications`, `/app-config` (Ads & Monetization + OTA Update), `/sections`, `/banners`, `/providers`, `/tools`, `/edge-control`, `/security`, `/telemetry`, `/analytics`, `/users`, `/settings`.
- **Monetization (`data/ads/AdConfigManager.kt` & `ui/components/AdComponents.kt`):**
  - Pre-seeded & Admin-remote-controlled **Adsterra Direct + Monetag Direct + Adsterra 320x50 Banner**.
  - Sandboxed `MaQiAdUnlockDialog` (zero `@JavascriptInterface`, no file/content access, downloads blocked, non-HTTP intents blocked, load-aware countdown with 7s cap, fallback rotation, fail-open).
  - `MaQiBannerAdSlot` on Home, Search, Details, WorkerDetails (auto-retry on `ON_RESUME`, max 3 retries).
  - Offline downloads are 100% ad-free.

---

## 5. Status of App-Wide Audit Fixes (2026-12-24)
### Fixed in Latest Debug APK (`APK_DOWNLOAD/MaQi-v1.6-Debug.apk`)
1. **Deep link / FCM safety (`MainActivity.kt`):** Route whitelist (`home/anime/watchlist/profile/search/login/signup`) + `runCatching` `safeNavigate` with `launchSingleTop`.
2. **Offline DASH guard (`HlsDownloader.kt`, `DownloadOptionsBottomSheet.kt`):** Fails fast with clear message on `.mpd` DASH manifests instead of corruptly saving XML; skips `HlsParser` on `.mpd`.
3. **Fake local login removed (`ProfileSyncManager.kt`):** Removed `performLocalSimulation()` (`local_<hash>`); returns real error when Google ID token is missing.
4. **Crashlytics PII removed (`ProfileSyncManager.kt`):** Breadcrumb now logs `uid` only (no raw email).
5. **Room migration safety (`AnimeDatabase.kt`):** Replaced `.fallbackToDestructiveMigration()` with `.fallbackToDestructiveMigrationOnDowngrade()`.
6. **Coroutine bug fixed (`AnimeCatalogRepository.kt`):** Changed `CoroutineScope(Dispatchers.IO).run` → `CoroutineScope(SupervisorJob() + Dispatchers.IO).launch`.
7. **`AppOpsManager` wired end-to-end:** Device ban overlay (`MainActivity.kt`), stream overrides (`MovieBoxStreamBridge.kt`), hidden content filtering + search event logging (`AnimeViewModel.kt`), playback error telemetry + **Report Broken Stream** dialog (`NativePlayerScreen.kt`).
8. **Player & Reels polish (`NativePlayerScreen.kt`, `ShortTvReelsScreen.kt`, `AnimeWorkerDetailsScreen.kt`, `AnimeScreen.kt`):** Explicit `streamType` (`dash`/`hls`) at all switch/retry/reels call sites; removed fake hardcoded `Hindi/English/Japanese` audio fallback; fixed `AnimeWorkerDetailsScreen` synopsis `remember` key; removed `ReferenceVideoData.ReferenceFeaturedList` mock fallbacks.
9. **Partial season episodes (`MovieBoxModels.kt`, `MovieBoxMobileBff.kt`, `MovieBoxClient.kt`, `MovieBoxCatalogBridge.kt`):** Parses `allEp` comma list for partial seasons.
10. **Hindi strings parity (`res/values-hi/strings.xml`):** 103/103 synced (`title_request_content`, `subtitle_request_content` added).
11. **WebView & Deps (`WebViewExtractorEngine.kt`, `app/build.gradle.kts`):** Blocks non-HTTP(S) schemes before attaching JS bridge / navigation; commented out unused `logging-interceptor`.

### Intentionally Deferred (Architectural / Low-Risk Follow-ups)
- `network_security_config.xml` global `cleartextTrafficPermitted="true"` (kept until all HTTP fallback CDNs are verified HTTPS-only).
- `AndroidManifest.xml` `android:autoVerify="false"` (needs hosted `assetlinks.json` on `maqiii.web.app` first).
- Migrating `fetchStaffSubjects` / `fetchRankingList*` from H5 to Mobile BFF (needs exact verified Mobile BFF endpoint paths).
- Refactoring giant files (`AnimeViewModel.kt`, `NativePlayerScreen.kt`, `MovieBoxClient.kt`), migrating `firebase-database` (`heroCarousel`) to Firestore, and filling in empty `catch` blocks with structured logs.
- Final signed **`v1.6` Release APK** held back until user confirms after testing this Debug APK.

---

## 6. Build & Verification Notes
- **Container RAM Guard:** Before running `:app:assembleRelease`, check `ps -ef | grep java` and `free -m`; stop any orphaned `GradleDaemon`/`KotlinCompileDaemon` so ~10–11 GB is free.
- **Reliable Release Build:** Single `nohup` run with `--no-daemon --max-workers=2 -Dorg.gradle.jvmargs="-Xmx4g -XX:+UseG1GC" --console=plain` (takes ~7.5 min), polled in short ~60s loops.
- **Avoid unnecessary release builds** until the user finishes all queued `v1.6` changes!
- **Signing quirk (`app/build.gradle.kts:71-75`):** Release build silently falls back to `debugConfig` unless `keystore.properties` exists **AND** `System.getenv("STORE_PASSWORD") != null`. Also `debug.keystore` is not committed in repo (generate fresh or supply existing one if updating a debug install in-place).
- **MCP / Credentials handoff (2026-12-24):** User connects Cloudflare / Vercel via MCP plugins (loaded only on new conversation start). Release signing still requires `STORE_PASSWORD` and `KEY_PASSWORD` via secure prompt when building the final signed release APK. Never paste secrets in chat or commit them to this file.

---

## 7. Verified Full Codebase Audit & Action Plan (2026-12-24)
> Repo is confirmed **private** by user; keystore/secret cleanup in git history is deferred until explicitly requested.

### Step 1 — Critical Bugs & Data-Loss Fixes (Do FIRST)
1. **Downloads premature delete (`ui/screens/DownloadsScreen.kt:82-121`):** `LaunchedEffect(allDbDownloads)` runs before `DownloadManager.restorePersistedDownloads()` finishes, deleting `PAUSED`/`QUEUED`/`FAILED` Room rows whose `state != "COMPLETED"`.
2. **Downloads folder collision (`data/downloader/HlsDownloader.kt:131-134`, `DownloadManager.kt:648-650`):** `dirName` omits `animeId` and `language` (unlike `generateDownloadId()`), causing Hindi+English or same-prefix titles to overwrite/corrupt/delete each other.
3. **DownloadService crashes & races (`data/downloader/DownloadService.kt`):**
   - `:108-120, 300-357`: `stopSelf()` on empty queue / null action / failed notif without calling `startForeground()` (`ForegroundServiceDidNotStartInTimeException`).
   - `:532`: `activeJobs.remove(downloadId)` without job identity check (rapid Pause→Resume evicts new job).
   - `:230, 629`: notification Resume uses `PendingIntent.getService()` (blocked on Android 12–15 after `STOP_FOREGROUND_DETACH`).
4. **Player bugs (`ui/player/NativePlayerScreen.kt`):**
   - `:463-532`: `trackSelector` & `audioEnhanceProcessor` lack `remember(result.url)` key, reused across `ExoPlayer` recreations on episode/dub switches.
   - `:3030-3037`: Error Retry resets position to `0`, doesn't clear `failedStreamLinkIds`/`selectedStreamLinkId`, and doesn't restore `result.headers`.
   - `:898-902` (and `ShortTvReelsScreen.kt:249`): `ON_RESUME` calls `exoPlayer.play()` even if manually paused or errored.
5. **AppOps overrides vanish after cold start (`data/ops/AppOpsManager.kt:72-73, 112-149`):** Saves `KEY_LAST_OVERRIDES_MS` without persisting `_overrides`, so DMCA hides & stream overrides disappear for 6h after restart.
6. **Fake Forgot Password (`ui/screens/LoginScreen.kt:580-587`):** Shows fake success Toast without calling `ProfileSyncManager.sendPasswordReset(...)`.
7. **Warm deep links / FCM intents dropped (`MainActivity.kt:236, 2177-2180`):** `LaunchedEffect(intent, intent?.data)` doesn't react to `setIntent()` in `onNewIntent()`.

### Step 2 — High-Impact App, ViewModel, Sync & MovieBox Fixes
- **ViewModel (`ui/viewmodel/AnimeViewModel.kt`):**
  - `:2785-2814`: `NetworkCallback` leak (unregister in `onCleared()`).
  - `:331, 386, 449, 3741, 3931`: Cancel previous in-flight jobs on rapid A→B navigation.
  - `:104-110, 4074-4081`: MovieBox anime missing from `continueWatchingAnime` (`isAnim = false` hardcoded).
  - `:4128-4156, 4196`: Series auto-marked `COMPLETED` after Ep 1 (`totalEpisodes = episodeNumber`).
  - `:3719-3739` (+ `MainActivity.kt:1394-1399, 1488-1493`): `switchMovieBoxDub` double-fetches and reads wrong `_selectedAnimeDetails` from `AnimeWorkerDetailsScreen`.
- **MovieBox (`data/moviebox/`):**
  - `MovieBoxClient.kt:221-234`: Cross-domain cookie leak fallback; `:2132` sends `Authorization: Bearer` unconditionally.
  - `MovieBoxMobileBff.kt:193-204`: Concurrent `401`/`441` `visitor-login` refresh thundering herd.
  - `MovieBoxClient.kt:1627-1631` etc.: `se/ep -> 0/0` fallback can return wrong episode; `:2674-2682` missing `\r\n` header sanitization; `:237-253` `by lazy` `httpClient` init order disables cache if called before `init()`.
  - `MovieBoxClient.kt:1213` & `MovieBoxMobileBff.kt:296, 353, 469, 518`: Empty `code=0` triggers unnecessary mirror/H5 retries.
  - `MovieBoxStreamBridge.kt:61-63, 94, 114`: `isSeries` computed before `fetchDetail()`; MovieBox `Referer` sent to arbitrary override URLs.
- **Sync, Room & Security:**
  - `FirestoreUserDataSyncManager.kt:161-242, 321-347`: Unchunked `WriteBatch` fails >500 items; `:596-612` sign-out doesn't cancel in-flight jobs.
  - `ProfileSyncManager.kt:655`: `loginWithGoogle()` overwrites cloud profile with guest defaults before `fetchProfileOnce()`; `:164-171` trusts `is_logged_in` pref when `currentUser == null`; `:343` `"display_name"` vs `"user_name"`; `:710-727` RTDB callbacks vs Firestore.
  - `data/local/AnimeDatabase.kt:10, 27`: Room v5 has zero `Migration` objects (next schema bump will crash).
  - `data/downloader/HlsDownloader.kt:460-485, 851-856, 1017-1019`: Mid-download token refresh broken; non-Range `isStreamHls()` OOM risk; encrypted/fMP4 HLS remote URIs.
  - `data/extractor/WebViewExtractorEngine.kt:125-148`: JS bridge exposed on untrusted HTTP/HTTPS pages + mixed content.
  - `data/AppUpdateService.kt:312, 527-534, 563-592`: Allows `http://`, OOM `readText()` fallback, no signing cert/SHA-256 check.
- **UI & Build Polish:**
  - `DownloadOptionsBottomSheet.kt:198, 317, 344-348, 832`: Fake 1080/720/480 rows on extraction error, IO-thread state write.
  - Main-thread `File.exists()` in Compose (`DownloadsScreen`, `DownloadOptionsBottomSheet`, `AnimeDetailsScreen`, `AnimeWorkerDetailsScreen`).
  - Duplicate Lazy key risks bypassing `DuplicateSafeLazyKeys` (`AnimeWorkerDetailsScreen`, `AnimeDetailsScreen`, `DownloadOptionsBottomSheet`, `NativePlayerScreen`, `HomeScreen`, `HomeMovieBoxTabsUI`).
  - `MainActivity.kt:1077-1079, 1619, 1665, 1762-1764`: Double `URLDecoder.decode` / `+` handling.
  - `ShortTvReelsScreen.kt`: Unbounded caches, missing `onRelease = { it.player = null }`, no resume/subtitle toggle/speed/report dialog.
  - `DownloadsScreen.kt:146, 242`: "Auto-delete watched" toggle is persisted but never read.
  - `SearchScreen.kt:798-818`: Re-animates rows to alpha `0f` on updates.

### Step 3 — Admin Panel, Workers & Infra Mismatches
- **Admin ↔ Android mismatch:** `admin-web` `/sections`, `/banners`, `/providers` write Firestore `configs/admin_panel`, which Android never reads.
- **Notifications:** `admin-web` `sendBroadcastNotification` only writes Firestore doc (no FCM v1 sender; Android polls every 6h). `scheduled_notifications` has no cron/worker dispatcher.
- **`admin-web/src/lib/server-auth.ts`:** `ephemeralSigningKey`, `/api/auth/claim` state, and rate-limit buckets are in-memory (reset on serverless cold start).
- **`admin-web` minor bugs:** `APP_UPDATE_DEFAULTS` stale (`v1.3` / `code 4`), `unbanDeviceOrUser` sanitize mismatch (`firebase-ops.ts:206 vs 225`), full-collection reads for `.size` (use `getCountFromServer()`), `ADMIN_EMAILS.slice(0,3)` drops `chaiwala@gmail.com`, `store.ts` writes unread localStorage.
- **`cloudflare_worker/`:** `wrangler.toml:2` sets `main = "worker.js"` (missing); no nonce replay protection in either worker; `moviebox-worker.js:858-890` `handleStreamProxy` lacks URL allowlist and forwards raw `Set-Cookie`; `server.cjs` stale (`v1.2`).
- **`firestore.rules`:** Open-create spam/quota risk on `user_reports`, `playback_errors`, `search_events`, `app_devices`, `fcm_tokens`.
- *(Note: repo security items — committed `.jks` keystores, default `APP_SECURITY_KEY`, `.gitignore` rules — deferred because repo is private.)*

### Do NOT Break (Key Contracts & Constraints)
- **`app/libs/material-icons-slim.jar`:** Verify any non-core icon exists in the slim jar before using.
- **`strings.xml` & `values-hi/strings.xml`:** Keep 103/103 key parity.
- **Worker HMAC contract:** Headers `X-Maqi-App-Token`, `X-Maqi-Ts`, `X-Maqi-Nonce` (hex `/^[a-f0-9]{8,64}$/i` for telemetry), `X-Maqi-Sig` (`${ts}:${nonce}:${METHOD}:${normalizedPath}`); block browser UAs / `Sec-Fetch-*`.
- **Firestore / Remote Config exact paths & keys:** `app_config/global` (28 keys asserted by `admin-web/src/test/remote-config.test.ts`), `app_config/update`, `app_config/ads`, `content_overrides`, `banned_devices/{id}`, `user_reports`, `playback_errors`, `search_events`, `broadcast_notifications`.
- **Android invariants:** `HomeViewModel` typealias, `MovieBoxCatalogBridge` ID namespace & dedup, `MovieBoxMobileBff` `x-tr-signature` & `isDecoyStream()`, `DuplicateSafeLazyKeys`, `ContinueWatchingActionSheet`, `onStarClick` → `openStaffFilmography`, `ReportRequestDialog` → `user_reports`, `MaQiAudioEnhanceProcessor`, `PipManager`, `AD_ID` manifest removals.
