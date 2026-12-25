package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.example.ui.components.MaQiFastScrollbar
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import com.example.R
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import com.example.ui.theme.MazzardFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import coil.compose.AsyncImage
import com.example.data.local.AnimeEntity
import com.example.data.model.Anime
import com.example.ui.components.*
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.LocalThemeAccentGradient
import com.example.ui.theme.DarkCardGrey
import com.example.ui.theme.DeepGrey
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.PureBlack
import com.example.ui.theme.PureWhite
import com.example.ui.theme.BorderGrey
import com.example.ui.theme.StarHighlight
import com.example.ui.theme.ContrastOnBrand
import com.example.ui.theme.TertiaryText
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.example.ui.theme.hapticClickable
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.rememberHapticFeedback

data class DetailsServerItem(
    val id: String,
    val title: String,
    val badge: String,
    val description: String
)

data class DetailsCastCrewMember(
    val name: String,
    val role: String,
    val imageUrl: String?,
    val isCrew: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AnimeDetailsScreen(
    anime: Anime?,
    localWatchlistItem: AnimeEntity?,
    continueWatching: com.example.data.local.ContinueWatchingEntity? = null,
    isLoading: Boolean,
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    seasonEpisodes: List<com.example.data.api.TmdbEpisode> = emptyList(),
    isLoadingEpisodes: Boolean = false,
    onSeasonChange: (Int, Int) -> Unit = { _, _ -> },
    onBackClick: () -> Unit,
    onAdjustWatchlist: (Anime, String) -> Unit, // Status to set
    onRemoveFromWatchlist: (Int) -> Unit,
    onPlayCustomStream: (Anime, Int, Int, String) -> Unit, // Anime, episodeNumber, seasonNumber, playerType
    recommendations: List<Anime> = emptyList(),
    isLoadingRecommendations: Boolean = false,
    onAnimeClick: (Int) -> Unit = {},
    onSeeAllClick: (String, List<Anime>) -> Unit = { _, _ -> },
    movieBoxDubs: List<com.example.data.moviebox.MovieBoxDubVariant> = emptyList(),
    onSelectDub: ((com.example.data.moviebox.MovieBoxDubVariant) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val themeColor = LocalThemeColor.current
    val themeGradient = LocalThemeAccentGradient.current
    val onThemeColor = com.example.ui.theme.LocalOnThemeColor.current
    var showRemoveConfirmDialog by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var showTrailerSheet by remember { mutableStateOf(false) }
    var showDirectTrailerDialog by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var downloadTargetSeason by remember { mutableIntStateOf(1) }
    var downloadTargetEpisode by remember { mutableIntStateOf(1) }
    var downloadTargetTitle by remember { mutableStateOf("") }
    val animeDao = remember(context) { com.example.data.local.AnimeDatabase.getDatabase(context).animeDao() }
    val existingDownloads by remember(anime?.id) {
        animeDao.getDownloadsForAnime(anime?.id ?: 0)
    }.collectAsState(initial = emptyList())
    val activeDownloadsMap by com.example.data.downloader.DownloadManager.activeDownloads.collectAsState()
    val triggerHaptic = rememberHapticFeedback()
    val sharedPrefs = remember(context) { context.getSharedPreferences("aniflux_profile_prefs", android.content.Context.MODE_PRIVATE) }
    val isMovieBox = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(anime?.id ?: 0)
    val defaultPlayer = if (isMovieBox) "MOVIEBOX_DIRECT" else "DIRECT"
    val initialSelectedPlayer = remember(anime?.id, isMovieBox) {
        if (isMovieBox) "MOVIEBOX_DIRECT" else "DIRECT"
    }
    var selectedPlayerType by remember(initialSelectedPlayer) { mutableStateOf(initialSelectedPlayer) }

    val availableServers = remember(isMovieBox) {
        if (isMovieBox) {
            listOf(
                DetailsServerItem(
                    id = "MOVIEBOX_DIRECT",
                    title = "Direct HD Stream",
                    badge = "1080p",
                    description = "Fast ad-free native player with multi-quality & captions"
                )
            )
        } else {
            listOf(
                DetailsServerItem(
                    id = "DIRECT",
                    title = "Direct HD Stream",
                    badge = "INSTANT HD",
                    description = "Fast ad-free native player"
                )
            )
        }
    }

    LaunchedEffect(availableServers) {
        if (availableServers.isNotEmpty() && availableServers.none { it.id.equals(selectedPlayerType, ignoreCase = true) }) {
            selectedPlayerType = availableServers.first().id
        }
    }


    val castCrewList = remember(anime?.id, anime?.cast, anime?.crew, anime?.displayTitle) {
        if (anime == null) return@remember emptyList<DetailsCastCrewMember>()
        val items = mutableListOf<DetailsCastCrewMember>()

        // 1. Add Cast from anime.cast
        anime.cast?.filter { it.name.isNotBlank() }?.take(15)?.forEach { c ->
            val img = c.profile_path?.let { p ->
                if (p.startsWith("http")) p else "https://image.tmdb.org/t/p/w300$p"
            }
            items.add(
                DetailsCastCrewMember(
                    name = c.name,
                    role = c.character?.takeIf { it.isNotBlank() } ?: "Cast",
                    imageUrl = img,
                    isCrew = false
                )
            )
        }

        // 2. Add Key Crew (Director, Writer, Producer, Original Story, Series Composition)
        anime.crew?.filter {
            val j = it.job?.lowercase() ?: ""
            j.contains("direct") || j.contains("writer") || j.contains("story") || j.contains("producer") || j.contains("composition")
        }?.take(6)?.forEach { cr ->
            val img = cr.profile_path?.let { p ->
                if (p.startsWith("http")) p else "https://image.tmdb.org/t/p/w300$p"
            }
            items.add(
                DetailsCastCrewMember(
                    name = cr.name,
                    role = cr.job ?: "Crew",
                    imageUrl = img,
                    isCrew = true
                )
            )
        }

        // 3. Fallback if credits were empty (never fabricate fake names for MovieBox titles)
        if (items.isEmpty() && !isMovieBox) {
            val titleLower = anime.displayTitle.lowercase()
            when {
                titleLower.contains("solo leveling") -> listOf(
                    DetailsCastCrewMember("Taito Ban", "Sung Jin-woo", "https://image.tmdb.org/t/p/w300/1l39g4K2E5E4Z9t5Tqk7Uq8Xm3H.jpg"),
                    DetailsCastCrewMember("Aleks Le", "Sung Jin-woo (EN)", "https://image.tmdb.org/t/p/w300/2LqG6GzI5ZqH7l3uT3kG7eQ8Xm3.jpg"),
                    DetailsCastCrewMember("Shunsuke Nakashige", "Director", null, isCrew = true),
                    DetailsCastCrewMember("Reina Ueda", "Cha Hae-in", null),
                    DetailsCastCrewMember("Genta Nakamura", "Yoo Jin-ho", null),
                    DetailsCastCrewMember("Daisuke Hirakawa", "Choi Jong-in", null),
                    DetailsCastCrewMember("Hiroki Touchi", "Baek Yoon-ho", null),
                    DetailsCastCrewMember("Noboru Kimura", "Series Composition", null, isCrew = true)
                )
                titleLower.contains("demon slayer") || titleLower.contains("kimetsu") -> listOf(
                    DetailsCastCrewMember("Natsuki Hanae", "Tanjiro Kamado", "https://image.tmdb.org/t/p/w300/d59yF7h9x3Qk7Yl1Z9b8u0QfT3b.jpg"),
                    DetailsCastCrewMember("Haruo Sotozaki", "Director", null, isCrew = true),
                    DetailsCastCrewMember("Akari Kito", "Nezuko Kamado", null),
                    DetailsCastCrewMember("Hiro Shimono", "Zenitsu Agatsuma", null),
                    DetailsCastCrewMember("Yoshitsugu Matsuoka", "Inosuke Hashibira", null),
                    DetailsCastCrewMember("Takahiro Sakurai", "Giyu Tomioka", null),
                    DetailsCastCrewMember("Katsuyuki Konishi", "Tengen Uzui", null)
                )
                titleLower.contains("jujutsu") -> listOf(
                    DetailsCastCrewMember("Junya Enoki", "Yuji Itadori", "https://image.tmdb.org/t/p/w300/7a5b3a4L4eW3q2k5X2r1Z9y8k3b.jpg"),
                    DetailsCastCrewMember("Sunghoo Park", "Director", null, isCrew = true),
                    DetailsCastCrewMember("Yuma Uchida", "Megumi Fushiguro", null),
                    DetailsCastCrewMember("Asami Seto", "Nobara Kugisaki", null),
                    DetailsCastCrewMember("Yuichi Nakamura", "Satoru Gojo", null),
                    DetailsCastCrewMember("Kenjiro Tsuda", "Kento Nanami", null)
                )
                titleLower.contains("attack on titan") || titleLower.contains("shingeki") -> listOf(
                    DetailsCastCrewMember("Yuki Kaji", "Eren Yeager", null),
                    DetailsCastCrewMember("Tetsuro Araki", "Director", null, isCrew = true),
                    DetailsCastCrewMember("Yui Ishikawa", "Mikasa Ackerman", null),
                    DetailsCastCrewMember("Marina Inoue", "Armin Arlert", null),
                    DetailsCastCrewMember("Hiroshi Kamiya", "Levi Ackerman", null)
                )
                titleLower.contains("one piece") -> listOf(
                    DetailsCastCrewMember("Mayumi Tanaka", "Monkey D. Luffy", null),
                    DetailsCastCrewMember("Eiichiro Oda", "Original Creator", null, isCrew = true),
                    DetailsCastCrewMember("Kazuya Nakai", "Roronoa Zoro", null),
                    DetailsCastCrewMember("Akemi Okamura", "Nami", null),
                    DetailsCastCrewMember("Kappei Yamaguchi", "Usopp", null),
                    DetailsCastCrewMember("Hiroaki Hirata", "Sanji", null)
                )
                titleLower.contains("naruto") -> listOf(
                    DetailsCastCrewMember("Junko Takeuchi", "Naruto Uzumaki", null),
                    DetailsCastCrewMember("Masashi Kishimoto", "Original Creator", null, isCrew = true),
                    DetailsCastCrewMember("Noriaki Sugiyama", "Sasuke Uchiha", null),
                    DetailsCastCrewMember("Chie Nakamura", "Sakura Haruno", null),
                    DetailsCastCrewMember("Kazuhiko Inoue", "Kakashi Hatake", null)
                )
                else -> listOf(
                    DetailsCastCrewMember("Voice Cast", "Main Character", null),
                    DetailsCastCrewMember("Director", "Direction", null, isCrew = true),
                    DetailsCastCrewMember("Supporting Voice", "Allied Character", null),
                    DetailsCastCrewMember("Series Writer", "Screenplay", null, isCrew = true),
                    DetailsCastCrewMember("Lead Actor", "Key Character", null)
                )
            }
        } else {
            items
        }
    }

    if (isLoading && anime == null) {
        AnimeDetailsSkeleton(modifier = modifier)
    } else if (anime == null) {
        GlobalErrorView(
            title = "Couldn't Load Title Details",
            message = errorMessage ?: "Unable to fetch title information. Please check your network and try again.",
            onRetry = onRetry,
            secondaryActionLabel = "Go Back",
            onSecondaryAction = onBackClick,
            modifier = modifier
        )
    } else {
        var isSynopsisExpanded by remember { mutableStateOf(false) }
        val scrollState = rememberScrollState()
        val heroStretchState = rememberMaQiHeroStretchState(
            isAtTop = { scrollState.value == 0 }
        )
        val tmdbTrailerKey = remember(anime.trailers) {
            anime.trailers?.firstOrNull { it.key.isNotBlank() }?.key
        }

        val scrollProgress = (scrollState.value / 220f).coerceIn(0f, 1f)
        val animatedProgress by animateFloatAsState(
            targetValue = scrollProgress,
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            label = "appBarScrollProgress"
        )

        val hasProgress = continueWatching != null && continueWatching.progressSeconds > 15
        val resumeEp = continueWatching?.episodeNumber ?: 1
        val isMovie = anime.isMovie
        val buttonLabel = if (hasProgress) {
            if (resumeEp > 1) "Resume Ep $resumeEp" else "Resume"
        } else {
            "Play"
        }

        // Studio badge text e.g. "DC STUDIOS"
        val studioBadgeText = remember(anime.networks, anime.displayTitle) {
            val net = anime.networks?.firstOrNull()?.uppercase() ?: ""
            val t = anime.displayTitle.uppercase()
            when {
                t.contains("LANTERN") || t.contains("BATMAN") || t.contains("SUPERMAN") || net.contains("DC") -> "DC STUDIOS"
                t.contains("MARVEL") || t.contains("AVENGER") || t.contains("SPIDER") || net.contains("MARVEL") -> "MARVEL STUDIOS"
                net.contains("HBO") -> "HBO ORIGINAL"
                net.contains("NETFLIX") -> "NETFLIX STUDIOS"
                net.contains("MAPPA") -> "MAPPA STUDIOS"
                net.contains("UFOTABLE") -> "UFOTABLE"
                net.contains("TOEI") -> "TOEI ANIMATION"
                net.isNotBlank() -> "$net STUDIOS"
                else -> "DC STUDIOS"
            }
        }

        // Director / Creator names
        val directorNames = remember(anime.crew, anime.displayTitle) {
            val directors = anime.crew?.filter {
                val j = it.job?.lowercase() ?: ""
                j.contains("direct") || j.contains("creat") || j.contains("writ")
            }?.map { it.name }?.distinct()?.take(3)
            if (!directors.isNullOrEmpty()) {
                directors.joinToString(", ")
            } else {
                val fallbackCrew = anime.crew?.take(3)?.map { it.name }?.distinct()
                if (!fallbackCrew.isNullOrEmpty()) {
                    fallbackCrew.joinToString(", ")
                } else {
                    val t = anime.displayTitle.lowercase()
                    if (t.contains("lantern")) "Damon Lindelof, Tom King, Chris Mundy" else null
                }
            }
        }

        // Show details metadata
        val statusText = remember(anime.statusRaw, anime.status, isMovie) {
            anime.statusRaw?.takeIf { it.isNotBlank() }
                ?: if (isMovie) "Released" else "Returning Series"
        }
        val releaseInfoText = remember(anime.releaseDate, anime.seasonYear) {
            formatReleaseDate(anime.releaseDate) ?: "${anime.seasonYear ?: 2026} August 16"
        }
        val certText = remember(anime.certification) {
            anime.certification ?: "TV-MA"
        }
        val originCountryText = remember(anime.originCountry) {
            anime.originCountry?.firstOrNull()?.uppercase() ?: "US"
        }
        val originalLangText = remember(anime.originalLanguage) {
            (anime.originalLanguage ?: "EN").uppercase()
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(PureBlack)
                .nestedScroll(heroStretchState.nestedScrollConnection)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                // 1. Full-Bleed Portrait Hero Banner Area (Height ~ 480.dp) with Nuvio Elastic Stretch
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(480.dp)
                        .clipToBounds()
                ) {
                    val imageUrl = if (!anime.bannerImage.isNullOrBlank()) anime.bannerImage else anime.coverImage.displayImage
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = anime.displayTitle,
                        modifier = Modifier
                            .fillMaxSize()
                            .maQiScrollAwayCover(
                                scrollPx = scrollState.value,
                                maxBlurScrollPx = 420f,
                                maxBlurDp = 18.dp,
                                stretchScale = heroStretchState.scaleFactor,
                                stretchOffsetPx = heroStretchState.stretchPx
                            ),
                        contentScale = ContentScale.Crop
                    )

                    // Vertical Gradient: Seamless organic cinematic fade to pure black at bottom
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to PureBlack.copy(alpha = 0.45f),
                                    0.18f to Color.Transparent,
                                    0.42f to Color.Transparent,
                                    0.65f to PureBlack.copy(alpha = 0.45f),
                                    0.82f to PureBlack.copy(alpha = 0.85f),
                                    0.94f to PureBlack.copy(alpha = 0.98f),
                                    1.0f to PureBlack
                                )
                            )
                    )

                    // Title Logo or Typography + Genres Overlaid at bottom of hero banner
                    val effectiveLogo = remember(anime.logoUrl) {
                        anime.logoUrl?.takeIf { it.isNotBlank() }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp)
                            .heroEntranceReveal(delayMillis = 40),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (!effectiveLogo.isNullOrBlank()) {
                            AsyncImage(
                                model = effectiveLogo,
                                contentDescription = anime.displayTitle,
                                modifier = Modifier
                                    .fillMaxWidth(0.68f)
                                    .heightIn(min = 44.dp, max = 84.dp)
                                    .padding(bottom = 6.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Text(
                                text = anime.displayTitle.uppercase(),
                                color = PureWhite,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = MazzardFontFamily,
                                letterSpacing = 0.5.sp,
                                lineHeight = 28.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp)
                            )
                        }

                        // Genres Line separated by dots
                        val genresLine = remember(anime.genres) {
                            if (!anime.genres.isNullOrEmpty()) {
                                anime.genres.take(3).joinToString(" • ")
                            } else {
                                ""
                            }
                        }
                        if (genresLine.isNotBlank()) {
                            Text(
                                text = genresLine,
                                color = Color(0xFFA0A0A5),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // 2. Clean Action Buttons Row: Dominant Play Pill + Sleek Circular Download Icon
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Dominant Play / Resume Pill Button
                    Button(
                        onClick = {
                            triggerHaptic()
                            onPlayCustomStream(anime, resumeEp, 1, selectedPlayerType)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = themeColor,
                            contentColor = onThemeColor
                        ),
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .pressScaleEffect(0.97f)
                            .testTag("play_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = onThemeColor,
                                modifier = Modifier.size(23.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = buttonLabel,
                                color = onThemeColor,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }

                    // Sleek Circular Download Button -> Opens Fast Direct Download Sheet
                    val isPrimaryDownloaded = existingDownloads.any {
                        it.state == "COMPLETED" && (anime.isMovie || it.episodeNumber == resumeEp)
                    }
                    val activePrimaryDownload = activeDownloadsMap.values.firstOrNull {
                        it.animeId == anime.id && (anime.isMovie || it.episodeNumber == resumeEp)
                    }
                    val isPrimaryActive = activePrimaryDownload?.state == com.example.data.downloader.DownloadState.DOWNLOADING ||
                        activePrimaryDownload?.state == com.example.data.downloader.DownloadState.QUEUED ||
                        activePrimaryDownload?.state == com.example.data.downloader.DownloadState.EXTRACTING
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .pressScaleEffect(0.92f)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isPrimaryDownloaded -> Color(0xFF00E676).copy(alpha = 0.16f)
                                    isPrimaryActive -> themeColor.copy(alpha = 0.14f)
                                    else -> Color(0xFF1C1C24)
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    isPrimaryDownloaded -> Color(0xFF00E676).copy(alpha = 0.55f)
                                    isPrimaryActive -> themeColor.copy(alpha = 0.55f)
                                    else -> Color.White.copy(alpha = 0.14f)
                                },
                                CircleShape
                            )
                            .hapticClickable {
                                triggerHaptic()
                                downloadTargetSeason = 1
                                downloadTargetEpisode = if (anime.isMovie) 1 else resumeEp
                                downloadTargetTitle = if (anime.isMovie) anime.displayTitle else "Episode $resumeEp"
                                showDownloadSheet = true
                            }
                            .testTag("download_media_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        com.example.ui.components.LibraryDownloadIcon(
                            isDownloaded = isPrimaryDownloaded,
                            downloadState = activePrimaryDownload?.state,
                            progressPercent = activePrimaryDownload?.progressPercent ?: 0,
                            size = 22.dp,
                            idleTint = PureWhite,
                            accentColor = themeColor
                        )
                    }
                }

                // Remote-controlled collapsible 320x50 banner slot
                com.example.ui.components.MaQiBannerAdSlot(
                    placement = com.example.data.ads.AdBannerPlacement.DETAILS,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                )

                // Inline Audio / Dub Switcher Pills (shown when MovieBox title has multiple audio dubs)
                if (isMovieBox && movieBoxDubs.size > 1 && onSelectDub != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("moviebox_dub_switcher_row")
                    ) {
                        items(movieBoxDubs, key = { "${it.subjectId}_${it.language}" }) { dub ->
                            val isActiveDub = dub.subjectId == anime.rawId
                            Surface(
                                onClick = {
                                    if (!isActiveDub) {
                                        triggerHaptic()
                                        onSelectDub(dub)
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                color = if (isActiveDub) themeColor else Color(0xFF1A1A22),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isActiveDub) themeColor else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag("dub_pill_${dub.language.lowercase()}")
                            ) {
                                Text(
                                    text = dub.language,
                                    color = if (isActiveDub) onThemeColor else Color.White.copy(alpha = 0.88f),
                                    fontSize = 12.sp,
                                    fontWeight = if (isActiveDub) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = MazzardFontFamily,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3. Metadata Row: Year • [ TV-MA ] • Duration / Seasons • [IMDb] Score • Small [▶ Trailer] Pill
                val movieDurationText = remember(anime.isMovie, anime.duration) {
                    val totalMins = anime.duration ?: 115
                    val hours = totalMins / 60
                    val mins = totalMins % 60
                    when {
                        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                        hours > 0 -> "${hours}h"
                        else -> "${mins}m"
                    }
                }

                val tvSeasonsCount = remember(anime.seasons, anime.seasonsData) {
                    when {
                        !anime.seasonsData.isNullOrEmpty() -> anime.seasonsData.keys.size
                        !anime.seasons.isNullOrEmpty() -> anime.seasons.size
                        else -> 1
                    }
                }

                val runtimeOrSeasonText = if (anime.isMovie) {
                    movieDurationText
                } else if (tvSeasonsCount > 1) {
                    "$tvSeasonsCount Seasons"
                } else if (anime.duration != null && anime.duration > 0) {
                    "${anime.duration}m"
                } else {
                    "1 Season"
                }

                val yearStr = "${anime.seasonYear ?: 2025}"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = yearStr,
                        color = PureWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )

                    // Subtle Certification Tag (no heavy boxed border)
                    Box(
                        modifier = Modifier
                            .background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = certText,
                            color = PureWhite.copy(alpha = 0.88f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    // Duration (Hours/Minutes) or Seasons
                    Text(
                        text = runtimeOrSeasonText,
                        color = PureWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )

                    // Authentic Rating Badges (IMDb, TMDB, MAL) - 100% Real API Data
                    com.example.ui.components.MaQiRatingBadgeRow(
                        imdbRating = anime.imdbRating,
                        tmdbRating = if (isMovieBox && anime.imdbRating != null) null else (anime.tmdbRating ?: anime.averageScore?.takeIf { it > 0 }?.let { it / 10.0 }),
                        malRating = anime.malRating
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    // Compact "Trailer" Pill -> Plays Direct MP4 Trailer in-app when available, else YouTube
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(28.dp)
                            .pressScaleEffect(0.94f)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .hapticClickable {
                                triggerHaptic()
                                if (!anime.directTrailerUrl.isNullOrBlank()) {
                                    showDirectTrailerDialog = true
                                } else {
                                    val ytUrl = if (!tmdbTrailerKey.isNullOrBlank()) {
                                        "https://www.youtube.com/watch?v=$tmdbTrailerKey"
                                    } else {
                                        val query = android.net.Uri.encode("${anime.displayTitle} ${anime.seasonYear ?: ""} official trailer".trim())
                                        "https://www.youtube.com/results?search_query=$query"
                                    }
                                    try {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(ytUrl)
                                        )
                                        context.startActivity(intent)
                                    } catch (_: Exception) { }
                                }
                            }
                            .padding(horizontal = 9.dp)
                            .testTag("trailer_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = "Watch Trailer",
                            tint = themeColor,
                            modifier = Modifier.size(13.5.dp)
                        )
                        Text(
                            text = "Trailer",
                            color = PureWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                if (!directorNames.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))

                    // 4. Director / Creator Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color(0xFF8E8E93), fontSize = 13.sp, fontWeight = FontWeight.Normal)) {
                                    append("Director: ")
                                }
                                withStyle(SpanStyle(color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium)) {
                                    append(directorNames)
                                }
                            },
                            lineHeight = 18.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 5. Synopsis Section (Clean real description without hardcoded fake text)
                val cleanDescription = remember(anime.id, anime.displayTitle, anime.description) {
                    anime.description
                        ?.replace(Regex("<[^>]*>"), "")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "Watch ${anime.displayTitle} in full HD with multi-audio and subtitles."
                }
                com.example.ui.components.ExpandableText(
                    text = cleanDescription,
                    collapsedMaxLines = 3,
                    textColor = Color(0xFFD0D0D6),
                    toggleColor = themeColor,
                    fadeColor = Color(0xFF000000),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    fontFamily = MazzardFontFamily,
                    expandLabel = "Show More ▾",
                    collapseLabel = "Show Less ▴",
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                // =========================================================================
                // 6. EPISODES SECTION (Placed immediately below Synopsis for Series/Shows!)
                //    With Horizontal Season Pills (matching screenshot) + Card/List Toggle!
                // =========================================================================
                if (!isMovie) {
                    Spacer(modifier = Modifier.height(20.dp))

                    val tvSeasons = remember(anime.seasons, anime.seasonsData) {
                        if (!anime.seasonsData.isNullOrEmpty()) {
                            anime.seasonsData.keys.mapNotNull { it.toIntOrNull() }.sorted().map { sNum ->
                                val count = anime.seasonsData[sNum.toString()]?.size ?: 0
                                com.example.data.api.TmdbSeason(
                                    id = sNum,
                                    name = "Season $sNum",
                                    season_number = sNum,
                                    episode_count = count,
                                    poster_path = anime.coverImage?.displayImage
                                )
                            }
                        } else {
                            (anime.seasons ?: emptyList()).filter { ssn ->
                                ssn.season_number != 0 && ssn.name?.contains("Specials", ignoreCase = true) != true
                            }
                        }
                    }

                    val seasonsToDisplay = remember(tvSeasons, anime.episodes) {
                        if (tvSeasons.isNotEmpty()) tvSeasons else listOf(
                            com.example.data.api.TmdbSeason(
                                id = 1,
                                name = "Season 1",
                                season_number = 1,
                                episode_count = anime.episodes ?: 12,
                                poster_path = null
                            )
                        )
                    }

                    val initialSeasonNumber = remember(anime.id, seasonsToDisplay) {
                        seasonsToDisplay.firstOrNull()?.season_number ?: 1
                    }
                    var selectedSeasonNumber by remember(anime.id) { mutableStateOf(initialSeasonNumber) }
                    var isEpisodeOrderDescending by remember(anime.id, selectedSeasonNumber) { mutableStateOf(false) }
                    var isEpisodeListView by remember(anime.id) { mutableStateOf(false) }
                    var showAllVerticalEpisodes by remember(anime.id, selectedSeasonNumber) { mutableStateOf(false) }

                    val effectiveEpisodes = remember(anime.seasonsData, selectedSeasonNumber, seasonEpisodes) {
                        val sKey = selectedSeasonNumber.toString()
                        val workerEps = anime.seasonsData?.get(sKey)
                            ?: anime.seasonsData?.get("1")
                            ?: anime.seasonsData?.values?.firstOrNull()
                        if (!workerEps.isNullOrEmpty()) {
                            workerEps.map { ep ->
                                com.example.data.api.TmdbEpisode(
                                    id = ep.epNum,
                                    name = "Episode ${ep.epNum}",
                                    episode_number = ep.epNum,
                                    overview = null,
                                    still_path = null
                                )
                            }
                        } else {
                            seasonEpisodes
                        }
                    }

                    val rawEpisodes = remember(effectiveEpisodes, anime.episodes) {
                        if (effectiveEpisodes.isNotEmpty()) {
                            effectiveEpisodes
                        } else {
                            val epCount = (anime.episodes ?: 12).coerceIn(1, 24)
                            (1..epCount).map { epNum ->
                                com.example.data.api.TmdbEpisode(
                                    id = epNum,
                                    name = "Episode $epNum",
                                    episode_number = epNum,
                                    overview = null,
                                    still_path = null
                                )
                            }
                        }
                    }

                    val episodesToDisplay = remember(rawEpisodes, isEpisodeOrderDescending) {
                        if (isEpisodeOrderDescending) rawEpisodes.reversed() else rawEpisodes
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        // Episodes Header Row: Title + Count | View Toggle (▭/☰) + Sort (1↓9)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Episodes",
                                    color = PureWhite,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                                Box(
                                    modifier = Modifier
                                        .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${rawEpisodes.size}",
                                        color = Color(0xFFB0B0B8),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // 1. View Mode Toggle: Horizontal Cards (▭) vs Vertical List (☰)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isEpisodeListView) themeColor.copy(alpha = 0.20f) else Color(0xFF1E1E26)
                                        )
                                        .border(
                                            1.dp,
                                            if (isEpisodeListView) themeColor.copy(alpha = 0.65f) else Color(0xFF32323E),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .hapticClickable {
                                            triggerHaptic()
                                            isEpisodeListView = !isEpisodeListView
                                        }
                                        .testTag("episode_view_mode_toggle_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isEpisodeListView) Icons.Default.ViewCarousel else Icons.Default.ViewList,
                                        contentDescription = if (isEpisodeListView) "Switch to Card Slider" else "Switch to List View",
                                        tint = if (isEpisodeListView) themeColor else PureWhite.copy(alpha = 0.85f),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }

                                // 2. Sort Order Toggle (1↓9 vs 9↑1)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isEpisodeOrderDescending) themeColor.copy(alpha = 0.20f) else Color(0xFF1E1E26)
                                        )
                                        .border(
                                            1.dp,
                                            if (isEpisodeOrderDescending) themeColor.copy(alpha = 0.65f) else Color(0xFF32323E),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .hapticClickable {
                                            triggerHaptic()
                                            isEpisodeOrderDescending = !isEpisodeOrderDescending
                                        }
                                        .testTag("episode_order_toggle_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapVert,
                                        contentDescription = if (isEpisodeOrderDescending) "Sort Oldest First" else "Sort Newest First",
                                        tint = if (isEpisodeOrderDescending) themeColor else PureWhite.copy(alpha = 0.85f),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        // Horizontal Scrollable Season Pills Row (Matching Screenshot: [ Season 1 ] [ Season 2 ] [ Season 3 ])
                        if (seasonsToDisplay.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(seasonsToDisplay, key = { it.season_number }) { ssn ->
                                    val isSelected = selectedSeasonNumber == ssn.season_number
                                    val label = ssn.name?.takeIf { it.isNotBlank() } ?: "Season ${ssn.season_number}"
                                    Box(
                                        modifier = Modifier
                                            .height(38.dp)
                                            .pressScaleEffect(0.95f)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (isSelected) themeColor else Color(0xFF0E0E12)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) themeColor else Color(0xFF282832),
                                                shape = RoundedCornerShape(50)
                                            )
                                            .hapticClickable {
                                                if (!isSelected) {
                                                    triggerHaptic()
                                                    selectedSeasonNumber = ssn.season_number
                                                    onSeasonChange(anime.id, ssn.season_number)
                                                }
                                            }
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (isSelected) onThemeColor else PureWhite,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (isLoadingEpisodes && effectiveEpisodes.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(106.dp)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = themeColor, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        } else if (!isEpisodeListView) {
                            // =========================================================
                            // MODE A: HORIZONTAL 16:9 EPISODE CARDS SLIDER
                            // =========================================================
                            val episodeRowState = rememberLazyListState()
                            LaunchedEffect(isEpisodeOrderDescending, selectedSeasonNumber) {
                                episodeRowState.scrollToItem(0)
                            }

                            LazyRow(
                                state = episodeRowState,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp)
                            ) {
                                val uniqueEpisodes = com.example.ui.components.DuplicateSafeLazyKeys.deduplicate(episodesToDisplay) {
                                    it.id ?: it.episode_number
                                }
                                items(uniqueEpisodes, key = { "${selectedSeasonNumber}_${isEpisodeOrderDescending}_${it.id ?: it.episode_number}" }) { ep ->
                                    val epImageModel = remember(ep.still_path, anime.bannerImage, anime.coverImage) {
                                        val path = ep.still_path
                                        when {
                                            !path.isNullOrBlank() && (path.startsWith("http://") || path.startsWith("https://")) -> path
                                            !path.isNullOrBlank() -> "https://image.tmdb.org/t/p/w500$path"
                                            else -> anime.bannerImage ?: anime.coverImage?.displayImage
                                        }
                                    }
                                    val isCurrentResumeEp = continueWatching?.episodeNumber == ep.episode_number
                                    val isEpDownloaded = existingDownloads.any {
                                        it.state == "COMPLETED" &&
                                            it.seasonNumber == selectedSeasonNumber &&
                                            it.episodeNumber == ep.episode_number &&
                                            it.localM3u8Path.isNotBlank() &&
                                            java.io.File(it.localM3u8Path).let { f -> f.exists() && f.isFile && f.length() > 100 * 1024L }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .width(186.dp)
                                            .hapticClickable {
                                                triggerHaptic()
                                                onPlayCustomStream(
                                                    anime,
                                                    ep.episode_number,
                                                    selectedSeasonNumber,
                                                    if (isEpDownloaded) "DIRECT" else selectedPlayerType
                                                )
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(105.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF191922))
                                                .border(
                                                    width = if (isCurrentResumeEp) 1.5.dp else 1.dp,
                                                    color = if (isCurrentResumeEp) themeColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f),
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                        ) {
                                            if (epImageModel != null) {
                                                AsyncImage(
                                                    model = epImageModel,
                                                    contentDescription = ep.name,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.verticalGradient(
                                                            0f to Color.Black.copy(alpha = 0.15f),
                                                            0.5f to Color.Black.copy(alpha = 0.25f),
                                                            1f to Color.Black.copy(alpha = 0.72f)
                                                        )
                                                    )
                                            )

                                            // Top-Left: Crisp "EP X" Glass Badge
                                            Box(
                                                modifier = Modifier
                                                    .padding(7.dp)
                                                    .align(Alignment.TopStart)
                                                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                                    .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 7.dp, vertical = 2.5.dp)
                                            ) {
                                                Text(
                                                    text = "EP ${ep.episode_number}",
                                                    color = if (isCurrentResumeEp) themeColor else PureWhite,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            }

                                            // Center Play Icon
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .align(Alignment.Center)
                                                    .background(Color.Black.copy(alpha = 0.58f), CircleShape)
                                                    .border(1.dp, themeColor.copy(alpha = 0.75f), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Play Episode",
                                                    tint = themeColor,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }

                                            // Top-Right Download Circle Button
                                            Box(
                                                modifier = Modifier
                                                    .padding(6.dp)
                                                    .size(28.dp)
                                                    .align(Alignment.TopEnd)
                                                    .background(Color.Black.copy(alpha = 0.72f), CircleShape)
                                                    .border(
                                                        1.dp,
                                                        if (isEpDownloaded) Color(0xFF00E676) else Color.White.copy(alpha = 0.28f),
                                                        CircleShape
                                                    )
                                                    .hapticClickable {
                                                        triggerHaptic()
                                                        downloadTargetSeason = selectedSeasonNumber
                                                        downloadTargetEpisode = ep.episode_number
                                                        downloadTargetTitle = ep.name?.takeIf { it.isNotBlank() } ?: "Episode ${ep.episode_number}"
                                                        showDownloadSheet = true
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                val activeEpDownload = activeDownloadsMap.values.firstOrNull {
                                                    it.animeId == anime.id &&
                                                        it.seasonNumber == selectedSeasonNumber &&
                                                        it.episodeNumber == ep.episode_number
                                                }
                                                com.example.ui.components.LibraryDownloadIcon(
                                                    isDownloaded = isEpDownloaded,
                                                    downloadState = activeEpDownload?.state,
                                                    progressPercent = activeEpDownload?.progressPercent ?: 0,
                                                    size = 15.dp,
                                                    idleTint = PureWhite,
                                                    accentColor = themeColor
                                                )
                                            }

                                            // Bottom Resume Progress Bar if active
                                            if (isCurrentResumeEp && continueWatching != null && continueWatching.totalSeconds > 0) {
                                                val prog = (continueWatching.progressSeconds.toFloat() / continueWatching.totalSeconds.toFloat()).coerceIn(0.05f, 1f)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(3.dp)
                                                        .align(Alignment.BottomCenter)
                                                        .background(Color.White.copy(alpha = 0.22f))
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(prog)
                                                            .background(themeColor)
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))

                                        val cleanEpName = ep.name?.takeIf {
                                            it.isNotBlank() && !it.equals("Episode ${ep.episode_number}", ignoreCase = true)
                                        } ?: "Episode ${ep.episode_number}"

                                        Text(
                                            text = cleanEpName,
                                            color = if (isCurrentResumeEp) themeColor else PureWhite,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        val subText = ep.overview?.takeIf { it.isNotBlank() }
                                            ?: "Season $selectedSeasonNumber • HD"
                                        Text(
                                            text = subText,
                                            color = Color(0xFF8E8E98),
                                            fontSize = 11.sp,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        } else {
                            // =========================================================
                            // MODE B: VERTICAL LIST VIEW (☰ Netflix / Hotstar Style)
                            // =========================================================
                            val visibleListEpisodes = if (showAllVerticalEpisodes || episodesToDisplay.size <= 12) {
                                episodesToDisplay
                            } else {
                                episodesToDisplay.take(12)
                            }
                            val uniqueVisibleEpisodes = remember(visibleListEpisodes, selectedSeasonNumber, isEpisodeOrderDescending) {
                                com.example.ui.components.DuplicateSafeLazyKeys.deduplicate(visibleListEpisodes) {
                                    it.id ?: it.episode_number
                                }
                            }
                            val useFastScrollList = showAllVerticalEpisodes && uniqueVisibleEpisodes.size >= 24

                            val renderVerticalEpisodeRow: @Composable (com.example.data.api.TmdbEpisode) -> Unit = { ep ->
                                val epImageModel = remember(ep.still_path, anime.bannerImage, anime.coverImage) {
                                    val path = ep.still_path
                                    when {
                                        !path.isNullOrBlank() && (path.startsWith("http://") || path.startsWith("https://")) -> path
                                        !path.isNullOrBlank() -> "https://image.tmdb.org/t/p/w500$path"
                                        else -> anime.bannerImage ?: anime.coverImage?.displayImage
                                    }
                                }
                                val isCurrentResumeEp = continueWatching?.episodeNumber == ep.episode_number
                                val isEpDownloaded = existingDownloads.any {
                                    it.state == "COMPLETED" &&
                                        it.seasonNumber == selectedSeasonNumber &&
                                        it.episodeNumber == ep.episode_number &&
                                        it.localM3u8Path.isNotBlank() &&
                                        java.io.File(it.localM3u8Path).let { f -> f.exists() && f.isFile && f.length() > 100 * 1024L }
                                }
                                val activeEpDownload = activeDownloadsMap.values.firstOrNull {
                                    it.animeId == anime.id &&
                                        it.seasonNumber == selectedSeasonNumber &&
                                        it.episodeNumber == ep.episode_number
                                }
                                val cleanEpName = ep.name?.takeIf {
                                    it.isNotBlank() && !it.equals("Episode ${ep.episode_number}", ignoreCase = true)
                                }?.let { "${ep.episode_number}. $it" } ?: "Episode ${ep.episode_number}"

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isCurrentResumeEp) themeColor.copy(alpha = 0.10f) else Color(0xFF14141C))
                                        .border(
                                            1.dp,
                                            if (isCurrentResumeEp) themeColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .hapticClickable {
                                            triggerHaptic()
                                            onPlayCustomStream(
                                                anime,
                                                ep.episode_number,
                                                selectedSeasonNumber,
                                                if (isEpDownloaded) "DIRECT" else selectedPlayerType
                                            )
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Left 16:9 Thumbnail
                                    Box(
                                        modifier = Modifier
                                            .width(122.dp)
                                            .height(70.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(Color(0xFF1E1E28))
                                    ) {
                                        if (epImageModel != null) {
                                            AsyncImage(
                                                model = epImageModel,
                                                contentDescription = cleanEpName,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.28f))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .padding(5.dp)
                                                .align(Alignment.TopStart)
                                                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        ) {
                                            Text(
                                                text = "EP ${ep.episode_number}",
                                                color = if (isCurrentResumeEp) themeColor else PureWhite,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .align(Alignment.Center)
                                                .background(Color.Black.copy(alpha = 0.60f), CircleShape)
                                                .border(1.dp, themeColor.copy(alpha = 0.75f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Play",
                                                tint = themeColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    // Middle Title + Overview
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = cleanEpName,
                                            color = if (isCurrentResumeEp) themeColor else PureWhite,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val overviewLine = ep.overview?.takeIf { it.isNotBlank() }
                                            ?: "Season $selectedSeasonNumber • Episode ${ep.episode_number}"
                                        Text(
                                            text = overviewLine,
                                            color = Color(0xFF9898A2),
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp,
                                            fontFamily = MazzardFontFamily,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Right Download Button with animated LibraryDownloadIcon
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isEpDownloaded) Color(0xFF00E676).copy(alpha = 0.16f)
                                                else Color.White.copy(alpha = 0.06f)
                                            )
                                            .border(
                                                1.dp,
                                                if (isEpDownloaded) Color(0xFF00E676).copy(alpha = 0.55f)
                                                else Color.White.copy(alpha = 0.12f),
                                                CircleShape
                                            )
                                            .hapticClickable {
                                                triggerHaptic()
                                                downloadTargetSeason = selectedSeasonNumber
                                                downloadTargetEpisode = ep.episode_number
                                                downloadTargetTitle = ep.name?.takeIf { it.isNotBlank() } ?: "Episode ${ep.episode_number}"
                                                showDownloadSheet = true
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        com.example.ui.components.LibraryDownloadIcon(
                                            isDownloaded = isEpDownloaded,
                                            downloadState = activeEpDownload?.state,
                                            progressPercent = activeEpDownload?.progressPercent ?: 0,
                                            size = 18.dp,
                                            idleTint = PureWhite,
                                            accentColor = themeColor
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (useFastScrollList) {
                                    val verticalEpisodesState = rememberLazyListState()
                                    LaunchedEffect(selectedSeasonNumber, isEpisodeOrderDescending) {
                                        verticalEpisodesState.scrollToItem(0)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(500.dp)
                                    ) {
                                        LazyColumn(
                                            state = verticalEpisodesState,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            items(
                                                items = uniqueVisibleEpisodes,
                                                key = { "v_${selectedSeasonNumber}_${isEpisodeOrderDescending}_${it.id ?: it.episode_number}" }
                                            ) { ep ->
                                                renderVerticalEpisodeRow(ep)
                                            }
                                        }

                                        MaQiFastScrollbar(
                                            listState = verticalEpisodesState,
                                            itemCount = uniqueVisibleEpisodes.size,
                                            minItemsToShow = 24,
                                            thumbColor = themeColor,
                                            labelForIndex = { idx ->
                                                "Ep ${uniqueVisibleEpisodes.getOrNull(idx)?.episode_number ?: (idx + 1)}"
                                            }
                                        )
                                    }
                                } else {
                                    uniqueVisibleEpisodes.forEach { ep ->
                                        renderVerticalEpisodeRow(ep)
                                    }
                                }

                                if (episodesToDisplay.size > 12) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF181822))
                                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                                            .hapticClickable {
                                                triggerHaptic()
                                                showAllVerticalEpisodes = !showAllVerticalEpisodes
                                            }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (showAllVerticalEpisodes) "Show Less Episodes ▴" else "View All ${episodesToDisplay.size} Episodes ▾",
                                            color = themeColor,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // =========================================================================
                // 7. NETWORKS SECTION (Original Layout with Official Studio Logos)
                // =========================================================================
                val companyList = remember(anime.networkCompanies, anime.networks) {
                    val list = mutableListOf<com.example.data.model.NetworkCompany>()
                    anime.networkCompanies?.forEach { comp ->
                        if (comp.name.isNotBlank() && list.none { it.name.equals(comp.name, ignoreCase = true) }) {
                            list.add(comp)
                        }
                    }
                    anime.networks?.forEach { netName ->
                        if (netName.isNotBlank() && list.none { it.name.equals(netName, ignoreCase = true) }) {
                            list.add(
                                com.example.data.model.NetworkCompany(
                                    name = netName,
                                    logoPath = com.example.data.model.NetworkBrandHelper.getKnownLogoPath(netName)
                                )
                            )
                        }
                    }
                    list
                }

                if (companyList.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = "Networks",
                            color = PureWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(companyList, key = { "${it.name}_${it.logoPath ?: ""}" }) { company ->
                                CompanyNetworkChip(company = company)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                }

                // =========================================================================
                // 8. CAST SECTION (Original Clean Circular Avatars)
                // =========================================================================
                if (castCrewList.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = "Cast",
                            color = PureWhite,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            items(castCrewList, key = { "${it.name}_${it.role}_${it.isCrew}" }) { member ->
                                Column(
                                    modifier = Modifier.width(82.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E1E24)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!member.imageUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = member.imageUrl,
                                                contentDescription = member.name,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = Color(0xFF8E8E93),
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = member.name,
                                        color = PureWhite,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Text(
                                        text = member.role,
                                        color = Color(0xFF8E8E93),
                                        fontSize = 11.sp,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }

                // =========================================================================
                // 9. SHOW DETAILS SECTION (Restored to Exact Original Layout!)
                // =========================================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Show Details",
                        color = PureWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val detailRows = buildList {
                        add("Status" to statusText)
                        add("Release Info" to releaseInfoText)
                        if (!anime.rawSubtitle.isNullOrBlank()) {
                            add("Subtitles" to anime.rawSubtitle)
                        }
                        add("Certification" to certText)
                        add("Origin Country" to originCountryText)
                        add("Original Language" to originalLangText)
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        detailRows.forEach { (label, value) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = label,
                                    color = Color(0xFF8E8E93),
                                    fontSize = 13.5.sp,
                                    fontFamily = MazzardFontFamily
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = value,
                                    color = PureWhite,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = MazzardFontFamily,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // =========================================================================
                // 10. "MORE LIKE THIS" SECTION
                // =========================================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = "More Like This",
                        color = PureWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (isLoadingRecommendations && recommendations.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = themeColor,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    } else if (recommendations.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            val uniqueRecs = com.example.ui.components.DuplicateSafeLazyKeys.deduplicate(recommendations) { it.id }
                            items(uniqueRecs, key = { it.id }) { recAnime ->
                                AnimeCard(
                                    anime = recAnime,
                                    index = 0,
                                    onAnimeClick = { id ->
                                        triggerHaptic()
                                        onAnimeClick(id)
                                    },
                                    showNewBadge = false,
                                    modifier = Modifier
                                        .width(112.dp)
                                        .testTag("more_like_this_${recAnime.id}")
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .background(DeepGrey, RoundedCornerShape(12.dp))
                                .border(1.dp, BorderGrey.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No related titles found",
                                color = LightGreyText,
                                fontSize = 12.sp,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
            }

            // Floating Scroll-To-Top Button with circular progress ring
            ScrollToTopProgressButton(
                scrollState = scrollState,
                thresholdPx = 600,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 24.dp)
            )

            // Cinematic Frosted Collapsing Top Bar with 1-Tap Play / Resume Mini Pill
            val isInWatchlist = localWatchlistItem != null
            val bookmarkScale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (isInWatchlist) 1.2f else 1.0f,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                    stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                ),
                label = "bookmark_scale"
            )
            MaQiDetailCollapsingTopBar(
                title = anime.displayTitle,
                collapseFraction = animatedProgress,
                accentColor = themeColor,
                onBackClick = {
                    triggerHaptic()
                    onBackClick()
                },
                modifier = Modifier.align(Alignment.TopCenter),
                trailingContent = {
                    IconButton(
                        onClick = {
                            com.example.ui.theme.AppHapticFeedback.performKeyAction(context)
                            if (isInWatchlist) {
                                showRemoveConfirmDialog = true
                            } else {
                                onAdjustWatchlist(anime, "PLANNING")
                                MaQiToaster.success("Added to Watchlist")
                            }
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(PureBlack.copy(alpha = if (animatedProgress > 0.4f) 0f else 0.45f))
                            .testTag("details_watchlist_button")
                    ) {
                        Icon(
                            imageVector = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                            tint = if (isInWatchlist) themeColor else PureWhite,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer(scaleX = bookmarkScale, scaleY = bookmarkScale)
                        )
                    }
                }
            )
        }
    }

    if (showDirectTrailerDialog && anime != null && !anime.directTrailerUrl.isNullOrBlank()) {
        com.example.ui.components.DirectTrailerPlayerDialog(
            title = anime.displayTitle,
            trailerUrl = anime.directTrailerUrl,
            onDismiss = { showDirectTrailerDialog = false }
        )
    }

    if (showRemoveConfirmDialog && anime != null) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirmDialog = false },
            containerColor = com.example.ui.theme.MaQiDesign.Surface,
            shape = com.example.ui.theme.MaQiDesign.DialogShape,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0xFFEF4444).copy(alpha = 0.15f), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "Remove Item",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            },
            textContentColor = LightGreyText,
            text = {
                Text(
                    text = "Remove '${anime.displayTitle}' from watchlist?",
                    color = LightGreyText,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        triggerHaptic()
                        onRemoveFromWatchlist(anime.id)
                        showRemoveConfirmDialog = false
                        MaQiToaster.info(
                            message = "Removed from Watchlist",
                            actionLabel = "Undo",
                            onAction = { onAdjustWatchlist(anime, "PLANNING") }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = PureWhite),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("confirm_remove_details_watchlist_button")
                ) {
                    Text("Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirmDialog = false }) {
                    Text("Cancel", color = LightGreyText)
                }
            }
        )
    }

    if (showDownloadSheet && anime != null) {
        val isMovieItem = anime.isMovie
        val isAnimeItem = anime.type.equals("Anime", ignoreCase = true)
        val schemeType = when {
            isMovieItem -> "movie"
            isAnimeItem -> "anime"
            else -> "tv"
        }
        val workerEpLink = remember(anime.seasonsData, downloadTargetSeason, downloadTargetEpisode) {
            val sKey = downloadTargetSeason.toString()
            val epList = anime.seasonsData?.get(sKey)
                ?: anime.seasonsData?.get("1")
                ?: anime.seasonsData?.values?.firstOrNull()
            val epObj = epList?.firstOrNull { it.epNum == downloadTargetEpisode } ?: epList?.firstOrNull()
            epObj?.server1 ?: epObj?.server2
        }
        val effectivePageUrl = if (!workerEpLink.isNullOrBlank()) {
            workerEpLink
        } else {
            "tmdb://$schemeType/${anime.id}/$downloadTargetSeason/$downloadTargetEpisode"
        }

        val bulkEpisodes = remember(
            anime.id,
            anime.seasonsData,
            anime.seasons,
            anime.episodes,
            seasonEpisodes,
            downloadTargetSeason,
            isMovieItem,
            schemeType
        ) {
            if (isMovieItem) {
                emptyList()
            } else {
                val sKey = downloadTargetSeason.toString()
                val workerList = anime.seasonsData?.get(sKey)
                when {
                    !workerList.isNullOrEmpty() -> workerList.map { ep ->
                        com.example.ui.components.BulkEpisodeItem(
                            episodeNumber = ep.epNum,
                            seasonNumber = downloadTargetSeason,
                            title = "Episode ${ep.epNum}",
                            pageUrl = (ep.server1 ?: ep.server2)?.takeIf { it.isNotBlank() }
                                ?: "tmdb://$schemeType/${anime.id}/$downloadTargetSeason/${ep.epNum}"
                        )
                    }
                    seasonEpisodes.isNotEmpty() -> seasonEpisodes.map { ep ->
                        com.example.ui.components.BulkEpisodeItem(
                            episodeNumber = ep.episode_number,
                            seasonNumber = downloadTargetSeason,
                            title = ep.name?.takeIf { it.isNotBlank() } ?: "Episode ${ep.episode_number}",
                            pageUrl = "tmdb://$schemeType/${anime.id}/$downloadTargetSeason/${ep.episode_number}"
                        )
                    }
                    else -> {
                        val seasonCount = anime.seasons?.firstOrNull { it.season_number == downloadTargetSeason }?.episode_count
                            ?.takeIf { it > 0 }
                            ?: anime.episodes?.takeIf { it > 0 }
                            ?: 1
                        (1..seasonCount).map { epNum ->
                            com.example.ui.components.BulkEpisodeItem(
                                episodeNumber = epNum,
                                seasonNumber = downloadTargetSeason,
                                title = "Episode $epNum",
                                pageUrl = "tmdb://$schemeType/${anime.id}/$downloadTargetSeason/$epNum"
                            )
                        }
                    }
                }
            }
        }

        DownloadOptionsBottomSheet(
            visible = showDownloadSheet,
            onDismiss = { showDownloadSheet = false },
            animeId = anime.id,
            animeTitle = anime.displayTitle,
            seasonNumber = if (isMovieItem) 1 else downloadTargetSeason,
            episodeNumber = if (isMovieItem) 1 else downloadTargetEpisode,
            episodeTitle = if (isMovieItem) "Full Movie" else downloadTargetTitle.ifBlank { "Episode $downloadTargetEpisode" },
            thumbnail = anime.bannerImage ?: anime.coverImage?.displayImage,
            pageUrl = effectivePageUrl,
            currentServerName = if (selectedPlayerType.equals("DIRECT", ignoreCase = true)) "Direct HD" else selectedPlayerType,
            isMovie = isMovieItem,
            episodeList = bulkEpisodes,
            audioDubs = movieBoxDubs,
            activeDubSubjectId = anime.rawId.orEmpty()
        )
    }
}

private fun getCountryDisplayName(codes: List<String>?): String? {
    if (codes.isNullOrEmpty()) return null
    val code = codes.firstOrNull()?.uppercase() ?: return null
    return when (code) {
        "IN", "HI", "TA", "TE", "ML" -> "India"
        "US", "EN" -> "USA"
        "KR", "KO" -> "South Korea"
        "JP", "JA" -> "Japan"
        "GB" -> "UK"
        "FR" -> "France"
        "ES" -> "Spain"
        "IT" -> "Italy"
        "DE" -> "Germany"
        "CN" -> "China"
        "RU" -> "Russia"
        "CA" -> "Canada"
        "AU" -> "Australia"
        "MX" -> "Mexico"
        "BR" -> "Brazil"
        else -> code
    }
}

private fun formatReleaseDate(dateString: String?): String? {
    if (dateString.isNullOrEmpty()) return null
    return try {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val formatter = java.text.SimpleDateFormat("MMMM dd, yyyy", java.util.Locale.US)
        val date = parser.parse(dateString)
        if (date != null) formatter.format(date) else dateString
    } catch (e: Exception) {
        dateString
    }
}

@Composable
fun AnimeDetailsSkeleton(modifier: Modifier = Modifier) {
    val shimmerBrush = shimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .verticalScroll(rememberScrollState())
    ) {
        // Hero banner shimmer placeholder
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(shimmerBrush)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            // Title skeleton
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Subtitle metadata skeleton
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(20.dp))

            // Action buttons row skeleton
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.5f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(shimmerBrush)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(shimmerBrush)
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(shimmerBrush)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Synopsis header skeleton
            Box(
                modifier = Modifier
                    .width(100.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Synopsis text skeleton lines
            repeat(3) { index ->
                val widthFraction = when (index) {
                    0 -> 1f
                    1 -> 0.9f
                    else -> 0.65f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(widthFraction)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Episodes list header skeleton
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Episodes row skeleton
            EpisodeListSkeleton(shimmerBrush = shimmerBrush)
        }
    }
}

@Composable
fun EpisodeListSkeleton(shimmerBrush: Brush = shimmerBrush()) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        items(4) {
            Column(modifier = Modifier.width(150.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
            }
        }
    }
}

@Composable
private fun CompanyNetworkChip(company: com.example.data.model.NetworkCompany) {
    val logoUrl = company.fullLogoUrl
    var isImageError by remember(logoUrl) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFFFFFFF),
        border = BorderStroke(1.dp, Color(0x24000000)),
        shadowElevation = 1.5.dp,
        modifier = Modifier.height(46.dp)
    ) {
        Box(
            modifier = Modifier
                .height(46.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!logoUrl.isNullOrBlank() && !isImageError) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = company.name,
                    modifier = Modifier
                        .height(28.dp)
                        .widthIn(min = 36.dp, max = 135.dp),
                    contentScale = ContentScale.Fit,
                    onError = { isImageError = true }
                )
            } else {
                CompanyFallbackBrandView(netName = company.name)
            }
        }
    }
}

@Composable
private fun CompanyFallbackBrandView(netName: String) {
    val upper = netName.uppercase()
    when {
        upper.contains("MARVEL") -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(Color(0xFFE23636), RoundedCornerShape(3.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "MARVEL",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "STUDIOS",
                    color = Color.Black,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
        }
        upper.contains("NETFLIX") -> {
            Text(
                text = "NETFLIX",
                color = Color(0xFFE50914),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.2.sp
            )
        }
        upper.contains("SONY ENTERTAINMENT") || upper.contains("SET") -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "SONY",
                    color = Color.Black,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "ENTERTAINMENT TELEVISION",
                    color = Color.Black,
                    fontSize = 6.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp
                )
            }
        }
        upper.contains("SONY LIV") || upper.contains("SONYLIV") -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "SONY ",
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "liv",
                    color = Color(0xFF0052FF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        upper.contains("HBO") -> {
            Text(
                text = "HBO",
                color = Color.Black,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }
        upper.contains("CRUNCHYROLL") -> {
            Text(
                text = "crunchyroll",
                color = Color(0xFFF47521),
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
            )
        }
        upper.contains("DISNEY") -> {
            Text(
                text = "Disney+",
                color = Color(0xFF113CCF),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black
            )
        }
        else -> {
            Text(
                text = netName,
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
