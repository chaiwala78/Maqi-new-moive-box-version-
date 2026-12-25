package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.AnimeEntity
import com.example.data.model.Anime
import com.example.ui.components.GlobalErrorView
import com.example.ui.components.LottieEmptyState
import com.example.ui.components.ScrollToTopProgressButton
import com.example.ui.components.shimmerBrush
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated OttProviderScreen:
 * Shows titles streaming on specific OTT platforms (Netflix, Prime Video, Disney+ Hotstar, Sony LIV, etc.)
 * Features brand coloring, MOVIES / TV SERIES / ANIME filtering chips, and dedicated streaming UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OttProviderScreen(
    platformName: String,
    animeList: List<Anime>,
    isLoadingNextPage: Boolean,
    isRefreshing: Boolean,
    hasMore: Boolean = true,
    errorMessage: String? = null,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onAnimeClick: (Int) -> Unit,
    onBackClick: () -> Unit,
    watchlist: List<AnimeEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val coroutineScope = rememberCoroutineScope()

    val brandColor = remember(platformName) {
        when (platformName.trim().lowercase()) {
            "netflix" -> Color(0xFFE50914)
            "prime video", "prime", "amazon prime", "amazon prime video" -> Color(0xFF00A8E1)
            "crunchyroll" -> Color(0xFFF47521)
            "disney+ hotstar", "jio hotstar", "hotstar" -> Color(0xFF0063E5)
            "sony liv", "sonyliv", "sony" -> Color(0xFFFFC400)
            "zee5", "zee 5" -> Color(0xFF8230C6)
            "jiocinema" -> Color(0xFFE91E63)
            "mx player", "mxplayer", "mx" -> Color(0xFF1E88E5)
            "amazon minitv", "minitv" -> Color(0xFFFFA000)
            "apple tv+", "apple tv", "apple" -> Color(0xFFFFFFFF)
            else -> Color(0xFFE50914)
        }
    }

    val platformLogoRes = remember(platformName) {
        when (platformName.lowercase().trim()) {
            "netflix" -> R.drawable.netflix
            "prime video", "prime", "amazon prime", "amazon prime video" -> R.drawable.prime
            "crunchyroll" -> R.drawable.crunchyroll
            "jio hotstar", "disney+ hotstar", "hotstar", "jio", "jiocinema" -> R.drawable.jio
            "sony liv", "sonyliv", "sony" -> R.drawable.sony
            "mx player", "mxplayer", "mx" -> R.drawable.mx
            "zee5", "zee 5" -> R.drawable.zee5
            else -> null
        }
    }

    var selectedFilter by remember(platformName) { mutableStateOf("ALL") }
    var isLocalFilteringLoading by remember { mutableStateOf(false) }

    val filteredDisplayList = remember(animeList, selectedFilter, platformName) {
        val deduped = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(animeList)
        val limitedList = if (deduped.size > 120) deduped.take(120) else deduped
        val isCrunchyroll = platformName.equals("Crunchyroll", ignoreCase = true)
        when (selectedFilter) {
            "MOVIES" -> limitedList.filter { anime ->
                val isMovieItem = anime.isMovie ||
                    anime.status.equals("movie", ignoreCase = true) ||
                    anime.type.equals("movie", ignoreCase = true)
                val isAnimeItem = anime.genres?.any {
                    it.equals("Animation", ignoreCase = true) || it.equals("Anime", ignoreCase = true)
                } == true || anime.originalLanguage?.equals("ja", ignoreCase = true) == true
                if (isCrunchyroll) isMovieItem else (isMovieItem && !isAnimeItem)
            }
            "TV SERIES" -> limitedList.filter { anime ->
                val isMovieItem = anime.isMovie ||
                    anime.status.equals("movie", ignoreCase = true) ||
                    anime.type.equals("movie", ignoreCase = true)
                val isAnimeItem = anime.genres?.any {
                    it.equals("Animation", ignoreCase = true) || it.equals("Anime", ignoreCase = true)
                } == true || anime.originalLanguage?.equals("ja", ignoreCase = true) == true
                if (isCrunchyroll) !isMovieItem else (!isMovieItem && !isAnimeItem)
            }
            "ANIME" -> limitedList.filter { anime ->
                isCrunchyroll ||
                    anime.genres?.any {
                        it.equals("Animation", ignoreCase = true) || it.equals("Anime", ignoreCase = true)
                    } == true ||
                    anime.originalLanguage?.equals("ja", ignoreCase = true) == true
            }
            else -> limitedList
        }
    }

    val gridState = rememberLazyGridState()
    val isScrolled by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 10
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(com.example.ui.theme.MaQiDesign.Background)
    ) {
        // App bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(com.example.ui.theme.MaQiDesign.Background)
                .statusBarsPadding()
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ott_provider_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Title visible when scrolled
                AnimatedVisibility(
                    visible = isScrolled,
                    enter = fadeIn(animationSpec = tween(150)),
                    exit = fadeOut(animationSpec = tween(150)),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (platformLogoRes != null) {
                            Image(
                                painter = painterResource(id = platformLogoRes),
                                contentDescription = platformName,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = platformName,
                            style = TextStyle(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                color = brandColor,
                                letterSpacing = (-0.2).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!isScrolled) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val effectiveHasMore = hasMore && animeList.size < 120
            val currentOnLoadMore by rememberUpdatedState(onLoadMore)
            val currentHasMore by rememberUpdatedState(effectiveHasMore)
            val currentIsLoadingNextPage by rememberUpdatedState(isLoadingNextPage)
            val currentIsRefreshing by rememberUpdatedState(isRefreshing)
            val currentItemCount by rememberUpdatedState(animeList.size)

            LaunchedEffect(gridState) {
                snapshotFlow {
                    val layoutInfo = gridState.layoutInfo
                    val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    val totalItemsCount = layoutInfo.totalItemsCount
                    val userScrolled = gridState.firstVisibleItemIndex > 0 ||
                        gridState.firstVisibleItemScrollOffset > 24 ||
                        gridState.isScrollInProgress
                    Triple(lastVisibleIndex, totalItemsCount, userScrolled)
                }
                    .distinctUntilChanged()
                    .collect { (lastVisibleIndex, totalItemsCount, userScrolled) ->
                        if (
                            userScrolled &&
                            totalItemsCount > 0 &&
                            lastVisibleIndex >= totalItemsCount - 6 &&
                            currentItemCount > 0 &&
                            currentHasMore &&
                            !currentIsLoadingNextPage &&
                            !currentIsRefreshing
                        ) {
                            currentOnLoadMore()
                        }
                    }
            }

            if (animeList.isEmpty()) {
                if (isLoadingNextPage || isRefreshing) {
                    com.example.ui.components.MaQiPosterGridSkeleton(rows = 4, columns = 3)
                } else if (errorMessage != null) {
                    GlobalErrorView(
                        title = "Failed to Load \"$platformName\"",
                        message = errorMessage,
                        onRetry = onRefresh
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 80.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LottieEmptyState(
                            title = "No Titles Available",
                            message = "Check back soon for new titles on $platformName.",
                            actionLabel = "Refresh",
                            onActionClick = onRefresh
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 80.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("ott_provider_grid")
                ) {
                    // Header item with brand title, subtitle, and filter chips
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val description = remember(selectedFilter, platformName) {
                            when (selectedFilter) {
                                "MOVIES" -> "Movies streaming on $platformName."
                                "TV SERIES" -> "TV Series streaming on $platformName."
                                "ANIME" -> "Anime streaming on $platformName."
                                else -> "Popular Movies & Series on $platformName."
                            }
                        }

                        val titleCount = remember(filteredDisplayList.size) {
                            "${filteredDisplayList.size} Titles"
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)
                        ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
                        ) {
                            if (platformLogoRes != null) {
                                Image(
                                    painter = painterResource(id = platformLogoRes),
                                    contentDescription = platformName,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, brandColor.copy(alpha = 0.5f), CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Column {
                                Text(
                                    text = platformName,
                                    style = TextStyle(
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = MazzardFontFamily,
                                        color = brandColor,
                                        letterSpacing = (-0.3).sp
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = description,
                                    color = LightGreyText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Filter chips row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(start = 2.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val filters = listOf("ALL", "MOVIES", "TV SERIES", "ANIME")
                                filters.forEach { filter ->
                                    val isSelected = selectedFilter == filter
                                    val chipTextColor = if (isSelected) {
                                        if (brandColor == Color(0xFFFFC400) || brandColor == Color(0xFFFFFFFF)) Color.Black else Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.70f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                if (isSelected) brandColor else com.example.ui.theme.MaQiDesign.CardElevated
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) brandColor else Color.White.copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(20.dp)
                                            )
                                            .clickable {
                                                if (selectedFilter != filter && !isLocalFilteringLoading) {
                                                    coroutineScope.launch {
                                                        isLocalFilteringLoading = true
                                                        delay(120)
                                                        selectedFilter = filter
                                                        isLocalFilteringLoading = false
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                            .testTag("ott_filter_${filter.lowercase().replace(" ", "_")}")
                                    ) {
                                        Text(
                                            text = filter,
                                            color = chipTextColor,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFF161616))
                                        .border(
                                            width = 1.dp,
                                            color = Color(0xFF262626),
                                            shape = RoundedCornerShape(20.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = titleCount,
                                        color = Color(0xFF888888),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    if (filteredDisplayList.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 48.dp, bottom = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LottieEmptyState(
                                    title = "No $selectedFilter Found",
                                    message = "Try switching to ALL to browse all loaded titles on $platformName.",
                                    actionLabel = "Show All",
                                    onActionClick = { selectedFilter = "ALL" }
                                )
                            }
                        }
                    } else {
                    // Grid items
                    val uniqueFilteredDisplayList = com.example.ui.components.DuplicateSafeLazyKeys.deduplicate(filteredDisplayList) { it.id }
                    items(
                        items = uniqueFilteredDisplayList,
                        key = { anime -> anime.id }
                    ) { anime ->
                        val watchlistEntry = remember(watchlist, anime.id) {
                            watchlist.firstOrNull { it.id == anime.id }
                        }
                        val watchingEpisode = watchlistEntry?.episodeProgress
                        val progressFraction = remember(watchlistEntry) {
                            if (watchlistEntry != null && (watchlistEntry.totalEpisodes ?: 0) > 0) {
                                (watchlistEntry.episodeProgress.toFloat() / (watchlistEntry.totalEpisodes ?: 1).toFloat()).coerceIn(0f, 1f)
                            } else null
                        }

                        val imageRequest = remember(anime.coverImage.displayImage) {
                            ImageRequest.Builder(context)
                                .data(anime.coverImage.displayImage)
                                .crossfade(200)
                                .size(340, 500)
                                .build()
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    triggerHaptic()
                                    onAnimeClick(anime.id)
                                }
                                .testTag("ott_card_${anime.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(0.68f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E1E1E))
                            ) {
                                AsyncImage(
                                    model = imageRequest,
                                    contentDescription = anime.displayTitle,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )

                                if (progressFraction != null) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(24.dp)
                                            .background(
                                                color = Color.Black.copy(alpha = 0.75f),
                                                shape = CircleShape
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = Color.White.copy(alpha = 0.15f),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            progress = { 1f },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(2.dp),
                                            color = Color.White.copy(alpha = 0.2f),
                                            strokeWidth = 2.dp
                                        )
                                        CircularProgressIndicator(
                                            progress = { progressFraction },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(2.dp),
                                            color = brandColor,
                                            strokeWidth = 2.dp
                                        )
                                        if (watchingEpisode != null) {
                                            Text(
                                                text = "$watchingEpisode",
                                                color = Color.White,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            if (LocalShowLabels.current) {
                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = anime.displayTitle,
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = StarHighlight,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    val score = if (anime.averageScore != null && anime.averageScore > 0) {
                                        String.format(java.util.Locale.US, "%.1f", anime.averageScore / 10.0)
                                    } else {
                                        "8.4"
                                    }
                                    Text(
                                        text = score,
                                        color = LightGreyText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = "${anime.seasonYear ?: 2025}",
                                        color = LightGreyText,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                    }

                    if (isLoadingNextPage && effectiveHasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            OttPaginationSkeleton()
                        }
                    } else if (animeList.isNotEmpty() && effectiveHasMore && !isLoadingNextPage) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFF1A1A20))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                                        .clickable {
                                            triggerHaptic()
                                            onLoadMore()
                                        }
                                        .padding(horizontal = 20.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = if (errorMessage != null) "Tap to Retry Loading More" else "Load More",
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    } else if (filteredDisplayList.isNotEmpty() && !isLoadingNextPage) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(36.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.15f))
                                    )
                                    Text(
                                        text = "No more content",
                                        color = LightGreyText.copy(alpha = 0.6f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.5.sp
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(36.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.15f))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isLocalFilteringLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PureBlack.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = brandColor,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Loading $selectedFilter...",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            ScrollToTopProgressButton(
                lazyGridState = gridState,
                thresholdIndex = 3,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 80.dp)
            )
        }
    }
}

@Composable
private fun OttProviderSkeleton(shimmerBrush: Brush = shimmerBrush()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(4) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                repeat(3) {
                    Column(modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.68f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(shimmerBrush)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .height(12.dp)
                                .fillMaxWidth(0.85f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(shimmerBrush)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OttPaginationSkeleton(shimmerBrush: Brush = shimmerBrush()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(3) {
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .aspectRatio(0.68f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .height(12.dp)
                        .fillMaxWidth(0.85f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerBrush)
                )
            }
        }
    }
}
