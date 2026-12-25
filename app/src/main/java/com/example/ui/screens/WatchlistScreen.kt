package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import com.example.ui.theme.MazzardFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.AnimeEntity
import com.example.ui.theme.DarkCardGrey
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.PureBlack
import com.example.ui.components.GradientGlowLinearProgressBar
import com.example.ui.components.MaQiAshDisintegrationBox
import com.example.ui.components.MaQiProfileMeshBackground
import com.example.ui.components.captureContainerOrigin
import com.example.ui.components.maqiCardDepth
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.bouncyClickable
import com.example.ui.theme.PureWhite
import com.example.ui.theme.DeepGrey
import com.example.ui.theme.BorderGrey
import com.example.ui.theme.StarHighlight
import com.example.ui.theme.ContrastOnBrand
import com.example.ui.theme.TertiaryText
import com.example.ui.theme.hapticClickable
import com.example.ui.theme.LocalShowLabels
import com.example.ui.theme.rememberHapticFeedback

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchlistScreen(
    watchlist: List<AnimeEntity>,
    onAnimeClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onProgressChange: (Int, Int) -> Unit, // id, newProgress
    onStatusChange: (Int, String) -> Unit = { _, _ -> },
    onPlayCustomStream: (AnimeEntity) -> Unit,
    onExploreClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val BrandRed = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val onBrandColor = com.example.ui.theme.LocalOnThemeColor.current
    val tabTitles = listOf(
        stringResource(R.string.watchlist_tab_movie),
        stringResource(R.string.watchlist_tab_series),
        stringResource(R.string.watchlist_tab_anime)
    )
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabTitles.size })
    val coroutineScope = rememberCoroutineScope()
    val triggerHaptic = rememberHapticFeedback()
    var itemToRemove by remember { mutableStateOf<AnimeEntity?>(null) }
    var disintegratingItemId by remember { mutableStateOf<Int?>(null) }
    var itemToMarkCompleted by remember { mutableStateOf<AnimeEntity?>(null) }
    var selectedStatusFilter by remember { mutableStateOf("PENDING") } // "PENDING" or "COMPLETED"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        // Animated Multi-Point Aurora Mesh Gradient Background
        MaQiProfileMeshBackground(primaryColor = BrandRed)

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
        // Upper Title block with Minimalist Clean Pending / Completed Segmented Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.my_watchlist),
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            // Ultra-clean, modern pill switch for Pending / Completed (No numbers, seamless finish)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(DeepGrey.copy(alpha = 0.85f))
                    .border(1.dp, BorderGrey.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .padding(3.dp)
                    .testTag("watchlist_status_segmented_control")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Pending Segment
                    val isPending = selectedStatusFilter == "PENDING"
                    val pendingBgColor by animateColorAsState(
                        targetValue = if (isPending) BrandRed else Color.Transparent,
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        label = "pending_bg_color"
                    )
                    Box(
                        modifier = Modifier
                            .pressScaleEffect(0.95f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(pendingBgColor)
                            .clickable {
                                if (selectedStatusFilter != "PENDING") {
                                    triggerHaptic()
                                    selectedStatusFilter = "PENDING"
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("watchlist_segment_pending"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.watchlist_filter_pending),
                            color = if (isPending) onBrandColor else LightGreyText,
                            fontSize = 12.sp,
                            fontWeight = if (isPending) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    // Completed Segment
                    val isCompleted = selectedStatusFilter == "COMPLETED"
                    val completedBgColor by animateColorAsState(
                        targetValue = if (isCompleted) BrandRed else Color.Transparent,
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        label = "completed_bg_color"
                    )
                    Box(
                        modifier = Modifier
                            .pressScaleEffect(0.95f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(completedBgColor)
                            .clickable {
                                if (selectedStatusFilter != "COMPLETED") {
                                    triggerHaptic()
                                    selectedStatusFilter = "COMPLETED"
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("watchlist_segment_completed"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.watchlist_filter_completed),
                            color = if (isCompleted) onBrandColor else LightGreyText,
                            fontSize = 12.sp,
                            fontWeight = if (isCompleted) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }

        // Clean modern Tab rows (Movie, Series, Anime) with transparent container so Aurora Mesh blends seamlessly
        TabRow(
            selectedTabIndex = pagerState.currentPage,
            containerColor = Color.Transparent,
            contentColor = BrandRed,
            indicator = { tabPositions ->
                if (pagerState.currentPage < tabPositions.size) {
                    Box(
                        modifier = Modifier
                            .tabIndicatorOffset(tabPositions[pagerState.currentPage])
                            .height(3.dp)
                            .padding(horizontal = 32.dp)
                            .background(BrandRed, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    )
                }
            },
            divider = { HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp) }
        ) {
            tabTitles.forEachIndexed { index, title ->
                val isSelected = pagerState.currentPage == index
                Tab(
                    selected = isSelected,
                    onClick = {
                        triggerHaptic()
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(index)
                        }
                    },
                    modifier = Modifier.testTag("watchlist_tab_$index")
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) PureWhite else LightGreyText,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // Swipeable Watchlist Contents using HorizontalPager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            // Categorize strictly by Movie (0), Series (1), Anime (2)
            val filteredList = remember(watchlist, page, selectedStatusFilter) {
                fun resolveTabForItem(item: AnimeEntity): Int {
                    val t = item.type?.trim()?.lowercase() ?: ""
                    val isAnimeItem = t == "anime" ||
                        t in listOf("releasing", "finished", "not_yet_released", "cancelled", "hiatus")
                    if (isAnimeItem) return 2
                    val isMb = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(item.id)
                    val mbResolved = if (isMb) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(item.id) else null
                    val isMovieItem = t == "movie" ||
                        (isMb && mbResolved != null && !mbResolved.isSeries) ||
                        (!isMb && t != "tv" && t != "series" && item.id >= 10_000_000)
                    return if (isMovieItem) 0 else 1
                }

                val categoryList = watchlist.filter { item ->
                    resolveTabForItem(item) == page
                }

                if (selectedStatusFilter == "COMPLETED") {
                    categoryList.filter { it.status == "COMPLETED" }
                } else {
                    categoryList.filter { it.status != "COMPLETED" }
                }
            }

            val categoryName = tabTitles[page]

            if (filteredList.isEmpty()) {
                val isCompletedFilter = selectedStatusFilter == "COMPLETED"
                WatchlistEmptyState(
                    categoryName = categoryName,
                    isCompleted = isCompletedFilter,
                    onExploreClick = onExploreClick
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("watchlist_list_$page")
                ) {
                    val uniqueFiltered = com.example.ui.components.DuplicateSafeLazyKeys.deduplicate(filteredList) { it.id }
                    items(uniqueFiltered, key = { it.id }) { item ->
                        MaQiAshDisintegrationBox(
                            isDisintegrating = disintegratingItemId == item.id,
                            onDisintegrated = {
                                onRemove(item.id)
                                com.example.ui.components.MaQiToaster.info("Removed '${item.title}' from Watchlist")
                                if (disintegratingItemId == item.id) {
                                    disintegratingItemId = null
                                }
                            },
                            accentColor = BrandRed,
                            modifier = Modifier.animateItem()
                        ) {
                            WatchlistItemCard(
                                item = item,
                                onClick = { onAnimeClick(item.id) },
                                onRemove = { itemToRemove = item },
                                onMarkCompleted = { itemToMarkCompleted = item },
                                onProgressChange = { onProgressChange(item.id, it) },
                                onPlayClick = { onPlayCustomStream(item) }
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Modal dialog for marking item as Completed (or unmarking if already completed)
    itemToMarkCompleted?.let { item ->
        val isAlreadyCompleted = item.status == "COMPLETED"
        AlertDialog(
            onDismissRequest = { itemToMarkCompleted = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(BrandRed.copy(alpha = 0.15f), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Completed",
                            tint = BrandRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isAlreadyCompleted) "Move Status" else "Mark Completed",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            },
            containerColor = com.example.ui.theme.MaQiDesign.Surface,
            shape = com.example.ui.theme.MaQiDesign.DialogShape,
            textContentColor = LightGreyText,
            text = {
                Text(
                    text = if (isAlreadyCompleted) {
                        "Move '${item.title}' to Plan to Watch?"
                    } else {
                        "Mark '${item.title}' as completed?"
                    },
                    color = LightGreyText,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        triggerHaptic()
                        if (isAlreadyCompleted) {
                            onStatusChange(item.id, "PLAN_TO_WATCH")
                        } else {
                            onStatusChange(item.id, "COMPLETED")
                            if (item.totalEpisodes != null && item.totalEpisodes > 0) {
                                onProgressChange(item.id, item.totalEpisodes)
                            }
                        }
                        itemToMarkCompleted = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandRed, contentColor = onBrandColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("confirm_mark_completed_watchlist_button")
                ) {
                    Text(if (isAlreadyCompleted) "Move" else "Complete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToMarkCompleted = null }) {
                    Text("Cancel", color = LightGreyText)
                }
            }
        )
    }

    // Modal dialog for removing item from Watchlist
    itemToRemove?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToRemove = null },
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
            containerColor = com.example.ui.theme.MaQiDesign.Surface,
            shape = com.example.ui.theme.MaQiDesign.DialogShape,
            textContentColor = LightGreyText,
            text = {
                Text(
                    text = "Remove '${item.title}' from watchlist?",
                    color = LightGreyText,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        triggerHaptic()
                        disintegratingItemId = item.id
                        itemToRemove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = PureWhite),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("confirm_remove_watchlist_button")
                ) {
                    Text(stringResource(R.string.btn_remove), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToRemove = null }) {
                    Text(stringResource(R.string.btn_cancel), color = LightGreyText)
                }
            }
        )
    }
}

@Composable
fun WatchlistEmptyState(
    categoryName: String,
    isCompleted: Boolean,
    onExploreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val BrandRed = MaterialTheme.colorScheme.primary
    val emptyTitle = if (isCompleted) "No Completed $categoryName" else "Your $categoryName Watchlist is Empty"
    val emptyMessage = if (isCompleted) {
        "Shows and movies you mark as finished will appear here."
    } else {
        "Save your favorite $categoryName from Home or Search to track episodes and stream easily."
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            // High-end layered circular icon container
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                BrandRed.copy(alpha = 0.22f),
                                BrandRed.copy(alpha = 0.06f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(76.dp),
                    shape = CircleShape,
                    color = DeepGrey.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, BrandRed.copy(alpha = 0.4f)),
                    shadowElevation = 8.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = if (isCompleted) Color(0xFF22C55E) else BrandRed,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = emptyTitle,
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = emptyMessage,
                color = LightGreyText,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Modern Primary Action CTA Button
            Button(
                onClick = onExploreClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandRed,
                    contentColor = com.example.ui.theme.LocalOnThemeColor.current
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 13.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                modifier = Modifier.testTag("watchlist_empty_explore_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Explore $categoryName",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
fun WatchlistItemCard(
    item: AnimeEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onMarkCompleted: () -> Unit,
    onProgressChange: (Int) -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val BrandRed = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val onBrandColor = com.example.ui.theme.LocalOnThemeColor.current
    val triggerHaptic = rememberHapticFeedback()
    val isCompleted = item.status == "COMPLETED"
    val glassBorderBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                Color.Black.copy(alpha = 0.35f),
                Color.White.copy(alpha = 0.10f)
            )
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .bouncyClickable(pressedScale = 0.96f) { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DeepGrey.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, glassBorderBrush),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Live Stream Poster Action Image with Play Button Badge
            Box(
                modifier = Modifier
                    .size(width = 78.dp, height = 108.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, BorderGrey.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            ) {
                AsyncImage(
                    model = item.coverImage,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                // High contrast stream overlay trigger
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.65f)
                                )
                            )
                        )
                        .hapticClickable(onClick = onPlayClick),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(BrandRed, shape = CircleShape)
                            .border(1.5.dp, PureWhite.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Quick Stream",
                            tint = onBrandColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Text/Metrics and local controls
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = item.title,
                    fontFamily = MazzardFontFamily,
                    color = PureWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Stats & Metadata row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Star rating badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .background(PureBlack.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .border(0.5.dp, BorderGrey.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = StarHighlight,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${item.score}",
                            color = TertiaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Status Badge
                    val label = if (isCompleted) "Completed" else item.status.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
                    Text(
                        text = label,
                        color = if (isCompleted) Color(0xFF22C55E) else onBrandColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(
                                if (isCompleted) Color(0xFF22C55E).copy(alpha = 0.18f) else BrandRed,
                                RoundedCornerShape(6.dp)
                            )
                            .border(
                                0.5.dp,
                                if (isCompleted) Color(0xFF22C55E).copy(alpha = 0.5f) else Color.Transparent,
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Watch progress trackers
                val isMbItem = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(item.id)
                val isMovie = item.type?.equals("movie", ignoreCase = true) == true ||
                    (!isMbItem && item.id >= 10_000_000 && item.totalEpisodes == 1)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isMovie) "Feature Film" else "Episode ${item.episodeProgress} / ${item.totalEpisodes ?: "?"}",
                        color = LightGreyText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )

                    if (!isMovie) {
                        // Compact plus/minus episode stepper
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(PureBlack, shape = RoundedCornerShape(8.dp))
                                .border(1.dp, BorderGrey.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .bouncyClickable(
                                        pressedScale = 0.85f,
                                        enabled = item.episodeProgress > 0
                                    ) {
                                        onProgressChange(item.episodeProgress - 1)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_remove),
                                    contentDescription = "Decrease",
                                    tint = if (item.episodeProgress > 0) PureWhite else LightGreyText.copy(alpha = 0.4f),
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .bouncyClickable(pressedScale = 0.85f) {
                                        onProgressChange(item.episodeProgress + 1)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Increase",
                                    tint = PureWhite,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Premium Progress bar with gradient glow
                val totalEpoch = item.totalEpisodes ?: 12
                val progress = if (totalEpoch > 0) (item.episodeProgress.toFloat() / totalEpoch.toFloat()).coerceIn(0f, 1f) else 0f
                val progressColors = if (isCompleted) {
                    listOf(Color(0xFF22C55E), Color(0xFF4ADE80), Color(0xFF86EFAC))
                } else null
                val progressGlow = if (isCompleted) Color(0x6622C55E) else null

                GradientGlowLinearProgressBar(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth(),
                    height = 3.5.dp,
                    glowRadius = 3.dp,
                    gradientColors = progressColors,
                    glowColor = progressGlow,
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Action Column: Completed Checkmark + Delete
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Checkmark / Complete Action
                IconButton(
                    onClick = {
                        triggerHaptic()
                        onMarkCompleted()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .background(
                            if (isCompleted) Color(0xFF22C55E).copy(alpha = 0.15f) else PureBlack.copy(alpha = 0.4f),
                            shape = CircleShape
                        )
                        .testTag("mark_completed_button_${item.id}")
                ) {
                    Icon(
                        imageVector = if (isCompleted) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                        contentDescription = if (isCompleted) "Completed" else "Mark as Completed",
                        tint = if (isCompleted) Color(0xFF22C55E) else LightGreyText.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Delete / Remove Item
                IconButton(
                    onClick = {
                        triggerHaptic()
                        onRemove()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .background(PureBlack.copy(alpha = 0.4f), shape = CircleShape)
                        .testTag("delete_item_button_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Remove item",
                        tint = Color(0xFFEF4444).copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun WatchlistGridPoster(
    item: AnimeEntity,
    onClick: () -> Unit,
    onPlayClick: () -> Unit
) {
    val BrandRed = MaterialTheme.colorScheme.primary
    val BorderGreyColor = com.example.ui.theme.BorderGrey
    val DeepGreyColor = com.example.ui.theme.DeepGrey
    val ContrastOnBrandColor = com.example.ui.theme.LocalOnThemeColor.current

    val glassBorderBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.05f),
                Color.Black.copy(alpha = 0.25f),
                Color.White.copy(alpha = 0.12f)
            )
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("watchlist_anime_card_${item.id}")
            .hapticClickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = DeepGreyColor.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, glassBorderBrush)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(8.dp))
        ) {
            AsyncImage(
                model = item.coverImage,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Premium Glossy Glassmorphism Reflection Overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.White.copy(alpha = 0.02f),
                                Color.Transparent,
                                Color.Transparent
                            )
                        )
                    )
            )

            // Play overlay trigger
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
                    .hapticClickable(onClick = onPlayClick),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(BrandRed, shape = RoundedCornerShape(50))
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Quick Stream",
                        tint = ContrastOnBrandColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
