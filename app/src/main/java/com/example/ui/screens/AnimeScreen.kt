package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.*
import coil.compose.AsyncImage
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import com.example.data.model.MovieGenreCard
import com.example.data.model.MovieGenreCardDefaults
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.theme.LocalShowLabels
import com.example.ui.theme.*
import com.example.ui.components.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.luminance
import com.example.data.moviebox.AnimeFilterTab
import com.example.data.moviebox.CategoryFeedState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimeScreen(
    featuredAnime: Anime?,
    trendingList: List<Anime>,
    popularList: List<Anime>,
    animeHeroItems: List<Anime> = emptyList(),
    tabbedAnimeRankings: Map<String, List<Anime>> = emptyMap(),
    animeCategories: Map<String, List<Anime>>,
    allAnimationList: List<Anime> = emptyList(),
    continueWatchingList: List<ContinueWatchingEntity>,
    watchlist: List<com.example.data.local.AnimeEntity> = emptyList(),
    tmdbAnimeList: List<Anime> = emptyList(),
    selectedFilter: AnimeFilterTab = AnimeFilterTab.ALL,
    filterFeed: CategoryFeedState = CategoryFeedState(),
    onFilterSelect: (AnimeFilterTab) -> Unit = {},
    onLoadMoreFilter: () -> Unit = {},
    onLoadMoreAllGrid: () -> Unit = {},
    isLoadingMoreAllGrid: Boolean = false,
    isLoading: Boolean,
    isRefreshing: Boolean = false,
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onAnimeClick: (Int) -> Unit,
    onPlayDemo: (Anime) -> Unit,
    onPlayMovieServer: ((Anime, Int) -> Unit)? = null,
    onMovieGenreCardClick: (MovieGenreCard) -> Unit = {},
    onContinueWatchingPlay: (ContinueWatchingEntity) -> Unit = {},
    onDeleteContinueWatching: (ContinueWatchingEntity) -> Unit = {},
    onMarkContinueWatchingWatched: (ContinueWatchingEntity) -> Unit = {},
    onSeeAllClick: (String, List<Anime>) -> Unit = { _, _ -> },
    animeCollectionShelves: List<com.example.data.moviebox.MobileFranchiseShelf> = emptyList(),
    onCollectionClick: (String, String) -> Unit = { _, _ -> },
    onScrollChanged: (Int) -> Unit = {},
    onSearchShortcut: () -> Unit = {},
    onSearchShortcutWithQuery: (String) -> Unit = {},
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val coroutineScope = rememberCoroutineScope()
    val sharedPrefs = remember { context.getSharedPreferences("aniflux_profile_prefs", android.content.Context.MODE_PRIVATE) }
    val isAdultModeEnabled = sharedPrefs.getBoolean("adult_mode", false)
    val lazyListState = rememberLazyListState()
    var handledScrollToTopTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    var scrollToTopJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger == handledScrollToTopTrigger) return@LaunchedEffect
        handledScrollToTopTrigger = scrollToTopTrigger
        if (scrollToTopJob?.isActive == true) return@LaunchedEffect
        if (lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0) {
            return@LaunchedEffect
        }
        scrollToTopJob = coroutineScope.launch {
            try {
                lazyListState.animateScrollToItem(0)
            } finally {
                scrollToTopJob = null
            }
        }
    }

    var previousAnimeIndex by remember { mutableIntStateOf(lazyListState.firstVisibleItemIndex) }
    var previousAnimeOffset by remember { mutableIntStateOf(lazyListState.firstVisibleItemScrollOffset) }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset
        }.collect { (currIndex, currOffset) ->
            if (currIndex == 0 && currOffset <= 30) {
                // At top -> Always Expanded
                AppThemeConfig.setCompactScrolled(false)
            } else if (currIndex > previousAnimeIndex || (currIndex == previousAnimeIndex && currOffset > previousAnimeOffset + 10)) {
                // Scrolling DOWN -> Compact
                AppThemeConfig.setCompactScrolled(true)
            } else if (currIndex < previousAnimeIndex || (currIndex == previousAnimeIndex && currOffset < previousAnimeOffset - 10)) {
                // Scrolling UP -> Expanded
                AppThemeConfig.setCompactScrolled(false)
            }
            previousAnimeIndex = currIndex
            previousAnimeOffset = currOffset
        }
    }

    var visibleAnimationCount by rememberSaveable { mutableIntStateOf(30) }

    val resolvedAnimationList = remember(allAnimationList, animeCategories) {
        if (allAnimationList.isNotEmpty()) {
            allAnimationList
        } else {
            com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                animeCategories.values.flatten()
            )
        }
    }

    var lastScrolledFilter by rememberSaveable { mutableStateOf(selectedFilter.name) }
    LaunchedEffect(selectedFilter) {
        if (lastScrolledFilter != selectedFilter.name) {
            lastScrolledFilter = selectedFilter.name
            lazyListState.scrollToItem(0)
        }
    }

    LaunchedEffect(lazyListState, resolvedAnimationList.size, selectedFilter, filterFeed.items.size, filterFeed.hasMore, filterFeed.isLoadingMore) {
        snapshotFlow {
            val lastVisible = lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = lazyListState.layoutInfo.totalItemsCount
            lastVisible to total
        }.collect { (lastVisible, total) ->
            if (total > 0 && lastVisible >= total - 5) {
                if (selectedFilter == AnimeFilterTab.ALL) {
                    if (visibleAnimationCount < resolvedAnimationList.size) {
                        visibleAnimationCount = (visibleAnimationCount + 30).coerceAtMost(resolvedAnimationList.size)
                    } else {
                        onLoadMoreAllGrid()
                    }
                } else if (filterFeed.hasMore && !filterFeed.isLoading && !filterFeed.isLoadingMore) {
                    onLoadMoreFilter()
                }
            }
        }
    }

    var peekedAnime by remember { mutableStateOf<Anime?>(null) }

    BackHandler(enabled = selectedFilter != AnimeFilterTab.ALL) {
        onFilterSelect(AnimeFilterTab.ALL)
    }

    val pickRandomFromJsonCatalog: () -> Unit = {
        val jsonPool = if (selectedFilter != AnimeFilterTab.ALL && filterFeed.items.isNotEmpty()) {
            filterFeed.items
        } else if (allAnimationList.isNotEmpty()) {
            allAnimationList
        } else {
            resolvedAnimationList.ifEmpty {
                com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(trendingList + popularList)
            }
        }
        if (jsonPool.isNotEmpty()) {
            val currentId = peekedAnime?.id
            val candidates = if (jsonPool.size > 1 && currentId != null) {
                jsonPool.filter { it.id != currentId }
            } else {
                jsonPool
            }
            peekedAnime = (candidates.ifEmpty { jsonPool }).random()
        }
    }

    CompositionLocalProvider(
        LocalSeeAllClick provides onSeeAllClick,
        LocalPosterPeekCallback provides { anime -> peekedAnime = anime }
    ) {
        if (selectedFilter == AnimeFilterTab.ALL && isLoading && trendingList.isEmpty()) {
            AnimeScreenSkeleton(modifier = modifier)
        } else if (selectedFilter == AnimeFilterTab.ALL && !isLoading && trendingList.isEmpty() && animeCategories.values.all { it.isEmpty() }) {
            GlobalErrorView(
                title = "Couldn't Load Anime Catalog",
                message = errorMessage ?: "Unable to fetch anime list. Check your internet connection and try again.",
                onRetry = onRetry,
                modifier = modifier
            )
        } else {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(com.example.ui.theme.MaQiDesign.Background)
            ) {
                PersistentSearchBar(
                    query = "",
                    onQueryChange = { q -> onSearchShortcutWithQuery(q) },
                    isLoading = false,
                    onClearQuery = {},
                    showLogo = true,
                    currentRoute = "anime",
                    onSearch = onSearchShortcut,
                    onSearchBarClick = onSearchShortcut,
                    onShuffleClick = pickRandomFromJsonCatalog
                )

                val pullRefreshState = rememberPullToRefreshState()

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        triggerHaptic()
                        onRefresh()
                    },
                    state = pullRefreshState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("anime_pull_to_refresh"),
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullRefreshState,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter),
                            containerColor = com.example.ui.theme.MaQiDesign.CardElevated,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                ) {
                    val featuredList = remember(animeHeroItems, featuredAnime, trendingList, popularList) {
                        if (animeHeroItems.isNotEmpty()) {
                            animeHeroItems
                        } else {
                            val list = mutableListOf<Anime>()
                            if (featuredAnime != null) list.add(featuredAnime)
                            if (trendingList.isNotEmpty()) {
                                list.addAll(trendingList.take(6))
                            } else if (popularList.isNotEmpty()) {
                                list.addAll(popularList.take(6))
                            }
                            com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(list)
                        }
                    }

                    val animeRankingOrder = remember(tabbedAnimeRankings) {
                        tabbedAnimeRankings.keys.toList().take(10)
                    }

                    val animeCategoryChips = remember {
                        listOf("All", "Japanese Anime", "Animated Movies", "Donghua", "Hindi Dub", "Action", "Romance", "Fantasy", "Sci-Fi")
                    }

                    val visibleChunked = remember(resolvedAnimationList, visibleAnimationCount) {
                        resolvedAnimationList.take(visibleAnimationCount).chunked(3)
                    }

                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (false && selectedFilter != AnimeFilterTab.ALL) {
                            if (filterFeed.isLoading && filterFeed.items.isEmpty()) {
                                item(key = "anime_filter_loading", contentType = "loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(280.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = themeColor,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                            } else if (filterFeed.errorMessage != null && filterFeed.items.isEmpty()) {
                                item(key = "anime_filter_error", contentType = "error") {
                                    GlobalErrorView(
                                        title = "Couldn't Load ${selectedFilter.label}",
                                        message = filterFeed.errorMessage,
                                        onRetry = onRefresh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(300.dp)
                                    )
                                }
                            } else {
                                val filterHero = filterFeed.heroItems.ifEmpty { filterFeed.items.take(6) }
                                if (filterHero.isNotEmpty()) {
                                    item(key = "anime_filter_hero_${selectedFilter.name}", contentType = "hero_carousel") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 11.8f)
                                        ) {
                                            AnimeHeroCarousel(
                                                featuredList = filterHero,
                                                onAnimeClick = onAnimeClick,
                                                onPlayDemo = onPlayDemo,
                                                sections = emptyList(),
                                                animeCategories = emptyMap(),
                                                onSeeAllClick = onSeeAllClick
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                    }
                                }

                                // Interleave Normal Poster Shelves with Pop-Out & Collection shelves
                                val filterPopOutShelves = filterFeed.shelves.entries.filter { (shelfTitle, shelfList) ->
                                    shelfList.isNotEmpty() && (
                                        shelfList.any { !it.customCardImage.isNullOrBlank() } ||
                                            shelfTitle.contains("Classic Toon", ignoreCase = true) ||
                                            shelfTitle.contains("Classic", ignoreCase = true)
                                        )
                                }
                                val filterPopOutKeys = filterPopOutShelves.map { it.key }.toSet()
                                val normalFilterShelves = filterFeed.shelves.entries.filter {
                                    it.value.isNotEmpty() && it.key !in filterPopOutKeys
                                }
                                val activeFilterCols = filterFeed.collectionShelves.filter { it.items.isNotEmpty() }
                                var afPopIdx = 0
                                var afColIdx = 0

                                normalFilterShelves.forEachIndexed { idx, (shelfTitle, shelfList) ->
                                    item(
                                        key = "af_shelf_${selectedFilter.name}_$shelfTitle",
                                        contentType = "clean_shelf"
                                    ) {
                                        MovieBoxCleanShelfRow(
                                            title = shelfTitle,
                                            items = shelfList,
                                            onAnimeClick = onAnimeClick,
                                            onSeeAllClick = onSeeAllClick
                                        )
                                    }

                                    val remNormal = normalFilterShelves.size - 1 - idx
                                    val remCols = activeFilterCols.size - afColIdx
                                    if (afPopIdx < filterPopOutShelves.size) {
                                        val (popTitle, popList) = filterPopOutShelves[afPopIdx]
                                        afPopIdx++
                                        item(
                                            key = "af_popout_${selectedFilter.name}_$popTitle",
                                            contentType = "popular_mix"
                                        ) {
                                            PopularMixSquareRow(
                                                items = popList,
                                                onAnimeClick = onAnimeClick,
                                                title = popTitle
                                            )
                                        }
                                    } else if (afColIdx < activeFilterCols.size &&
                                        (remNormal < remCols || idx % 2 == 0 || normalFilterShelves.size <= 3)
                                    ) {
                                        val cIdx = afColIdx
                                        val colShelf = activeFilterCols[cIdx]
                                        afColIdx++
                                        item(
                                            key = "af_col_shelf_${selectedFilter.name}_${cIdx}_${colShelf.title}",
                                            contentType = "collection_shelf"
                                        ) {
                                            MovieBoxFranchiseShelfRow(
                                                title = colShelf.title,
                                                items = colShelf.items,
                                                isPortraitPopOut = colShelf.isPortraitPopOut,
                                                onCollectionClick = { col ->
                                                    onCollectionClick(col.id, col.title)
                                                }
                                            )
                                        }
                                    }
                                }
                                while (afPopIdx < filterPopOutShelves.size) {
                                    val (popTitle, popList) = filterPopOutShelves[afPopIdx]
                                    afPopIdx++
                                    item(
                                        key = "af_popout_${selectedFilter.name}_$popTitle",
                                        contentType = "popular_mix"
                                    ) {
                                        PopularMixSquareRow(
                                            items = popList,
                                            onAnimeClick = onAnimeClick,
                                            title = popTitle
                                        )
                                    }
                                }
                                while (afColIdx < activeFilterCols.size) {
                                    val cIdx = afColIdx
                                    val colShelf = activeFilterCols[cIdx]
                                    afColIdx++
                                    item(
                                        key = "af_col_shelf_${selectedFilter.name}_${cIdx}_${colShelf.title}",
                                        contentType = "collection_shelf"
                                    ) {
                                        MovieBoxFranchiseShelfRow(
                                            title = colShelf.title,
                                            items = colShelf.items,
                                            isPortraitPopOut = colShelf.isPortraitPopOut,
                                            onCollectionClick = { col ->
                                                onCollectionClick(col.id, col.title)
                                            }
                                        )
                                    }
                                }

                                item(key = "anime_filter_header_${selectedFilter.name}", contentType = "header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(18.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(themeColor)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Browse ${selectedFilter.label}",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontFamily = MazzardFontFamily,
                                                color = Color.White
                                            )
                                        )
                                    }
                                }

                                val filterChunked = filterFeed.items.chunked(3)
                                itemsIndexed(
                                    items = filterChunked,
                                    key = { idx, row -> "af_${selectedFilter.name}_${idx}_${row.firstOrNull()?.id ?: 0}" },
                                    contentType = { _, _ -> "animation_3col_row" }
                                ) { _, rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { anime ->
                                            Box(modifier = Modifier.weight(1f)) {
                                                AnimeGridPosterCard(
                                                    anime = anime,
                                                    onClick = { onAnimeClick(anime.id) }
                                                )
                                            }
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (filterFeed.isLoadingMore) {
                                    item(key = "anime_filter_loading_more", contentType = "loading_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(26.dp),
                                                color = themeColor,
                                                strokeWidth = 2.5.dp
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "filter_bottom_padding", contentType = "spacer") {
                                Spacer(modifier = Modifier.height(76.dp))
                            }
                        } else {
                        // ==========================================
                        // HERO CAROUSEL
                        // ==========================================
                        if (featuredList.isNotEmpty()) {
                            item(key = "hero_carousel", contentType = "hero_carousel") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 11.4f)
                                        .graphicsLayer {
                                            if (lazyListState.firstVisibleItemIndex <= 1) {
                                                val scrollOffset = lazyListState.firstVisibleItemScrollOffset.toFloat()
                                                translationY = (scrollOffset * 0.35f).coerceAtMost(160f)
                                                alpha = (1f - (scrollOffset / 600f)).coerceIn(0.2f, 1f)
                                                val s = (1f - (scrollOffset / 3000f)).coerceIn(0.92f, 1f)
                                                scaleX = s
                                                scaleY = s
                                            }
                                        }
                                ) {
                                    AnimeHeroCarousel(
                                        featuredList = featuredList,
                                        onAnimeClick = onAnimeClick,
                                        onPlayDemo = onPlayDemo,
                                        sections = emptyList(),
                                        animeCategories = animeCategories,
                                        onSeeAllClick = onSeeAllClick
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }

                        // ==========================================
                        // 1. CONTINUE WATCHING (Anime History)
                        // ==========================================
                        if (continueWatchingList.isNotEmpty()) {
                            item(key = "continue_watching", contentType = "continue_watching") {
                                ContinueWatchingSection(
                                    continueWatchingList = continueWatchingList,
                                    onPlayClick = onContinueWatchingPlay,
                                    onDeleteClick = onDeleteContinueWatching,
                                    onViewDetailsClick = { cw -> onAnimeClick(cw.animeId) },
                                    onMarkWatchedClick = onMarkContinueWatchingWatched
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }

                        val allPopOutAnimeShelves = animeCategories.entries.filter { (shelfTitle, list) ->
                            list.isNotEmpty() && (
                                list.any { !it.customCardImage.isNullOrBlank() } ||
                                    shelfTitle.contains("Anime Classics", ignoreCase = true) ||
                                    shelfTitle.contains("Classic Anime", ignoreCase = true)
                                )
                        }
                        val allPopOutAnimeKeys = allPopOutAnimeShelves.map { it.key }.toSet()

                        // ==========================================
                        // 2. TOP ANIME (Multi-Tab Ranked Shelf)
                        // ==========================================
                        if (tabbedAnimeRankings.values.any { it.isNotEmpty() }) {
                            item(key = "anime_tabbed_rankings", contentType = "tabbed_ranked_shelf") {
                                TabbedRankedShelfSection(
                                    sectionTitle = "Top Anime",
                                    tabOrder = animeRankingOrder,
                                    tabItemsMap = tabbedAnimeRankings,
                                    onSubTabSelected = {},
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClick
                                )
                            }
                        }

                        // ==========================================
                        // 3. CATEGORIES QUICK STRIP
                        // ==========================================
                        item(key = "anime_categories_strip", contentType = "tab_categories") {
                            TabCategoriesStrip(
                                tabLabel = "Animation",
                                genres = animeCategoryChips,
                                onGenreClick = { picked ->
                                    onSeeAllClick(picked, emptyList())
                                }
                            )
                        }

                        // ==========================================
                        // 4. INTERLEAVED CURATED ANIME SHELVES & COLLECTIONS
                        //    Alternates normal poster rows with Pop-Out & Collection shelves
                        //    (never bunching all unique cards together at the top)
                        // ==========================================
                        val normalAnimeShelves = animeCategories.entries.filter {
                            it.value.isNotEmpty() && it.key !in allPopOutAnimeKeys
                        }
                        val activeAnimeCollections = animeCollectionShelves.filter { it.items.isNotEmpty() }
                        var popOutAnimeIdx = 0
                        var colAnimeIdx = 0

                        normalAnimeShelves.forEachIndexed { idx, (shelfTitle, list) ->
                            item(
                                key = "mb_anime_shelf_$shelfTitle",
                                contentType = "clean_shelf"
                            ) {
                                MovieBoxCleanShelfRow(
                                    title = shelfTitle,
                                    items = list,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClick
                                )
                            }

                            val remNormal = normalAnimeShelves.size - 1 - idx
                            val remCols = activeAnimeCollections.size - colAnimeIdx
                            if (popOutAnimeIdx < allPopOutAnimeShelves.size) {
                                val (popTitle, popList) = allPopOutAnimeShelves[popOutAnimeIdx]
                                popOutAnimeIdx++
                                item(
                                    key = "mb_anime_popout_$popTitle",
                                    contentType = "popular_mix"
                                ) {
                                    PopularMixSquareRow(
                                        items = popList,
                                        onAnimeClick = onAnimeClick,
                                        title = popTitle
                                    )
                                }
                            } else if (colAnimeIdx < activeAnimeCollections.size &&
                                (remNormal < remCols || idx % 2 == 0 || normalAnimeShelves.size <= 4)
                            ) {
                                val cIdx = colAnimeIdx
                                val colShelf = activeAnimeCollections[cIdx]
                                colAnimeIdx++
                                item(
                                    key = "mb_anime_col_${cIdx}_${colShelf.title}",
                                    contentType = "collection_shelf"
                                ) {
                                    MovieBoxFranchiseShelfRow(
                                        title = colShelf.title,
                                        items = colShelf.items,
                                        isPortraitPopOut = colShelf.isPortraitPopOut,
                                        onCollectionClick = { col ->
                                            onCollectionClick(col.id, col.title)
                                        }
                                    )
                                }
                            }
                        }

                        while (popOutAnimeIdx < allPopOutAnimeShelves.size) {
                            val (popTitle, popList) = allPopOutAnimeShelves[popOutAnimeIdx]
                            popOutAnimeIdx++
                            item(
                                key = "mb_anime_popout_$popTitle",
                                contentType = "popular_mix"
                            ) {
                                PopularMixSquareRow(
                                    items = popList,
                                    onAnimeClick = onAnimeClick,
                                    title = popTitle
                                )
                            }
                        }

                        while (colAnimeIdx < activeAnimeCollections.size) {
                            val cIdx = colAnimeIdx
                            val colShelf = activeAnimeCollections[cIdx]
                            colAnimeIdx++
                            item(
                                key = "mb_anime_col_${cIdx}_${colShelf.title}",
                                contentType = "collection_shelf"
                            ) {
                                MovieBoxFranchiseShelfRow(
                                    title = colShelf.title,
                                    items = colShelf.items,
                                    isPortraitPopOut = colShelf.isPortraitPopOut,
                                    onCollectionClick = { col ->
                                        onCollectionClick(col.id, col.title)
                                    }
                                )
                            }
                        }

                        // ==========================================
                        // 7. EXPLORE ANIMATION VAULT: 3-COLUMN ENDLESS GRID
                        // ==========================================
                        if (resolvedAnimationList.isNotEmpty()) {
                            item(key = "animation_header", contentType = "header") {
                                Text(
                                    text = "All Animation",
                                    color = PureWhite,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = PlusJakartaSansFontFamily,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }

                            val rowKeys = com.example.ui.components.DuplicateSafeLazyKeys.buildUniqueKeys(
                                visibleChunked,
                                "anim_row"
                            ) { row -> row.firstOrNull()?.id ?: row.hashCode() }
                            items(
                                count = visibleChunked.size,
                                key = { idx -> rowKeys[idx] },
                                contentType = { "animation_3col_row" }
                            ) { idx ->
                                val rowItems = visibleChunked[idx]
                                Row(
                                    modifier = Modifier
                                        .animateItem()
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { anime ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            AnimeGridPosterCard(
                                                anime = anime,
                                                onClick = { onAnimeClick(anime.id) }
                                            )
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (visibleAnimationCount < resolvedAnimationList.size || isLoadingMoreAllGrid) {
                                item(key = "loading_more_animation", contentType = "loading_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            color = themeColor,
                                            strokeWidth = 2.5.dp
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "bottom_padding", contentType = "spacer") {
                            Spacer(modifier = Modifier.height(76.dp))
                        }
                        }
                    }

                    // Floating Back to Top Button
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lazyListState.firstVisibleItemIndex > 3,
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 24.dp)
                    ) {
                        FloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    lazyListState.animateScrollToItem(0)
                                }
                            },
                            containerColor = Color(0xFF22222E),
                            contentColor = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Scroll to top",
                                tint = Color.White
                            )
                        }
                    }
                }
        }

        // Section-Aware Long-Press 3D Poster Peek & Shuffle Preview Modal (MovieBox Anime Catalog)
        MaQiPosterPeekDialog(
            anime = peekedAnime,
            isAnimeSection = true,
            onDismiss = { peekedAnime = null },
            onPlayNow = { anime -> onPlayDemo(anime) },
            onOpenDetails = { anime -> onAnimeClick(anime.id) },
            onShuffleAgain = pickRandomFromJsonCatalog
        )
        }
    }
}

