package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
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
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Dedicated AnimeMoreScreen:
 * Exclusively for Anime screen's "More" button (Action & adventure, Sci-Fi & Fantasy, Comedy,
 * Seasonal Hot List, Studio Masterpieces, Hindi Dubbed, etc.).
 *
 * STRICT REQUIREMENT:
 * ZERO page limits! All titles available in the Ani Worker dataset are loaded and displayed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimeMoreScreen(
    title: String,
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
    var showSortMenu by remember { mutableStateOf(false) }
    var currentSortOption by remember { mutableStateOf("Default") }

    // Sort order (deduplicated and stable when Default)
    val sortedList = remember(animeList, currentSortOption, title) {
        val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(title)
        val distinctList = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
            items = animeList,
            preferredLanguage = prefLang
        )
        when (currentSortOption) {
            "A-Z" -> distinctList.sortedBy { it.displayTitle.lowercase() }
            "Z-A" -> distinctList.sortedByDescending { it.displayTitle.lowercase() }
            "Rating High" -> distinctList.sortedByDescending { it.averageScore ?: 0 }
            "Rating Low" -> distinctList.sortedBy { it.averageScore ?: 0 }
            "Year New" -> distinctList.sortedByDescending { it.seasonYear ?: 0 }
            "Year Old" -> distinctList.sortedBy { it.seasonYear ?: 10000 }
            else -> distinctList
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
            .background(PureBlack)
    ) {
        // App Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(PureBlack)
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
                        .size(36.dp)
                        .testTag("anime_more_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        style = TextStyle(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            color = Color.White,
                            letterSpacing = (-0.2).sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sortedList.isNotEmpty()) {
                        Text(
                            text = "${sortedList.size} Anime Titles",
                            color = LightGreyText.copy(alpha = 0.7f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }

                // Sort Dropdown Menu
                Box {
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            showSortMenu = true
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("anime_more_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Sort Anime",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        modifier = Modifier.background(DeepGrey)
                    ) {
                        val sortOptions = listOf(
                            "Default",
                            "A-Z",
                            "Z-A",
                            "Rating High",
                            "Rating Low",
                            "Year New",
                            "Year Old"
                        )
                        sortOptions.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option,
                                        color = if (currentSortOption == option) MaterialTheme.colorScheme.primary else Color.White,
                                        fontWeight = if (currentSortOption == option) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    triggerHaptic()
                                    currentSortOption = option
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val currentOnLoadMore by rememberUpdatedState(onLoadMore)
            val currentHasMore by rememberUpdatedState(hasMore)
            val currentIsLoadingNextPage by rememberUpdatedState(isLoadingNextPage)
            val currentIsRefreshing by rememberUpdatedState(isRefreshing)
            val currentItemCount by rememberUpdatedState(sortedList.size)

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

            if (sortedList.isEmpty()) {
                if ((isLoadingNextPage || isRefreshing) && animeList.isEmpty()) {
                    AnimeMoreSkeleton()
                } else if (errorMessage != null && animeList.isEmpty()) {
                    GlobalErrorView(
                        title = "Failed to Load \"$title\"",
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
                            title = "No Anime Available",
                            message = "Check back soon for new anime series in this category.",
                            actionLabel = "Refresh",
                            onActionClick = onRefresh
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 80.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("anime_more_grid")
                ) {
                    items(
                        items = sortedList,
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
                                .testTag("anime_card_${anime.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(0.68f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF181818))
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
                                            color = MaterialTheme.colorScheme.primary,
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
                                        null
                                    }
                                    if (score != null) {
                                        Text(
                                            text = score,
                                            color = LightGreyText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    val metadataTag = when {
                                        anime.seasonYear != null && anime.seasonYear > 0 -> "${anime.seasonYear}"
                                        !anime.type.isNullOrBlank() -> anime.type
                                        else -> null
                                    }
                                    if (metadataTag != null) {
                                        if (score != null) {
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "•",
                                                color = LightGreyText.copy(alpha = 0.5f),
                                                fontSize = 9.sp
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                        }
                                        Text(
                                            text = metadataTag,
                                            color = LightGreyText,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isLoadingNextPage && hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            AnimeMorePaginationSkeleton()
                        }
                    } else if (sortedList.isNotEmpty() && hasMore && !isLoadingNextPage) {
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
                    } else if (sortedList.isNotEmpty() && !isLoadingNextPage) {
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
                                        text = "All Anime Loaded",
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
private fun AnimeMoreSkeleton(shimmerBrush: Brush = shimmerBrush()) {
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
private fun AnimeMorePaginationSkeleton(shimmerBrush: Brush = shimmerBrush()) {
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
