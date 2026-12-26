# CASTLE PROVIDER – COMPLETE TECHNICAL INTEGRATION SPECIFICATION

## Project

Integrate Castle as an independent movie, series and anime provider inside MaQi Android app.

- Existing app: MaQi
- Package: `com.maqi.app`
- Source APK analyzed: Filmy Flow
- Castle plugin ID: `js.hwnoucom`
- Castle plugin version: `1.2.0`
- Castle API host: `https://api.hwnou.com`
- Castle app package referenced by plugin: `com.external.castle`
- App version referenced: `2.1.3`
- Channel: `IndiaA`

> These are findings from static APK inspection, not proof that every endpoint is currently live or that playback has been tested.

## 1. Backend configuration

Base API: `https://api.hwnou.com`

Common request metadata referenced by the plugin includes `clientType`, `lang`, `channel`, `packageName`, `appMarket` and `mode`. Confirm which fields are required for each endpoint using authorized API documentation and permitted responses.

## 2. API endpoints found in the plugin

### Security key
`GET /v0.1/system/getSecurityKey/1`

Purpose indicated by the plugin: retrieve a security-key response.

### Home feeds
`GET /film-api/v2.1.1/category/home2`

Parameters referenced: `appMarket`, `locationId`, `mode`, `page`, `size`.

### Category pagination
`GET /film-api/v0.1/category/getCategoryContent`

Parameters referenced: `page`, `size`, `categoryId`, `orderType`, `mode`, `appMarket`.

### Search
`GET /film-api/v2.1.2/movie/searchByKeywordAndHighLight`

Parameters referenced: `keyword`, `mode`, `appMarket`.

### Movie and series details
`GET /film-api/v2.1.2/movie`

Parameter referenced: `movieId`.

### Video information
`POST /film-api/v2.0.7/movie/getVideo2`

Request fields referenced in the plugin:

- `appMarket`
- `woolUser`
- `isp`
- `useVipCdn`
- `movieId`
- `firstAccessTime`
- `episodeId`
- `isNewUser`
- `resolution`
- `mode`
- `clientType`
- `androidVersion`
- `networkType`
- `packageName`

These are observed field names, not a guarantee that every field is required or accepted. Use documented, authorized access only. Do not embed extracted private signing secrets or impersonate subscription entitlements.

## 3. Content categories

The plugin configures four home tabs:

| Category | Location ID |
|---|---:|
| Home | 1001 |
| Shows | 1002 |
| Movies | 1003 |
| Anime | 1069 |

Observed plugin defaults:
- Four feeds are requested independently and can be loaded in parallel.
- Initial page is `1`.
- Initial page size is `17`.
- Up to 12 sections are displayed per feed.
- Category pagination uses a page size of `30`.

Treat these as plugin defaults, not guaranteed backend limits.

## 4. Search functionality

Implement where supported:
- Movie search
- Series search
- Anime search
- Poster and title extraction
- Release year
- Content-type identification

Fields referenced include `id`, `title`, `movieType` and `publishTime`. The plugin retrieves missing poster/details information from the details endpoint.

## 5. Details and metadata

Map fields when present:
- Title
- Poster
- Background image
- Description
- Release year
- Genres
- Rating
- Content type
- Season information
- Runtime
- Language information

Fields referenced in the plugin include:
`coverVerticalImage`, `coverHorizontalImage`, `briefIntroduction`, `movieTypeName`, `seasonDescription`, `publishTime`, `tags`, `rating` and `episodes`.

Make fields nullable because responses may omit them.

## 6. Episode system

For series:
- Display seasons and episodes when returned.
- Preserve episode IDs as strings or lossless numeric identifiers.
- Show episode number and title when available.
- Use episode thumbnails when available.
- Keep movie ID and episode ID separate.
- Support individual episode selection.

For movies, use the episode identifier returned by the API when required for playback. Do not assume every movie uses the same episode-ID convention.

## 7. Streaming system

The plugin requests these resolution IDs:

| Quality label | Resolution ID |
|---|---:|
| 1080p | 3 |
| 720p | 2 |
| 480p | 1 |

Playback information endpoint:
`POST /film-api/v2.0.7/movie/getVideo2`

Response fields referenced:
- `videoUrl`
- `permissionDenied`
- `isPreview`
- `subtitles`
- `resolution`