@Composable
private fun AnimeFilterPillBar(
    selectedFilter: AnimeFilterTab,
    onSelectFilter: (AnimeFilterTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val themeColor = LocalThemeColor.current
    val onTheme = if (themeColor.luminance() > 0.55f) Color.Black else Color.White
    val rowState = rememberLazyListState()
    val tabs = remember { AnimeFilterTab.entries }

    LaunchedEffect(selectedFilter) {
        val idx = tabs.indexOf(selectedFilter)
        if (idx >= 0) {
            rowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(PureBlack)
            .testTag("anime_filter_pill_bar")
    ) {
        items(tabs, key = { it.name }) { tab ->
            val isSelected = tab == selectedFilter
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) themeColor else com.example.ui.theme.MaQiDesign.CardElevated,
                animationSpec = tween(200),
                label = "anime_pill_bg_${tab.name}"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) onTheme else Color.White.copy(alpha = 0.82f),
                animationSpec = tween(200),
                label = "anime_pill_text_${tab.name}"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) themeColor else Color.White.copy(alpha = 0.12f),
                animationSpec = tween(200),
                label = "anime_pill_border_${tab.name}"
            )

            Surface(
                onClick = { onSelectFilter(tab) },
                shape = RoundedCornerShape(50),
                color = bgColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("anime_filter_pill_${tab.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}


@Composable
fun AnimeScreenSkeleton(
    modifier: Modifier = Modifier
) {
    val brush = animeShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(55.dp)
                .background(brush)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .background(brush)
        )

        Spacer(modifier = Modifier.height(16.dp))

        repeat(2) {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(180.dp)
                        .height(20.dp)
                        .background(brush, shape = RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(4) {
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .height(168.dp)
                                .background(brush, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun animeShimmerBrush(
    showShimmer: Boolean = true,
    targetValue: Float = 1200f
): Brush {
    return if (showShimmer) {
        val shimmerColors = listOf(
            Color(0xFF0F0F0F),
            Color(0xFF222222),
            Color(0xFF0F0F0F),
        )

        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        val translateAnimation = transition.animateFloat(
            initialValue = 0f,
            targetValue = targetValue,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300)
            ),
            label = "shimmer_animation"
        )

        Brush.linearGradient(
            colors = shimmerColors,
            start = Offset.Zero,
            end = Offset(x = translateAnimation.value, y = translateAnimation.value)
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color.Transparent, Color.Transparent),
            start = Offset.Zero,
            end = Offset.Zero
        )
    }
}

@Composable
fun SeasonalAnimeRow(
    trendingList: List<Anime>,
    popularList: List<Anime>,
    animeCategories: Map<String, List<Anime>>,
    onAnimeClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val onSeeAllClick = LocalSeeAllClick.current
    val WhiteColor = Color(0xFFFFFFFF)

    val seasonalItems = remember { com.example.data.model.anime.AnimeCuratedSections.seasons }

    // Aggregate all unique available anime as candidates
    val allAnime = remember(trendingList, popularList, animeCategories) {
        val set = mutableSetOf<Anime>()
        set.addAll(trendingList)
        set.addAll(popularList)
        animeCategories.values.forEach { set.addAll(it) }
        set.toList()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Seasonal Anime ✨",
                color = WhiteColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = seasonalItems,
                key = { "${it.season}_${it.year}" },
                contentType = { "seasonal_item" }
            ) { item ->
                // Filter matching titles from real catalog
                val toSend = remember(item, allAnime) {
                    item.filterCatalog(allAnime)
                }

                // Strictly use verified, distinct, unique covers for this specific season
                val covers = remember(item, toSend) {
                    val list = item.representativeCovers.toMutableList()
                    if (list.size < 3) {
                        for (anime in toSend) {
                            val poster = anime.coverImage?.large
                            if (poster != null && poster !in list) {
                                list.add(poster)
                            }
                            if (list.size >= 3) break
                        }
                    }
                    list.take(3)
                }

                Box(
                    modifier = Modifier
                        .animateItem()
                        .width(200.dp)
                        .height(98.dp)
                        .bouncyClickable(pressedScale = 0.94f) {
                            onSeeAllClick("${item.season} ${item.year} Hot List", toSend)
                        }
                        .testTag("seasonal_card_${item.season.lowercase()}_${item.year}")
                ) {
                    // 1. The main card background (lower portion)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF2D2E31).copy(alpha = 0.95f),
                                        Color(0xFF1B1C1E).copy(alpha = 0.95f)
                                    )
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        // Right-side text layout
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .align(Alignment.CenterEnd)
                                .width(110.dp), // Take the right half of the card
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Upper half: Season & Year
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, end = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = item.season,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.year.toString(),
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Lower half of right side: HOT LIST banner with rounded bottom-right
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .background(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0xFF000000).copy(alpha = 0.3f),
                                                Color(0xFF000000).copy(alpha = 0.5f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(bottomEnd = 12.dp)
                                    )
                                    .border(
                                        width = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.05f),
                                        shape = RoundedCornerShape(bottomEnd = 12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "HOT LIST",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    fontStyle = FontStyle.Italic,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }

                    // 2. The 3-poster overlapping stack on the left side (protruding beautifully)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp)
                            .width(85.dp)
                            .height(94.dp) // High enough to protrude above the 76.dp card!
                    ) {
                        // Poster 3 (Back-most, right-most)
                        if (covers.size > 2) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 28.dp, y = (-2).dp)
                                    .width(44.dp)
                                    .height(62.dp),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                AsyncImage(
                                    model = covers[2],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }

                        // Poster 2 (Middle)
                        if (covers.size > 1) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 14.dp, y = (-8).dp)
                                    .width(48.dp)
                                    .height(70.dp),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
                            ) {
                                AsyncImage(
                                    model = covers[1],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }

                        // Poster 1 (Front-most, left-most)
                        if (covers.isNotEmpty()) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 0.dp, y = (-14).dp)
                                    .width(54.dp)
                                    .height(78.dp),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                colors = CardDefaults.cardColors(containerColor = Color.DarkGray)
                            ) {
                                AsyncImage(
                                    model = covers[0],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioSpotlightRow(
    trendingList: List<Anime>,
    popularList: List<Anime>,
    animeCategories: Map<String, List<Anime>>,
    onAnimeClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val onSeeAllClick = LocalSeeAllClick.current
    val WhiteColor = Color(0xFFFFFFFF)

    val studioItems = remember { com.example.data.model.anime.AnimeCuratedSections.studios }

    // Aggregate all unique available anime as candidates
    val allAnime = remember(trendingList, popularList, animeCategories) {
        val set = mutableSetOf<Anime>()
        set.addAll(trendingList)
        set.addAll(popularList)
        animeCategories.values.forEach { set.addAll(it) }
        set.toList()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Studio Spotlight ⚡",
                color = WhiteColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = studioItems,
                key = { it.name },
                contentType = { "studio_item" }
            ) { item ->
                // Filter covers for this studio
                val toSend = remember(item, allAnime) {
                    item.filterCatalog(allAnime)
                }

                // Distinct verified studio covers
                val covers = remember(item, toSend) {
                    val list = item.representativeCovers.toMutableList()
                    if (list.size < 3) {
                        for (anime in toSend) {
                            val poster = anime.coverImage?.large
                            if (poster != null && poster !in list) {
                                list.add(poster)
                            }
                            if (list.size >= 3) break
                        }
                    }
                    list.take(3)
                }

                Box(
                    modifier = Modifier
                        .animateItem()
                        .width(200.dp)
                        .height(98.dp)
                        .bouncyClickable(pressedScale = 0.94f) {
                            onSeeAllClick("${item.name} Masterpieces", toSend)
                        }
                        .testTag("studio_card_${item.name.lowercase().replace(" ", "_")}")
                ) {
                    // Main Card Background
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(item.startColor.copy(alpha = 0.95f), item.endColor.copy(alpha = 0.95f))
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        // Text Column (Right side)
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .align(Alignment.CenterEnd)
                                .width(110.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, end = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = item.name,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // STUDIO HUB Banner at bottom
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .background(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0xFF000000).copy(alpha = 0.3f),
                                                Color(0xFF000000).copy(alpha = 0.5f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(bottomEnd = 12.dp)
                                    )
                                    .border(
                                        width = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.05f),
                                        shape = RoundedCornerShape(bottomEnd = 12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "STUDIO HUB",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    fontStyle = FontStyle.Italic,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }

                    // 3-Poster Overlapping Stack
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp)
                            .width(85.dp)
                            .height(94.dp)
                    ) {
                        // Poster 3 (Back-most)
                        if (covers.size > 2) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 28.dp, y = (-2).dp)
                                    .width(44.dp)
                                    .height(62.dp),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                AsyncImage(
                                    model = covers[2],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }

                        // Poster 2 (Middle)
                        if (covers.size > 1) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 14.dp, y = (-8).dp)
                                    .width(48.dp)
                                    .height(70.dp),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
                            ) {
                                AsyncImage(
                                    model = covers[1],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }

                        // Poster 1 (Front-most)
                        if (covers.isNotEmpty()) {
                            Card(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = 0.dp, y = (-14).dp)
                                    .width(54.dp)
                                    .height(78.dp),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                colors = CardDefaults.cardColors(containerColor = Color.DarkGray)
                            ) {
                                AsyncImage(
                                    model = covers[0],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Movie horizontal cards slider where the user can place their own custom posters.
 * Tapping any card opens the Ranked Genre Movies Screen with rank number rows (#1, #2, #3...).
 */
@Composable
fun AnimeMovieGenreCardsSection(
    title: String = "Movie Collections & Universes 🎬",
    subtitle: String = "Tap any genre to explore ranked movies",
    cards: List<MovieGenreCard> = MovieGenreCardDefaults.defaultCards,
    onCardClick: (MovieGenreCard) -> Unit,
    cardWidthDp: Int = 230,
    cardHeightDp: Int = 132,
    useFrostedBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        fontSize = 17.sp,
                        letterSpacing = (-0.2).sp
                    )
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFFAAAAAA),
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Horizontal slider of wide custom poster cards
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val movieCardKeys = com.example.ui.components.DuplicateSafeLazyKeys.buildUniqueKeys(
                cards,
                "movie_card"
            ) { it.id }
            items(
                count = cards.size,
                key = { idx -> movieCardKeys[idx] }
            ) { idx ->
                val card = cards[idx]
                val cardAccentColor = remember(card.accentColorHex) {
                    try {
                        Color(android.graphics.Color.parseColor(card.accentColorHex))
                    } catch (_: Exception) {
                        themeColor
                    }
                }

                Card(
                    modifier = Modifier
                        .width(cardWidthDp.dp)
                        .height(cardHeightDp.dp)
                        .testTag("movie_genre_card_${card.id}")
                        .clickable {
                            triggerHaptic()
                            onCardClick(card)
                        },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cardAccentColor.copy(alpha = 0.45f)),
                    colors = CardDefaults.cardColors(containerColor = com.example.ui.theme.MaQiDesign.Card),
                    elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Custom Poster Image (User can set their own poster URL)
                        AsyncImage(
                            model = card.posterUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Dark gradient overlays
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.35f),
                                            Color.Black.copy(alpha = 0.15f),
                                            Color.Black.copy(alpha = 0.88f)
                                        )
                                    )
                                )
                        )

                        // Top right badge if present
                        if (!card.badge.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(bottomStart = 8.dp),
                                color = cardAccentColor.copy(alpha = 0.88f),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Text(
                                    text = card.badge.uppercase(),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }

                        // Bottom info area with frosted glass bar or standard overlay
                        if (useFrostedBadge) {
                            // Centered/Bottom Frosted Glass Bar matching Screenshot
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(vertical = 5.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = card.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        letterSpacing = 0.3.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            // Standard bottom layout with Title & Subtitle
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = card.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = card.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color(0xFFD0D0D0),
                                            fontSize = 10.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Ranked ▶",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = cardAccentColor,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3-Column Grid Poster Card for Animation endless scroll section
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AnimeGridPosterCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeColor = LocalThemeColor.current
    val onPosterPeek = LocalPosterPeekCallback.current
    val triggerHaptic = rememberHapticFeedback()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .combinedClickable(
                onClick = {
                    triggerHaptic()
                    onClick()
                },
                onLongClick = {
                    if (onPosterPeek != null) {
                        triggerHaptic()
                        onPosterPeek(anime)
                    }
                }
            )
            .maqiCardDepth(shape = RoundedCornerShape(12.dp), edgeStrength = 0.28f, sheenStrength = 0.10f)
            .testTag("anime_grid_card_${anime.id}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = com.example.ui.theme.MaQiDesign.Card),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            ) {
                AsyncImage(
                    model = anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Top ambient shadow
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.70f), Color.Transparent)
                            )
                        )
                )

                // Rating Glass Badge
                val formattedRating = remember(anime.averageScore) {
                    val s = anime.averageScore
                    if (s != null && s > 0) String.format(java.util.Locale.US, "%.1f", s / 10f) else null
                }
                if (formattedRating != null) {
                    Surface(
                        color = Color(0xD90E0E12),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.15f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 6.dp, top = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "★",
                                color = Color(0xFFFFD700),
                                fontSize = 9.5.sp
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = formattedRating,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                // Bottom gradient for metadata
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                )

                // Episode count or Movie format tag inside poster bottom
                val isMovie = anime.status == "movie" || (anime.duration ?: 0) > 80
                Surface(
                    color = Color.Black.copy(alpha = 0.70f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 6.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = if (isMovie) "MOVIE" else "EP ${anime.episodes}",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                    )
                }
            }

            // Anime Title
            if (LocalShowLabels.current) {
                Text(
                    text = anime.displayTitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 11.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}
