package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import com.example.ui.components.MaQiSwipeAction
import com.example.ui.components.MaQiSwipeActionsBox
import com.example.ui.components.maqiEdgeBounce
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AnimeEntity
import com.example.data.moviebox.MovieBoxCatalogBridge
import com.example.ui.components.DuplicateSafeLazyKeys
import com.example.ui.components.MaQiAshDisintegrationBox
import com.example.ui.components.MaQiToaster
import com.example.ui.components.captureContainerOrigin
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MaQiSheetDragHandle
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StarHighlight
import com.example.ui.theme.bouncyClickable
import com.example.ui.theme.bouncyCombinedClickable
import com.example.ui.theme.hapticClickable
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.rememberHapticFeedback
import java.util.Locale
import kotlinx.coroutines.launch

private enum class WatchlistSortOption(val label: String) {
    RECENT("Recent"),
    TITLE("A–Z"),
    RATING("Rating")
}

private fun resolveWatchlistCategoryTab(item: AnimeEntity): Int {
    val t = item.type?.trim()?.lowercase() ?: ""
    val isAnimeItem = t == "anime" ||
        t in listOf("releasing", "finished", "not_yet_released", "cancelled", "hiatus")
    if (isAnimeItem) return 3 // Anime
    val isMb = MovieBoxCatalogBridge.isMovieBoxId(item.id)
    val mbResolved = if (isMb) MovieBoxCatalogBridge.resolve(item.id) else null
    val isMovieItem = t == "movie" ||
        (isMb && mbResolved != null && !mbResolved.isSeries) ||
        (!isMb && t != "tv" && t != "series" && item.id >= 10_000_000)
    return if (isMovieItem) 1 else 2 // Movie (1) or Series (2)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun WatchlistScreen(
    watchlist: List<AnimeEntity>,
    onAnimeClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onProgressChange: (Int, Int) -> Unit, // id, newProgress
    onStatusChange: (Int, String) -> Unit = { _, _ -> },
    onPlayCustomStream: (AnimeEntity) -> Unit,
    onExploreClick: () -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
    }
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val triggerHaptic = rememberHapticFeedback()
    val coroutineScope = rememberCoroutineScope()

    val tabTitles = listOf(
        "All",
        stringResource(R.string.watchlist_tab_movie),
        stringResource(R.string.watchlist_tab_series),
        stringResource(R.string.watchlist_tab_anime)
    )
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabTitles.size })

    var selectedStatusFilter by remember { mutableStateOf("PENDING") } // "PENDING" or "COMPLETED"
    var isGridView by remember { mutableStateOf(prefs.getBoolean("watchlist_view_mode_grid", true)) }
    var sortOption by remember { mutableStateOf(WatchlistSortOption.RECENT) }
    var showSortMenu by remember { mutableStateOf(false) }

    var itemActionTarget by remember { mutableStateOf<AnimeEntity?>(null) }
    var itemToRemove by remember { mutableStateOf<AnimeEntity?>(null) }
    var disintegratingItemId by remember { mutableStateOf<Int?>(null) }
    var itemToMarkCompleted by remember { mutableStateOf<AnimeEntity?>(null) }

    val statusFilteredAll = remember(watchlist, selectedStatusFilter) {
        if (selectedStatusFilter == "COMPLETED") {
            watchlist.filter { it.status == "COMPLETED" }
        } else {
            watchlist.filter { it.status != "COMPLETED" }
        }
    }

    val tabCounts = remember(statusFilteredAll) {
        val counts = IntArray(4)
        counts[0] = statusFilteredAll.size
        statusFilteredAll.forEach { item ->
            val catIdx = resolveWatchlistCategoryTab(item)
            if (catIdx in 1..3) counts[catIdx]++
        }
        counts
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaQiDesign.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Sleek Top Header: Back (when opened from Profile) + Title + Count + Sort + Grid/List Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onBackClick != null) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaQiDesign.Card)
                                .border(0.8.dp, MaQiDesign.Border, CircleShape)
                                .hapticClickable {
                                    triggerHaptic()
                                    onBackClick()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                    Text(
                        text = stringResource(R.string.my_watchlist),
                        fontFamily = MazzardFontFamily,
                        color = PureWhite,
                        fontSize = if (onBackClick != null) 20.sp else 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (statusFilteredAll.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaQiDesign.CardElevated)
                                .border(0.7.dp, MaQiDesign.Border, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${statusFilteredAll.size}",
                                color = LightGreyText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Sort Pill + Dropdown
                    Box {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .pressScaleEffect(0.95f)
                                .clip(RoundedCornerShape(50))
                                .background(MaQiDesign.Card)
                                .border(0.8.dp, MaQiDesign.Border, RoundedCornerShape(50))
                                .hapticClickable {
                                    triggerHaptic()
                                    showSortMenu = true
                                }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Sort",
                                tint = LightGreyText,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = sortOption.label,
                                color = PureWhite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                        }

                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = MaQiDesign.Surface
                        ) {
                            WatchlistSortOption.entries.forEach { opt ->
                                val selected = opt == sortOption
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = opt.label,
                                                color = if (selected) PureWhite else LightGreyText,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                fontFamily = MazzardFontFamily
                                            )
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = themeColor,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        triggerHaptic()
                                        sortOption = opt
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }

                    // Grid / List Toggle
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .pressScaleEffect(0.92f)
                            .clip(CircleShape)
                            .background(MaQiDesign.Card)
                            .border(0.8.dp, MaQiDesign.Border, CircleShape)
                            .hapticClickable {
                                triggerHaptic()
                                isGridView = !isGridView
                                prefs.edit().putBoolean("watchlist_view_mode_grid", isGridView).apply()
                            }
                            .testTag("watchlist_view_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.Default.ViewList else Icons.Filled.GridView,
                            contentDescription = if (isGridView) "Switch to List View" else "Switch to Grid View",
                            tint = PureWhite,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            // 2. Unified MaQiDesign Saved / Watched Segmented Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaQiDesign.Card)
                        .border(0.8.dp, MaQiDesign.Border, RoundedCornerShape(50))
                        .padding(3.dp)
                        .testTag("watchlist_status_segmented_control"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isPending = selectedStatusFilter == "PENDING"
                    val pendingBg by animateColorAsState(
                        targetValue = if (isPending) MaQiDesign.CardElevated else Color.Transparent,
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        label = "wl_pending_bg"
                    )
                    Box(
                        modifier = Modifier
                            .pressScaleEffect(0.95f)
                            .clip(RoundedCornerShape(50))
                            .background(pendingBg)
                            .then(
                                if (isPending) Modifier.border(0.7.dp, MaQiDesign.BorderStrong, RoundedCornerShape(50))
                                else Modifier
                            )
                            .clickable {
                                if (!isPending) {
                                    triggerHaptic()
                                    selectedStatusFilter = "PENDING"
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("watchlist_segment_pending"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.watchlist_filter_pending),
                            color = if (isPending) PureWhite else LightGreyText,
                            fontSize = 12.sp,
                            fontWeight = if (isPending) FontWeight.SemiBold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    val isCompleted = selectedStatusFilter == "COMPLETED"
                    val completedBg by animateColorAsState(
                        targetValue = if (isCompleted) MaQiDesign.CardElevated else Color.Transparent,
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        label = "wl_completed_bg"
                    )
                    Box(
                        modifier = Modifier
                            .pressScaleEffect(0.95f)
                            .clip(RoundedCornerShape(50))
                            .background(completedBg)
                            .then(
                                if (isCompleted) Modifier.border(0.7.dp, MaQiDesign.BorderStrong, RoundedCornerShape(50))
                                else Modifier
                            )
                            .clickable {
                                if (!isCompleted) {
                                    triggerHaptic()
                                    selectedStatusFilter = "COMPLETED"
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("watchlist_segment_completed"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.watchlist_filter_completed),
                            color = if (isCompleted) PureWhite else LightGreyText,
                            fontSize = 12.sp,
                            fontWeight = if (isCompleted) FontWeight.SemiBold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }

            // 3. Category Filter Chips (All • Movie • Series • Anime) with Live Counts
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(tabTitles) { index, title ->
                    val isSelected = pagerState.currentPage == index
                    val count = tabCounts.getOrElse(index) { 0 }
                    val chipBg by animateColorAsState(
                        targetValue = if (isSelected) themeColor.copy(alpha = 0.18f) else MaQiDesign.Card,
                        animationSpec = tween(180),
                        label = "wl_chip_bg_$index"
                    )
                    val chipBorder = if (isSelected) themeColor.copy(alpha = 0.65f) else MaQiDesign.Border
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .pressScaleEffect(0.95f)
                            .clip(RoundedCornerShape(50))
                            .background(chipBg)
                            .border(0.8.dp, chipBorder, RoundedCornerShape(50))
                            .clickable {
                                triggerHaptic()
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            }
                            .padding(horizontal = 13.dp)
                            .testTag("watchlist_tab_$index"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) PureWhite else LightGreyText,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily
                        )
                        if (count > 0) {
                            Text(
                                text = "$count",
                                color = if (isSelected) themeColor else LightGreyText.copy(alpha = 0.65f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaQiDesign.Border, thickness = 0.7.dp)

            // 4. Swipeable Watchlist Content (3-Col Poster Grid default / Clean List view)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val filteredList = remember(statusFilteredAll, page, sortOption) {
                    val base = if (page == 0) {
                        statusFilteredAll
                    } else {
                        statusFilteredAll.filter { resolveWatchlistCategoryTab(it) == page }
                    }
                    when (sortOption) {
                        WatchlistSortOption.RECENT -> base.sortedByDescending { it.addedAt }
                        WatchlistSortOption.TITLE -> base.sortedBy { it.title.lowercase(Locale.ROOT) }
                        WatchlistSortOption.RATING -> base.sortedByDescending { it.score }
                    }
                }

                val categoryName = if (page == 0) "Titles" else tabTitles[page]

                if (filteredList.isEmpty()) {
                    WatchlistEmptyState(
                        categoryName = categoryName,
                        isCompleted = selectedStatusFilter == "COMPLETED",
                        onExploreClick = onExploreClick
                    )
                } else if (isGridView) {
                    val uniqueFiltered = DuplicateSafeLazyKeys.deduplicate(filteredList) { it.id }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("watchlist_list_$page")
                    ) {
                        items(uniqueFiltered, key = { it.id }) { item ->
                            MaQiAshDisintegrationBox(
                                isDisintegrating = disintegratingItemId == item.id,
                                onDisintegrated = {
                                    onRemove(item.id)
                                    MaQiToaster.info("Removed '${item.title}' from Watchlist")
                                    if (disintegratingItemId == item.id) {
                                        disintegratingItemId = null
                                    }
                                },
                                accentColor = themeColor,
                                modifier = Modifier.animateItem()
                            ) {
                                WatchlistGridItemCard(
                                    item = item,
                                    themeColor = themeColor,
                                    onClick = { onAnimeClick(item.id) },
                                    onLongPress = {
                                        triggerHaptic()
                                        itemActionTarget = item
                                    }
                                )
                            }
                        }
                    }
                } else {
                    val uniqueFiltered = DuplicateSafeLazyKeys.deduplicate(filteredList) { it.id }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .maqiEdgeBounce()
                            .testTag("watchlist_list_$page")
                    ) {
                        items(uniqueFiltered, key = { it.id }) { item ->
                            MaQiAshDisintegrationBox(
                                isDisintegrating = disintegratingItemId == item.id,
                                onDisintegrated = {
                                    onRemove(item.id)
                                    MaQiToaster.info("Removed '${item.title}' from Watchlist")
                                    if (disintegratingItemId == item.id) {
                                        disintegratingItemId = null
                                    }
                                },
                                accentColor = themeColor,
                                modifier = Modifier.animateItem()
                            ) {
                                com.example.ui.components.MaQiSwipeActionsBox(
                                    actions = listOf(
                                        com.example.ui.components.MaQiSwipeAction(
                                            label = "Remove",
                                            icon = Icons.Outlined.Delete,
                                            backgroundColor = Color(0xFFDC2626),
                                            onAction = { itemToRemove = item }
                                        )
                                    )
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
    }

    // Quick Action Bottom Sheet for Grid Card Long-Press / More Menu
    itemActionTarget?.let { item ->
        val isAlreadyCompleted = item.status == "COMPLETED"
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { itemActionTarget = null },
            sheetState = sheetState,
            containerColor = MaQiDesign.Surface,
            shape = MaQiDesign.SheetShape,
            scrimColor = MaQiDesign.Scrim,
            dragHandle = { MaQiSheetDragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AsyncImage(
                        model = item.coverImage,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 44.dp, height = 62.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaQiDesign.CardElevated)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            color = PureWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val meta = buildString {
                            if (item.score > 0.0) {
                                append("★ ${String.format(Locale.US, "%.1f", item.score)}")
                            }
                            val catLabel = when (resolveWatchlistCategoryTab(item)) {
                                1 -> "Movie"
                                3 -> "Anime"
                                else -> "Series"
                            }
                            if (isNotEmpty()) append(" • ")
                            append(catLabel)
                        }
                        Text(
                            text = meta,
                            color = LightGreyText,
                            fontSize = 12.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Play Now
                    WatchlistSheetActionRow(
                        icon = Icons.Default.PlayArrow,
                        label = "Play Now",
                        tint = themeColor,
                        onClick = {
                            triggerHaptic()
                            itemActionTarget = null
                            onPlayCustomStream(item)
                        }
                    )

                    // Mark Completed / Move to Pending
                    WatchlistSheetActionRow(
                        icon = if (isAlreadyCompleted) Icons.Outlined.CheckCircle else Icons.Default.CheckCircle,
                        label = if (isAlreadyCompleted) "Move to Saved" else "Mark Completed",
                        tint = if (isAlreadyCompleted) PureWhite else Color(0xFF22C55E),
                        onClick = {
                            triggerHaptic()
                            if (isAlreadyCompleted) {
                                onStatusChange(item.id, "PLAN_TO_WATCH")
                                MaQiToaster.info("Moved back to Saved")
                            } else {
                                onStatusChange(item.id, "COMPLETED")
                                if (item.totalEpisodes != null && item.totalEpisodes > 0) {
                                    onProgressChange(item.id, item.totalEpisodes)
                                }
                                MaQiToaster.success("Marked as Completed")
                            }
                            itemActionTarget = null
                        }
                    )

                    // Remove
                    WatchlistSheetActionRow(
                        icon = Icons.Outlined.Delete,
                        label = "Remove from Watchlist",
                        tint = MaQiDesign.Danger,
                        onClick = {
                            triggerHaptic()
                            val target = item
                            itemActionTarget = null
                            itemToRemove = target
                        }
                    )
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
                            .background(themeColor.copy(alpha = 0.14f), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Completed",
                            tint = themeColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isAlreadyCompleted) "Move Status" else "Mark Completed",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        fontFamily = MazzardFontFamily
                    )
                }
            },
            containerColor = MaQiDesign.Surface,
            shape = MaQiDesign.DialogShape,
            textContentColor = LightGreyText,
            text = {
                Text(
                    text = if (isAlreadyCompleted) {
                        "Move '${item.title}' back to Saved?"
                    } else {
                        "Mark '${item.title}' as completed?"
                    },
                    color = LightGreyText,
                    fontSize = 14.sp,
                    fontFamily = MazzardFontFamily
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
                    colors = ButtonDefaults.buttonColors(containerColor = themeColor, contentColor = onThemeColor),
                    shape = MaQiDesign.ControlShape,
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
                            .background(MaQiDesign.Danger.copy(alpha = 0.14f), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove",
                            tint = MaQiDesign.Danger,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "Remove Item",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        fontFamily = MazzardFontFamily
                    )
                }
            },
            containerColor = MaQiDesign.Surface,
            shape = MaQiDesign.DialogShape,
            textContentColor = LightGreyText,
            text = {
                Text(
                    text = "Remove '${item.title}' from watchlist?",
                    color = LightGreyText,
                    fontSize = 14.sp,
                    fontFamily = MazzardFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        triggerHaptic()
                        disintegratingItemId = item.id
                        itemToRemove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaQiDesign.Danger, contentColor = PureWhite),
                    shape = MaQiDesign.ControlShape,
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
private fun WatchlistSheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleEffect(0.98f)
            .clip(MaQiDesign.ControlShape)
            .background(MaQiDesign.CardElevated)
            .border(0.7.dp, MaQiDesign.Border, MaQiDesign.ControlShape)
            .hapticClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            color = if (tint == MaQiDesign.Danger) MaQiDesign.Danger else PureWhite,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = MazzardFontFamily
        )
    }
}

@Composable
private fun WatchlistGridItemCard(
    item: AnimeEntity,
    themeColor: Color,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val isCompleted = item.status == "COMPLETED"
    val isMovie = resolveWatchlistCategoryTab(item) == 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .bouncyCombinedClickable(
                pressedScale = 0.95f,
                onLongClick = onLongPress,
                onClick = onClick
            )
            .testTag("watchlist_anime_card_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaQiDesign.Card)
                .border(0.8.dp, MaQiDesign.Border, RoundedCornerShape(10.dp))
        ) {
            AsyncImage(
                model = item.coverImage,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle bottom scrim for crisp badge readability
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))
                        )
                    )
            )

            // Top-left completed check OR top-right rating
            if (isCompleted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC111216)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Completed",
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            if (item.score > 0.0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB809090B))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = StarHighlight,
                        modifier = Modifier.size(9.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", item.score),
                        color = PureWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }

            // Bottom-right quick menu trigger
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0x8809090B))
                    .clickable(onClick = onLongPress),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Options",
                    tint = PureWhite.copy(alpha = 0.92f),
                    modifier = Modifier.size(14.dp)
                )
            }

            // Bottom thin progress bar for series/anime with progress
            if (!isMovie && item.episodeProgress > 0 && item.totalEpisodes != null && item.totalEpisodes > 0) {
                val ratio = (item.episodeProgress.toFloat() / item.totalEpisodes.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(ratio)
                            .background(if (isCompleted) Color(0xFF4ADE80) else themeColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.title,
            color = PureWhite,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val metaText = when {
            isCompleted -> "Completed"
            isMovie -> "Movie"
            item.totalEpisodes != null && item.totalEpisodes > 0 -> "Ep ${item.episodeProgress}/${item.totalEpisodes}"
            else -> "Series"
        }
        Text(
            text = metaText,
            color = if (isCompleted) Color(0xFF4ADE80) else LightGreyText.copy(alpha = 0.78f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val emptyTitle = if (isCompleted) "No Completed $categoryName" else "No Saved $categoryName Yet"
    val emptyMessage = if (isCompleted) {
        "Movies and shows you finish will appear here."
    } else {
        "Save titles from Home or Search to quickly watch and track them here."
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaQiDesign.Card)
                    .border(0.8.dp, MaQiDesign.BorderStrong, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.BookmarkBorder,
                    contentDescription = null,
                    tint = if (isCompleted) Color(0xFF4ADE80) else themeColor,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = emptyTitle,
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = emptyMessage,
                color = LightGreyText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = MazzardFontFamily,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = onExploreClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeColor,
                    contentColor = onThemeColor
                ),
                shape = MaQiDesign.ButtonShape,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 11.dp),
                modifier = Modifier.testTag("watchlist_empty_explore_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Explore $categoryName",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        fontFamily = MazzardFontFamily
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
    val themeColor = LocalThemeColor.current
    val triggerHaptic = rememberHapticFeedback()
    val isCompleted = item.status == "COMPLETED"
    val isMovie = resolveWatchlistCategoryTab(item) == 1

    Card(
        modifier = modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .bouncyClickable(pressedScale = 0.98f) { onClick() },
        shape = MaQiDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaQiDesign.Card),
        border = BorderStroke(0.8.dp, MaQiDesign.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Crisp poster thumbnail with subtle play badge
            Box(
                modifier = Modifier
                    .size(width = 62.dp, height = 88.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaQiDesign.CardElevated)
                    .hapticClickable(onClick = onPlayClick)
            ) {
                AsyncImage(
                    model = item.coverImage,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(Color(0xB809090B))
                        .border(0.8.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Quick Stream",
                        tint = PureWhite,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontFamily = MazzardFontFamily,
                    color = PureWhite,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.score > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = StarHighlight,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", item.score),
                                color = LightGreyText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }

                    val statusText = when {
                        isCompleted -> "Completed"
                        isMovie -> "Movie"
                        else -> "Ep ${item.episodeProgress} / ${item.totalEpisodes ?: "?"}"
                    }
                    Text(
                        text = statusText,
                        color = if (isCompleted) Color(0xFF4ADE80) else LightGreyText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }

                if (!isMovie) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(MaQiDesign.CardElevated)
                                .border(0.7.dp, MaQiDesign.Border, RoundedCornerShape(7.dp))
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
                                    tint = if (item.episodeProgress > 0) PureWhite else LightGreyText.copy(alpha = 0.35f),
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

                        val totalEp = item.totalEpisodes ?: 12
                        val ratio = if (totalEp > 0) (item.episodeProgress.toFloat() / totalEp.toFloat()).coerceIn(0f, 1f) else 0f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaQiDesign.BorderStrong)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(ratio)
                                    .background(if (isCompleted) Color(0xFF4ADE80) else themeColor, RoundedCornerShape(50))
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        triggerHaptic()
                        onMarkCompleted()
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("mark_completed_button_${item.id}")
                ) {
                    Icon(
                        imageVector = if (isCompleted) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                        contentDescription = if (isCompleted) "Completed" else "Mark as Completed",
                        tint = if (isCompleted) Color(0xFF4ADE80) else LightGreyText.copy(alpha = 0.7f),
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = {
                        triggerHaptic()
                        onRemove()
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("delete_item_button_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Remove item",
                        tint = MaQiDesign.Danger.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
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
    val themeColor = LocalThemeColor.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaQiDesign.Card)
            .border(0.8.dp, MaQiDesign.Border, RoundedCornerShape(10.dp))
            .hapticClickable(onClick = onClick)
            .testTag("watchlist_anime_card_${item.id}")
    ) {
        AsyncImage(
            model = item.coverImage,
            contentDescription = item.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .align(Alignment.Center)
                .clip(CircleShape)
                .background(Color(0xB809090B))
                .border(0.8.dp, themeColor.copy(alpha = 0.65f), CircleShape)
                .hapticClickable(onClick = onPlayClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Quick Stream",
                tint = PureWhite,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