Expected behavior:
1. Request playback information through authorized access.
2. Check whether a playable URL is returned.
3. Respect access restrictions and preview-only status.
4. Parse available subtitle tracks.
5. Return available streams to MaQi's existing player layer.
6. Show only qualities actually returned by the service.
7. Handle unavailable or expired streams gracefully.

Do not assume every title has all three resolutions. Do not hardcode temporary stream URLs.

## 8. Subtitle support

Subtitle fields referenced:
- `url`
- `title`
- `abbreviate`

Map these into MaQi's existing subtitle model. Support multiple tracks, language labels, subtitle selection and external subtitle loading where returned and compatible.

## 9. Response encryption

The inspected plugin contains logic for:
- Plain JSON response handling
- AES-128-CBC encrypted response handling
- Runtime security-key retrieval
- Cached security-key storage
- JSON parsing that avoids loss of large numeric IDs

For MaQi, implement response decoding only where authorized API documentation or credentials permit it. Do not copy private signing constants from a third-party APK, bypass access controls or defeat subscription restrictions.

## 10. Suggested MaQi architecture

Keep Castle independent from existing providers.

Suggested package: `data/source/castle/`

Suggested files:
- `CastleApi.kt`
- `CastleModels.kt`
- `CastleRepository.kt`
- `CastleMapper.kt`
- `CastleHomeProvider.kt`
- `CastleSearchProvider.kt`
- `CastleDetailProvider.kt`
- `CastleStreamProvider.kt`
- `CastleSubtitleProvider.kt`

Use the existing MaQi stack where possible:
- Kotlin
- Coroutines
- Ktor
- Kotlin Serialization
- Existing Media3 ExoPlayer integration

Reuse existing networking, caching, provider interfaces and playback infrastructure rather than duplicating them.

## 11. Player integration

Castle should use MaQi's existing native video player.

Requirements:
- HLS, DASH or MP4 handling based on the actual returned stream format
- Quality selection for available variants
- Subtitle selection
- Episode switching
- Loading and error states
- Playback progress persistence
- Expired/unavailable stream handling
- Required authorized request headers, if documented and returned legitimately

Do not create a separate WebView player.

## 12. Error handling

Handle:
- API unavailable
- Empty catalog
- Search returns no results
- Missing poster
- Missing episode ID
- Missing video URL
- Access denied
- Preview-only playback
- Missing subtitles
- Expired security key
- Network timeout
- Invalid or unexpected response

A failure in one category must not prevent other categories or providers from loading.

## 13. Integration rules

1. Do not modify the existing MovieBox backend.
2. Do not replace MaQi's current home architecture.
3. Add Castle as an independent provider.
4. Avoid duplicate titles when combining providers.
5. Preserve provider-specific IDs.
6. Never assume a Castle ID is a TMDB ID.
7. Do not hardcode temporary stream URLs.
8. Do not store private credentials in the APK.
9. Respect server-side access and subscription restrictions.
10. Follow MaQi's existing UI and design system.

## 14. Testing checklist

- [ ] Castle home loads.
- [ ] Shows tab loads.
- [ ] Movies tab loads.
- [ ] Anime tab loads.
- [ ] Search works.
- [ ] Details load.
- [ ] Episode lists load.
- [ ] Available quality options load.
- [ ] Authorized streams play.
- [ ] Subtitles load.
- [ ] Playback progress works.
- [ ] Error handling works.
- [ ] Existing MovieBox functionality remains unchanged.

## 15. Expected result

An independent Castle provider inside MaQi with four content categories, movie and series catalogs, anime catalog, search, metadata/details, episode navigation, available streaming qualities, subtitle integration and native Media3 playback.

## 16. Instructions for Antigravity

Before coding:
1. Inspect the actual MaQi repository.
2. Identify existing provider interfaces, networking layer, models, caching and player contracts.
3. Inspect the attached Filmy Flow APK, especially `assets/plugins/hwnoucom.js`, as a reference for the observed Castle integration.
4. Compare plugin request/response handling with authorized API behavior.
5. Produce a short implementation plan listing files to create or modify.

Then implement Castle as an isolated provider. Avoid rewriting unrelated modules.

Do not claim integration is complete until catalog responses, metadata, episodes and authorized playback have been tested on-device. Clearly report any endpoint that cannot be verified or accessed.
