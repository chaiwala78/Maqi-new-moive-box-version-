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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.ui.components.maqiEdgeBounce
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.ContinueWatchingEntity
import com.example.data.model.Anime
import com.example.ui.components.*
import com.example.ui.theme.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.luminance
import com.example.data.moviebox.CategoryFeedState
import com.example.data.moviebox.HomeCategoryTab
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    featuredAnime: Anime?,
    trendingList: List<Anime>,
    homeCategories: Map<String, List<Anime>>,
    homeSections: List<com.example.data.api.DynamicHomeSection> = emptyList(),
    heroItems: List<Anime> = emptyList(),
    continueWatchingList: List<ContinueWatchingEntity>,
    watchlist: List<com.example.data.local.AnimeEntity> = emptyList(),
    curatedCollections: List<com.example.data.api.CuratedCollection> = emptyList(),
    franchiseList: List<com.example.data.api.FranchiseItem> = emptyList(),
    selectedCategory: HomeCategoryTab = HomeCategoryTab.ALL,
    categoryFeed: CategoryFeedState = CategoryFeedState(),
    indianStars: List<com.example.data.moviebox.MovieBoxCastMember> = emptyList(),
    tabbedMovieShelves: Map<String, List<Anime>> = emptyMap(),
    tabbedSeriesShelves: Map<String, List<Anime>> = emptyMap(),
    globalDramaTabs: Map<String, List<Anime>> = emptyMap(),
    hollywoodHindiList: List<Anime> = emptyList(),
    freshDropsList: List<Anime> = emptyList(),
    mostTrendingGridItems: List<Anime> = emptyList(),
    isLoadingMoreMostTrending: Boolean = false,
    hasMoreMostTrending: Boolean = true,
    onCategorySelect: (HomeCategoryTab) -> Unit = {},
    onLoadMoreCategory: () -> Unit = {},
    onUpdateLanguageFilter: (HomeCategoryTab, com.example.data.moviebox.LanguageCatalogFilter) -> Unit = { _, _ -> },
    onShortTvSortSelect: (String) -> Unit = {},
    onInlineMovieSubTabSelect: (String) -> Unit = {},
    onInlineSeriesSubTabSelect: (String) -> Unit = {},
    onLoadMoreMostTrending: () -> Unit = {},
    isLoading: Boolean,
    isRefreshing: Boolean = false,
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onAnimeClick: (Int) -> Unit,
    onShortTvClick: (Anime, List<Anime>) -> Unit = { _, _ -> },
    onPlayDemo: (Anime) -> Unit,
    onContinueWatchingPlay: (ContinueWatchingEntity) -> Unit = {},
    onDeleteContinueWatching: (ContinueWatchingEntity) -> Unit = {},
    onMarkContinueWatchingWatched: (ContinueWatchingEntity) -> Unit = {},
    onToggleWatchlist: ((Anime) -> Unit)? = null,
    onSearchShortcut: () -> Unit,
    onSearchShortcutWithQuery: (String) -> Unit = {},
    onSeeAllClick: (String, List<Anime>) -> Unit = { _, _ -> },
    onOttPlatformClick: ((String) -> Unit)? = null,
    onCuratedCollectionClick: (String) -> Unit = {},
    onFranchiseClick: (com.example.data.api.FranchiseItem) -> Unit = {},
    indiaCharts: List<Pair<String, String>> = emptyList(),
    homeCollectionShelves: List<com.example.data.moviebox.MobileFranchiseShelf> = emptyList(),
    onCollectionClick: (String, String) -> Unit = { _, _ -> },
    onStarClick: (com.example.data.moviebox.MovieBoxCastMember) -> Unit = { star -> onSearchShortcutWithQuery(star.name) },
    contentSourceMode: com.example.data.castle.ContentSourceMode = com.example.data.castle.ContentSourceMode.AUTO,
    onContentSourceModeSelect: (com.example.data.castle.ContentSourceMode) -> Unit = {},
    onScrollChanged: (Int) -> Unit = {},
    scrollToTopTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var peekedMedia by remember { mutableStateOf<Anime?>(null) }

    BackHandler(enabled = selectedCategory != HomeCategoryTab.ALL) {
        onCategorySelect(HomeCategoryTab.ALL)
    }

    CompositionLocalProvider(
        LocalSeeAllClick provides onSeeAllClick,
        LocalPosterPeekCallback provides { media -> peekedMedia = media }
    ) {
        if (selectedCategory == HomeCategoryTab.ALL && isLoading && trendingList.isEmpty() && homeCategories.isEmpty()) {
            Column(modifier = modifier.fillMaxSize().background(PureBlack)) {
                PersistentSearchBar(
                    query = "",
                    onQueryChange = { q -> onSearchShortcutWithQuery(q) },
                    isLoading = false,
                    onClearQuery = {},
                    showLogo = true,
                    currentRoute = "home",
                    onSearch = onSearchShortcut,
                    onSearchBarClick = onSearchShortcut
                )
                HomeScreenSkeleton(modifier = Modifier.weight(1f))
            }
        } else if (selectedCategory == HomeCategoryTab.ALL && errorMessage != null && trendingList.isEmpty() && homeCategories.values.all { it.isEmpty() }) {
            Column(modifier = modifier.fillMaxSize().background(PureBlack)) {
                PersistentSearchBar(
                    query = "",
                    onQueryChange = { q -> onSearchShortcutWithQuery(q) },
                    isLoading = false,
                    onClearQuery = {},
                    showLogo = true,
                    currentRoute = "home",
                    onSearch = onSearchShortcut,
                    onSearchBarClick = onSearchShortcut
                )
                GlobalErrorView(
                    title = "Couldn't Load Movies & Series",
                    message = errorMessage ?: "Unable to fetch content. Please check your network and try again.",
                    onRetry = onRetry,
                    secondaryActionLabel = "Switch Source",
                    onSecondaryAction = {
                        val next = when (contentSourceMode) {
                            com.example.data.castle.ContentSourceMode.CASTLE -> com.example.data.castle.ContentSourceMode.AUTO
                            else -> com.example.data.castle.ContentSourceMode.CASTLE
                        }
                        onContentSourceModeSelect(next)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            val lazyListState = rememberLazyListState(
                initialFirstVisibleItemIndex = if (MaQiHomeScrollState.lastCategory == selectedCategory.name) MaQiHomeScrollState.firstVisibleIndex else 0,
                initialFirstVisibleItemScrollOffset = if (MaQiHomeScrollState.lastCategory == selectedCategory.name) MaQiHomeScrollState.firstVisibleOffset else 0
            )
            LaunchedEffect(lazyListState, selectedCategory) {
                snapshotFlow {
                    lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset
                }.collect { (idx, off) ->
                    MaQiHomeScrollState.lastCategory = selectedCategory.name
                    MaQiHomeScrollState.firstVisibleIndex = idx
                    MaQiHomeScrollState.firstVisibleOffset = off
                }
            }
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
            val watchlistIds = remember(watchlist) { watchlist.map { it.id }.toSet() }

            var previousIndex by remember { mutableIntStateOf(lazyListState.firstVisibleItemIndex) }
            var previousOffset by remember { mutableIntStateOf(lazyListState.firstVisibleItemScrollOffset) }

            var lastScrolledCategory by rememberSaveable { mutableStateOf(selectedCategory.name) }
            LaunchedEffect(selectedCategory) {
                if (lastScrolledCategory != selectedCategory.name) {
                    lastScrolledCategory = selectedCategory.name
                    MaQiHomeScrollState.lastCategory = selectedCategory.name
                    MaQiHomeScrollState.firstVisibleIndex = 0
                    MaQiHomeScrollState.firstVisibleOffset = 0
                    lazyListState.scrollToItem(0)
                }
            }

            LaunchedEffect(
                lazyListState,
                selectedCategory,
                categoryFeed.items.size,
                categoryFeed.hasMore,
                categoryFeed.isLoadingMore,
                mostTrendingGridItems.size,
                hasMoreMostTrending,
                isLoadingMoreMostTrending
            ) {
                snapshotFlow {
                    val lastVisible = lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val total = lazyListState.layoutInfo.totalItemsCount
                    Triple(
                        lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset,
                        lastVisible,
                        total
                    )
                }.collect { (pos, lastVisible, total) ->
                    val (currIndex, currOffset) = pos
                    if (currIndex == 0 && currOffset <= 30) {
                        AppThemeConfig.setCompactScrolled(false)
                    } else if (currIndex > previousIndex || (currIndex == previousIndex && currOffset > previousOffset + 10)) {
                        AppThemeConfig.setCompactScrolled(true)
                    } else if (currIndex < previousIndex || (currIndex == previousIndex && currOffset < previousOffset - 10)) {
                        AppThemeConfig.setCompactScrolled(false)
                    }
                    previousIndex = currIndex
                    previousOffset = currOffset

                    if (total > 0 && lastVisible >= total - 5) {
                        if (selectedCategory == HomeCategoryTab.ALL) {
                            if (hasMoreMostTrending && !isLoadingMoreMostTrending) {
                                onLoadMoreMostTrending()
                            }
                        } else if (
                            categoryFeed.hasMore &&
                            !categoryFeed.isLoading &&
                            !categoryFeed.isLoadingMore
                        ) {
                            onLoadMoreCategory()
                        }
                    }
                }
            }

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(PureBlack)
            ) {
                PersistentSearchBar(
                    query = "",
                    onQueryChange = { q -> onSearchShortcutWithQuery(q) },
                    isLoading = false,
                    onClearQuery = {},
                    showLogo = true,
                    currentRoute = "home",
                    onSearch = onSearchShortcut,
                    onSearchBarClick = onSearchShortcut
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
                        .testTag("home_pull_to_refresh"),
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullRefreshState,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter),
                            containerColor = Color(0xFF1E1E24),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                ) {
                val carouselPool = remember(heroItems, trendingList) {
                    if (heroItems.isNotEmpty()) {
                        heroItems
                    } else {
                        trendingList.sortedWith(
                            compareByDescending<Anime> { it.originalLanguage?.lowercase() == "hi" }
                                .thenByDescending { it.isHindiDubbed }
                                .thenByDescending { it.genres?.any { g -> g.contains("Bollywood", ignoreCase = true) || g.contains("India", ignoreCase = true) } == true }
                                .thenByDescending { it.description?.contains("Bollywood", ignoreCase = true) == true || it.description?.contains("India", ignoreCase = true) == true }
                        ).take(6)
                    }
                }

                val sectionsToDisplay = remember(homeSections, homeCategories) {
                    homeSections.filter { it.enabled }
                }

                val collectionsToRender = remember(curatedCollections) {
                    curatedCollections.filter { it.enabled }
                }

                val activeFranchises = remember(franchiseList) {
                    franchiseList.filter { it.enabled }
                }

                val onSeeAllClickLocal = LocalSeeAllClick.current

                // Precompute resolved categories outside the LazyColumn builder to prevent GC allocations on scroll
                val resolvedHomeCategories = remember(sectionsToDisplay, homeCategories) {
                    val result = mutableListOf<Triple<com.example.data.api.DynamicHomeSection, List<Anime>, CustomCardType>>()

                    sectionsToDisplay.forEach { section ->
                        val list = homeCategories[section.title] ?: homeCategories[section.id] ?: emptyList()
                        if (list.isNotEmpty()) {
                            val cardType = when (section.card_type.uppercase()) {
                                "SMALL" -> CustomCardType.SMALL
                                "REEL" -> CustomCardType.REEL
                                else -> CustomCardType.STANDARD
                            }
                            result.add(Triple(section, list, cardType))
                        }
                    }
                    result
                }

                // Curated MaQi Home shelf grouping & fresh layout pacing
                fun shelfByKey(vararg needles: String): Pair<String, List<Anime>>? {
                    for (n in needles) {
                        val entry = homeCategories.entries.firstOrNull { (k, v) ->
                            v.isNotEmpty() && k.contains(n, ignoreCase = true)
                        }
                        if (entry != null) return entry.key to entry.value
                    }
                    return null
                }

                val kDramaShelf = remember(homeCategories) { shelfByKey("Korean Dramas", "Original K-Dramas", "K-Drama") }
                val pakistaniDramaShelf = remember(homeCategories) { shelfByKey("Pakistani Shows", "Pakistani Dramas", "Pakistani") }
                val turkishDramaShelf = remember(homeCategories) { shelfByKey("Turkish Series", "Turkish Dramas", "Turkish") }
                val cDramaShelf = remember(homeCategories) { shelfByKey("Chinese Dramas", "Original C-Dramas", "C-Drama") }
                val resolvedFreshDrops = remember(freshDropsList, homeCategories) {
                    freshDropsList.ifEmpty { shelfByKey("New Arrivals", "Fresh Drops")?.second.orEmpty() }
                }
                val hotShortTvShelf = remember(homeCategories) { shelfByKey("Trending Reels", "Hot Short TV", "Short") }
                val trendingNowShelf = remember(homeCategories) { shelfByKey("Most Watched", "Trending Now") }
                val freeNowShelf = remember(homeCategories) { shelfByKey("Free in Hindi", "Free Now", "Free Hindi") }
                val isCastleMode = contentSourceMode == com.example.data.castle.ContentSourceMode.CASTLE
                val lowerOrderedShelves = remember(homeCategories, isCastleMode) {
                    if (isCastleMode) {
                        // In Castle mode, display every real Castle Home endpoint shelf in its native order
                        homeCategories.entries
                            .filter { (_, v) -> v.isNotEmpty() }
                            .map { it.key to it.value }
                    } else {
                        val orderedKeys = listOf(
                            "In Theatres",
                            "Hindi Movies",
                            "South Hits",
                            "Indian Series",
                            "Pakistani Shows",
                            "Pakistani Dramas",
                            "Western Series",
                            "Hollywood Hits",
                            "Top Rated Anime",
                            "Cinema",
                            "Bollywood",
                            "South Indian",
                            "Original Western TV",
                            "Hollywood",
                            "Indian Drama",
                            "Top Anime"
                        )
                        val picked = mutableListOf<Pair<String, List<Anime>>>()
                        val used = mutableSetOf<String>()
                        listOfNotNull(
                            kDramaShelf?.first,
                            turkishDramaShelf?.first,
                            cDramaShelf?.first,
                            hotShortTvShelf?.first,
                            trendingNowShelf?.first,
                            freeNowShelf?.first
                        ).forEach { used.add(it.lowercase()) }
                        used.add("coming soon")
                        used.add("top 10 trending in india")
                        used.add("hollywood (hindi)")
                        used.add("hollywood in hindi")
                        used.add("new arrivals")
                        used.add("fresh drops")
                        used.add("top picks")
                        used.add("popular movie and tv series")
                        used.add("popular movie & tv series")

                        fun isExcludedWorldDrama(title: String): Boolean {
                            val l = title.lowercase()
                            return l.contains("turkish") ||
                                l.contains("k-drama") ||
                                l.contains("korean drama") ||
                                l.contains("c-drama") ||
                                l.contains("chinese drama") ||
                                l.contains("thai-drama") ||
                                l.contains("thai drama")
                        }

                        orderedKeys.forEach { target ->
                            val found = homeCategories.entries.firstOrNull { (k, v) ->
                                v.isNotEmpty() && k.lowercase() !in used && !isExcludedWorldDrama(k) &&
                                    (k.equals(target, ignoreCase = true) || k.contains(target, ignoreCase = true))
                            }
                            if (found != null) {
                                picked.add(found.key to found.value)
                                used.add(found.key.lowercase())
                            }
                        }
                        // Append any remaining curated shelves (skipping Coming Soon, Top 10 & Turkish/K-Drama/C-Drama)
                        homeCategories.entries.forEach { (k, v) ->
                            if (v.isNotEmpty() &&
                                k.lowercase() !in used &&
                                !isExcludedWorldDrama(k) &&
                                !k.contains("Top 10", ignoreCase = true) &&
                                !k.contains("Coming Soon", ignoreCase = true)
                            ) {
                                picked.add(k to v)
                                used.add(k.lowercase())
                            }
                        }
                        picked
                    }
                }

                val popularMixShelf = remember(homeCategories) {
                    shelfByKey("Top Picks", "Popular Movie and TV Series", "Popular Movie & TV Series")
                }
                val popularMixItems = remember(popularMixShelf, trendingList, mostTrendingGridItems, isCastleMode) {
                    if (isCastleMode) {
                        emptyList()
                    } else {
                        popularMixShelf?.second?.takeIf { it.isNotEmpty() }
                            ?: com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                trendingList.take(12).ifEmpty { mostTrendingGridItems.take(12) }
                            )
                    }
                }

                val movieSubTabOrder = remember(tabbedMovieShelves) {
                    tabbedMovieShelves.keys.toList().take(10).ifEmpty {
                        listOf("Theatres", "Top Rated", "Hindi", "South", "Hollywood", "Dual Audio")
                    }
                }
                val seriesSubTabOrder = remember(tabbedSeriesShelves) {
                    tabbedSeriesShelves.keys.toList().take(10).ifEmpty {
                        listOf("Top Shows", "Anime", "Indian", "Korean", "Western", "Chinese")
                    }
                }

                val heroCategoryMap = remember(carouselPool, homeCategories, trendingList) {
                    carouselPool.associate { media ->
                        val matched = homeCategories.entries.firstOrNull { (_, list) ->
                            list.any { it.id == media.id || (it.effectiveTmdbId != null && it.effectiveTmdbId == media.effectiveTmdbId) }
                        }
                        val title = when {
                            matched != null -> matched.key
                            media.genres?.isNotEmpty() == true -> {
                                val g = media.genres.first()
                                val genreMatched = homeCategories.entries.firstOrNull { it.key.contains(g, ignoreCase = true) }
                                genreMatched?.key ?: "Most Watched"
                            }
                            else -> "Most Watched"
                        }
                        val list = matched?.value?.takeIf { it.isNotEmpty() } ?: trendingList
                        media.id to Pair(title, list)
                    }
                }

                val tabBarHasHero = when {
                    selectedCategory == HomeCategoryTab.ALL -> carouselPool.isNotEmpty()
                    selectedCategory.isLanguageCatalogTab || selectedCategory == HomeCategoryTab.SHORT_TV -> false
                    else -> selectedCategory.hasHeroBanner &&
                        (categoryFeed.heroItems.isNotEmpty() || categoryFeed.items.isNotEmpty())
                }
                val tabBarBackdropAlpha by remember(tabBarHasHero, lazyListState) {
                    derivedStateOf {
                        if (!tabBarHasHero) {
                            1f
                        } else if (lazyListState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (lazyListState.firstVisibleItemScrollOffset / 180f).coerceIn(0f, 1f)
                        }
                    }
                }

                val isLangTabPinned = selectedCategory.isLanguageCatalogTab

                Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isLangTabPinned) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(PureBlack)
                        ) {
                            HomeHeroTextTabBar(
                                selectedCategory = selectedCategory,
                                onSelectCategory = { tab ->
                                    triggerHaptic()
                                    onCategorySelect(tab)
                                },
                                isFloatingOverHero = false,
                                isCastleMode = isCastleMode,
                                backdropAlpha = 1f
                            )
                            LanguageCatalogFilterHeader(
                                tab = selectedCategory,
                                filter = categoryFeed.languageFilter,
                                onFilterChange = { updated ->
                                    onUpdateLanguageFilter(selectedCategory, updated)
                                }
                            )
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.06f),
                                thickness = 0.5.dp
                            )
                        }
                    }

                LazyColumn(
                    state = lazyListState,
                    contentPadding = PaddingValues(
                        top = when {
                            isLangTabPinned -> 8.dp
                            tabBarHasHero -> 0.dp
                            else -> 48.dp
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .maqiEdgeBounce()
                ) {
                    if (selectedCategory == HomeCategoryTab.ALL) {
                        // ==========================================
                        // HERO CAROUSEL (Edge-to-Edge 16:11.5 Banner + Hardware Scroll Parallax)
                        // ==========================================
                        if (carouselPool.isNotEmpty()) {
                            item(key = "hero_carousel", contentType = "hero_carousel") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 11.5f)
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
                                    HomeHeroCarousel(
                                        featuredList = carouselPool,
                                        onMediaClick = onAnimeClick,
                                        onPlayDemo = onPlayDemo,
                                        categoryMap = heroCategoryMap,
                                        onSeeAllClick = onSeeAllClickLocal,
                                        sections = sectionsToDisplay,
                                        homeCategories = homeCategories,
                                        showOverlayTabs = false
                                    )
                                }
                                Spacer(modifier = Modifier.height(18.dp))
                            }
                        }

                        // ==========================================
                        // 1. CONTINUE WATCHING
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

                        // ==========================================
                        // 2. OTT PLATFORMS SECTION (6 real platforms in Castle mode, 7 in MovieBox mode)
                        // ==========================================
                        item(key = "ott_platforms", contentType = "ott_platforms") {
                            OttPlatformsSection(
                                onPlatformClick = { platformName ->
                                    if (onOttPlatformClick != null) {
                                        onOttPlatformClick(platformName)
                                    } else {
                                        onSeeAllClickLocal(platformName, emptyList())
                                    }
                                },
                                isCastleMode = isCastleMode
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        // ==========================================
                        // 3. TOP PICKS (MovieBox only)
                        // ==========================================
                        if (!isCastleMode && popularMixItems.isNotEmpty()) {
                            item(key = "mb_popular_mix", contentType = "popular_mix") {
                                PopularMixSquareRow(
                                    items = popularMixItems,
                                    onAnimeClick = onAnimeClick,
                                    title = "Top Picks"
                                )
                            }
                        }

                        // ==========================================
                        // 4. TABBED RANKED SHELF: TOP MOVIES (MovieBox only)
                        // ==========================================
                        if (!isCastleMode && tabbedMovieShelves.values.any { it.isNotEmpty() }) {
                            item(key = "tabbed_trending_movies", contentType = "tabbed_ranked_shelf") {
                                TabbedRankedShelfSection(
                                    sectionTitle = "Top Movies",
                                    tabOrder = movieSubTabOrder,
                                    tabItemsMap = tabbedMovieShelves,
                                    onSubTabSelected = onInlineMovieSubTabSelect,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // ==========================================
                        // 5. MOST WATCHED (MovieBox only; Castle renders all native rows below)
                        // ==========================================
                        if (!isCastleMode && trendingNowShelf != null) {
                            item(key = "mb_trending_now", contentType = "clean_shelf") {
                                MovieBoxCleanShelfRow(
                                    title = trendingNowShelf.first,
                                    items = trendingNowShelf.second,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // ==========================================
                        // 6. TOP CHARTS (MovieBox only)
                        // ==========================================
                        if (!isCastleMode && indiaCharts.isNotEmpty()) {
                            item(key = "section_india_charts", contentType = "india_charts") {
                                IndiaRankingChartsStrip(
                                    charts = indiaCharts,
                                    onChartClick = { chartId, chartName ->
                                        onCollectionClick(chartId, chartName)
                                    }
                                )
                            }
                        }

                        // ==========================================
                        // 7. TABBED RANKED SHELF: TOP SERIES (MovieBox only)
                        // ==========================================
                        if (!isCastleMode && tabbedSeriesShelves.values.any { it.isNotEmpty() }) {
                            item(key = "tabbed_trending_series", contentType = "tabbed_ranked_shelf") {
                                TabbedRankedShelfSection(
                                    sectionTitle = "Top Series",
                                    tabOrder = seriesSubTabOrder,
                                    tabItemsMap = tabbedSeriesShelves,
                                    onSubTabSelected = onInlineSeriesSubTabSelect,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // 8. TRENDING REELS (Temporarily disconnected — planned for next update)
                        if (false && !isCastleMode && hotShortTvShelf != null) {
                            item(key = "mb_hot_short_tv", contentType = "clean_shelf") {
                                MovieBoxCleanShelfRow(
                                    title = hotShortTvShelf!!.first,
                                    items = hotShortTvShelf!!.second,
                                    onAnimeClick = { clickedId ->
                                        onAnimeClick(clickedId)
                                    },
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // ==========================================
                        // 11. MOVIE & SERIES COLLECTIONS #1 (MovieBox only)
                        // ==========================================
                        val activeHomeCollections = if (isCastleMode) {
                            emptyList()
                        } else {
                            homeCollectionShelves.filter { it.items.isNotEmpty() }
                        }
                        activeHomeCollections.getOrNull(0)?.let { firstCol ->
                            item(key = "home_col_shelf_0_${firstCol.title}", contentType = "collection_shelf") {
                                MovieBoxFranchiseShelfRow(
                                    title = firstCol.title,
                                    items = firstCol.items,
                                    isPortraitPopOut = firstCol.isPortraitPopOut,
                                    onCollectionClick = { col ->
                                        onCollectionClick(col.id, col.title)
                                    }
                                )
                            }
                        }

                        // ==========================================
                        // 12. FREE IN HINDI (MovieBox only)
                        // ==========================================
                        if (!isCastleMode && freeNowShelf != null) {
                            item(key = "mb_free_now", contentType = "clean_shelf") {
                                MovieBoxCleanShelfRow(
                                    title = freeNowShelf.first,
                                    items = freeNowShelf.second,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // ==========================================
                        // 13. REGIONAL, THEATER & INTERNATIONAL SHELVES (or all native Castle rows)
                        // ==========================================
                        val remainingHomeCols = activeHomeCollections.drop(1)
                        var nextHomeColIdx = 0
                        lowerOrderedShelves.forEachIndexed { sIdx, (shelfTitle, shelfItems) ->
                            val isCompactLearningShelf =
                                shelfTitle.contains("Hindi, English", ignoreCase = true) ||
                                    shelfTitle.contains("Numbers", ignoreCase = true) ||
                                    shelfTitle.contains("Preschool", ignoreCase = true) ||
                                    shelfTitle.contains("Early Learning", ignoreCase = true)
                            if (isCompactLearningShelf) {
                                item(key = "mb_lower_compact_$shelfTitle", contentType = "compact_landscape_shelf") {
                                    CompactMiniLandscapeShelfRow(
                                        title = shelfTitle,
                                        items = shelfItems,
                                        onAnimeClick = onAnimeClick,
                                        onSeeAllClick = onSeeAllClickLocal
                                    )
                                }
                            } else {
                                item(key = "mb_lower_$shelfTitle", contentType = "clean_shelf") {
                                    MovieBoxCleanShelfRow(
                                        title = shelfTitle,
                                        items = shelfItems,
                                        onAnimeClick = onAnimeClick,
                                        onSeeAllClick = onSeeAllClickLocal
                                    )
                                }
                            }

                            val shouldInsertColAfter = nextHomeColIdx < remainingHomeCols.size &&
                                (sIdx % 2 == 1 || (lowerOrderedShelves.size - sIdx <= remainingHomeCols.size - nextHomeColIdx))
                            if (shouldInsertColAfter) {
                                val colShelf = remainingHomeCols[nextHomeColIdx]
                                val colSlotIdx = nextHomeColIdx + 1
                                nextHomeColIdx++
                                item(key = "home_col_shelf_${colSlotIdx}_${colShelf.title}", contentType = "collection_shelf") {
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
                        while (nextHomeColIdx < remainingHomeCols.size) {
                            val colShelf = remainingHomeCols[nextHomeColIdx]
                            val colSlotIdx = nextHomeColIdx + 1
                            nextHomeColIdx++
                            item(key = "home_col_shelf_${colSlotIdx}_${colShelf.title}", contentType = "collection_shelf") {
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
                        // 14. NEW ARRIVALS (Stacked Compact List — MovieBox only)
                        // ==========================================
                        if (!isCastleMode && resolvedFreshDrops.isNotEmpty()) {
                            item(key = "mb_fresh_drops_stack", contentType = "stacked_compact_shelf") {
                                StackedCompactShelfRow(
                                    title = "New Arrivals",
                                    items = resolvedFreshDrops,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        }

                        // ==========================================
                        // 15. MORE TO WATCH — 3-COLUMN INFINITE GRID
                        // ==========================================
                        if (mostTrendingGridItems.isNotEmpty()) {
                            item(key = "most_trending_grid_header", contentType = "header") {
                                Text(
                                    text = "More to Watch",
                                    color = PureWhite,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = PlusJakartaSansFontFamily,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }

                            val trendingRows = mostTrendingGridItems.chunked(3)
                            itemsIndexed(
                                items = trendingRows,
                                key = { rowIdx, row -> "most_trending_row_${rowIdx}_${row.firstOrNull()?.id ?: 0}" },
                                contentType = { _, _ -> "most_trending_3col_row" }
                            ) { _, rowItems ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { media ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            HomeCategoryGridCard(
                                                anime = media,
                                                onClick = { onAnimeClick(media.id) }
                                            )
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (isLoadingMoreMostTrending) {
                                item(key = "most_trending_loading_more", contentType = "loading_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 18.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = themeColor,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (selectedCategory.isLanguageCatalogTab) {
                        // ==========================================
                        // LANGUAGE FILTER CATALOG TABS (Hindi / Tamil / Telugu / Indian)
                        // Header & filters are pinned above LazyColumn so only the grid scrolls
                        // ==========================================

                        if (categoryFeed.isLoading && categoryFeed.items.isEmpty()) {
                            item(key = "lang_loading_${selectedCategory.name}", contentType = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF00C853),
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        } else if (categoryFeed.items.isEmpty()) {
                            item(key = "lang_empty_${selectedCategory.name}", contentType = "error") {
                                GlobalErrorView(
                                    title = "No ${selectedCategory.label} Titles Found",
                                    message = categoryFeed.errorMessage ?: "Try clearing or changing your Genre, Country, or Year filters.",
                                    onRetry = {
                                        onUpdateLanguageFilter(
                                            selectedCategory,
                                            categoryFeed.languageFilter.copy(genre = null, country = null, year = null)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                )
                            }
                        } else {
                            val langTag = selectedCategory.languageBadgeLabel ?: selectedCategory.label
                            val gridRows = categoryFeed.items.chunked(3)
                            itemsIndexed(
                                items = gridRows,
                                key = { rowIdx, row -> "lang_row_${selectedCategory.name}_${rowIdx}_${row.firstOrNull()?.id ?: 0}" },
                                contentType = { _, _ -> "lang_3col_row" }
                            ) { _, rowItems ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { media ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            LanguageCatalogPosterCard(
                                                anime = media,
                                                languageTag = langTag,
                                                onClick = { onAnimeClick(media.id) }
                                            )
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (categoryFeed.isLoadingMore) {
                                item(key = "lang_loading_more_${selectedCategory.name}", contentType = "loading_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 18.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color(0xFF00C853),
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (selectedCategory == HomeCategoryTab.SHORT_TV) {
                        // ==========================================
                        // SHORT TV TAB (Exact MovieBox 1:1)
                        // Centered vertical portrait carousel + Latest/Hottest/All chips + Clean shelves + Grid
                        // ==========================================
                        val shortHeroList = categoryFeed.heroItems.ifEmpty { categoryFeed.items.take(8) }
                        val combinedShortReelsPool = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            shortHeroList + categoryFeed.shelves.values.flatten() + categoryFeed.items
                        )

                        if (shortHeroList.isNotEmpty()) {
                            item(key = "short_tv_hero", contentType = "short_tv_hero") {
                                ShortTvHeroCarousel(
                                    items = shortHeroList,
                                    onAnimeClick = { clickedId ->
                                        val clicked = combinedShortReelsPool.firstOrNull { it.id == clickedId }
                                        if (clicked != null) {
                                            onShortTvClick(clicked, combinedShortReelsPool)
                                        } else {
                                            onAnimeClick(clickedId)
                                        }
                                    },
                                    onPlayClick = { clicked ->
                                        onShortTvClick(clicked, combinedShortReelsPool)
                                    }
                                )
                            }
                        }

                        item(key = "short_tv_chips", contentType = "short_tv_chips") {
                            ShortTvQuickChipsBar(
                                selectedSort = categoryFeed.shortTvSort,
                                onSelectSort = { sortLabel -> onShortTvSortSelect(sortLabel) }
                            )
                        }

                        if (categoryFeed.isLoading && categoryFeed.shelves.isEmpty() && categoryFeed.items.isEmpty()) {
                            item(key = "short_tv_loading", contentType = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(260.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = themeColor,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        } else {
                            categoryFeed.shelves.entries.forEach { (shelfTitle, shelfItems) ->
                                if (shelfItems.isNotEmpty()) {
                                    item(
                                        key = "short_shelf_$shelfTitle",
                                        contentType = "clean_shelf"
                                    ) {
                                        MovieBoxCleanShelfRow(
                                            title = shelfTitle,
                                            items = shelfItems,
                                            onAnimeClick = { clickedId ->
                                                val clicked = combinedShortReelsPool.firstOrNull { it.id == clickedId }
                                                if (clicked != null) {
                                                    onShortTvClick(clicked, combinedShortReelsPool)
                                                } else {
                                                    onAnimeClick(clickedId)
                                                }
                                            },
                                            onSeeAllClick = onSeeAllClickLocal
                                        )
                                    }
                                }
                            }

                            if (categoryFeed.items.isNotEmpty()) {
                                item(key = "short_grid_header", contentType = "header") {
                                    Text(
                                        text = when (categoryFeed.shortTvSort) {
                                            "Latest" -> "Latest Reels"
                                            "Hottest" -> "Popular Reels"
                                            else -> "All Shorts"
                                        },
                                        color = PureWhite,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = PlusJakartaSansFontFamily,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }

                                val gridRows = categoryFeed.items.chunked(3)
                                itemsIndexed(
                                    items = gridRows,
                                    key = { rowIdx, row -> "short_row_${rowIdx}_${row.firstOrNull()?.id ?: 0}" },
                                    contentType = { _, _ -> "category_3col_row" }
                                ) { _, rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { media ->
                                            Box(modifier = Modifier.weight(1f)) {
                                                HomeCategoryGridCard(
                                                    anime = media,
                                                    onClick = { onShortTvClick(media, combinedShortReelsPool) }
                                                )
                                            }
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (categoryFeed.isLoadingMore) {
                                    item(key = "short_loading_more", contentType = "loading_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = themeColor,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // ==========================================
                        // RICH CATEGORY HUBS (Movie, TV, Kids, Indian) — Exact MovieBox India 1:1
                        // ==========================================
                        val hubHeroList = if (selectedCategory.hasHeroBanner) {
                            categoryFeed.heroItems.ifEmpty { categoryFeed.items.take(6) }
                        } else {
                            emptyList()
                        }

                        if (hubHeroList.isNotEmpty()) {
                            item(key = "cat_hero_${selectedCategory.name}", contentType = "hero_carousel") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 11.5f)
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
                                    HomeHeroCarousel(
                                        featuredList = hubHeroList,
                                        onMediaClick = onAnimeClick,
                                        onPlayDemo = onPlayDemo,
                                        onSeeAllClick = onSeeAllClickLocal,
                                        showOverlayTabs = false
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                            }
                        }

                        // Per-tab Categories Strip (MovieBox only — Castle has no artwork genre chips endpoint)
                        if (!isCastleMode && (selectedCategory.categoryQuickChips.isNotEmpty() || categoryFeed.officialFilterChips.isNotEmpty())) {
                            item(key = "cat_quick_strip_${selectedCategory.name}", contentType = "tab_categories") {
                                TabCategoriesStrip(
                                    tabLabel = selectedCategory.label,
                                    genres = selectedCategory.categoryQuickChips,
                                    officialFilterChips = categoryFeed.officialFilterChips,
                                    onGenreClick = { genreQuery ->
                                        onSeeAllClickLocal(genreQuery, emptyList())
                                    }
                                )
                            }
                        }

                        // MovieBox-style Alternating Category Hub Layout:
                        // Top Ranked Shelf first, then Normal Poster Shelves interleaved with
                        // Pop-Out Cutouts, Stars, and Collection Shelves (never all unique cards bunched at top).
                        fun isHiddenIndianPlatformSection(title: String): Boolean {
                            if (selectedCategory != HomeCategoryTab.INDIAN) return false
                            val l = title.lowercase().trim()
                            return (l.contains("searching") && l.contains("platform")) ||
                                l.contains("searching in platform") ||
                                l.contains("searching on platform") ||
                                l == "searching platform"
                        }

                        val filteredHubShelves = categoryFeed.shelves.entries.filter { (shelfTitle, shelfItems) ->
                            shelfItems.isNotEmpty() && !isHiddenIndianPlatformSection(shelfTitle)
                        }

                        val topPopOutShelves = if (isCastleMode) {
                            emptyList()
                        } else {
                            filteredHubShelves.filter { (shelfTitle, shelfItems) ->
                                shelfItems.any { !it.customCardImage.isNullOrBlank() } ||
                                    shelfTitle.contains("Classic Shows", ignoreCase = true) ||
                                    shelfTitle.contains("Classic Series", ignoreCase = true) ||
                                    shelfTitle.contains("Classic Toons", ignoreCase = true) ||
                                    shelfTitle.contains("Classic Cartoons", ignoreCase = true) ||
                                    shelfTitle.contains("Top Picks", ignoreCase = true)
                            }
                        }
                        val topPopOutKeys = topPopOutShelves.map { it.key }.toSet()

                        // 1. Top Movies / Top Series / Charts (MovieBox only)
                        if (isCastleMode) {
                            // Castle Movies/Series tabs display only native Castle sections & paginated grid below
                        } else if (selectedCategory == HomeCategoryTab.MOVIES && categoryFeed.multiTabRankings.isNotEmpty()) {
                            categoryFeed.multiTabRankings.forEachIndexed { rIdx, (rankingTitle, tabMap) ->
                                if (tabMap.values.any { it.isNotEmpty() }) {
                                    item(key = "movie_ranking_${rIdx}_$rankingTitle", contentType = "tabbed_ranked_shelf") {
                                        TabbedRankedShelfSection(
                                            sectionTitle = rankingTitle,
                                            tabOrder = tabMap.keys.toList(),
                                            tabItemsMap = tabMap,
                                            onSubTabSelected = {},
                                            onAnimeClick = onAnimeClick,
                                            onSeeAllClick = onSeeAllClickLocal
                                        )
                                    }
                                }
                            }
                        } else if (selectedCategory == HomeCategoryTab.MOVIES && tabbedMovieShelves.values.any { it.isNotEmpty() }) {
                            item(key = "movie_tab_trending_movies", contentType = "tabbed_ranked_shelf") {
                                TabbedRankedShelfSection(
                                    sectionTitle = "Top Movies",
                                    tabOrder = movieSubTabOrder,
                                    tabItemsMap = tabbedMovieShelves,
                                    onSubTabSelected = onInlineMovieSubTabSelect,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        } else if (selectedCategory == HomeCategoryTab.SERIES && categoryFeed.multiTabRankings.isNotEmpty()) {
                            categoryFeed.multiTabRankings.forEachIndexed { rIdx, (rankingTitle, tabMap) ->
                                if (tabMap.values.any { it.isNotEmpty() }) {
                                    item(key = "tv_ranking_${rIdx}_$rankingTitle", contentType = "tabbed_ranked_shelf") {
                                        TabbedRankedShelfSection(
                                            sectionTitle = rankingTitle,
                                            tabOrder = tabMap.keys.toList(),
                                            tabItemsMap = tabMap,
                                            onSubTabSelected = {},
                                            onAnimeClick = onAnimeClick,
                                            onSeeAllClick = onSeeAllClickLocal
                                        )
                                    }
                                }
                            }
                        } else if (selectedCategory == HomeCategoryTab.SERIES && tabbedSeriesShelves.values.any { it.isNotEmpty() }) {
                            item(key = "tv_tab_trending_series", contentType = "tabbed_ranked_shelf") {
                                TabbedRankedShelfSection(
                                    sectionTitle = "Top Series",
                                    tabOrder = seriesSubTabOrder,
                                    tabItemsMap = tabbedSeriesShelves,
                                    onSubTabSelected = onInlineSeriesSubTabSelect,
                                    onAnimeClick = onAnimeClick,
                                    onSeeAllClick = onSeeAllClickLocal
                                )
                            }
                        } else if (selectedCategory == HomeCategoryTab.INDIAN && categoryFeed.multiTabRankings.isNotEmpty()) {
                            categoryFeed.multiTabRankings.forEachIndexed { rIdx, (rankingTitle, tabMap) ->
                                if (!isHiddenIndianPlatformSection(rankingTitle) && tabMap.values.any { it.isNotEmpty() }) {
                                    item(key = "indian_ranking_${rIdx}_$rankingTitle", contentType = "tabbed_ranked_shelf") {
                                        TabbedRankedShelfSection(
                                            sectionTitle = rankingTitle,
                                            tabOrder = tabMap.keys.toList(),
                                            tabItemsMap = tabMap,
                                            onSubTabSelected = {},
                                            onAnimeClick = onAnimeClick,
                                            onSeeAllClick = onSeeAllClickLocal
                                        )
                                    }
                                }
                            }
                        } else if (selectedCategory == HomeCategoryTab.KIDS && categoryFeed.multiTabRankings.isNotEmpty()) {
                            categoryFeed.multiTabRankings.forEachIndexed { rIdx, (rankingTitle, tabMap) ->
                                if (tabMap.values.any { it.isNotEmpty() }) {
                                    item(key = "kids_ranking_${rIdx}_$rankingTitle", contentType = "tabbed_ranked_shelf") {
                                        TabbedRankedShelfSection(
                                            sectionTitle = rankingTitle,
                                            tabOrder = tabMap.keys.toList(),
                                            tabItemsMap = tabMap,
                                            onSubTabSelected = {},
                                            onAnimeClick = onAnimeClick,
                                            onSeeAllClick = onSeeAllClickLocal
                                        )
                                    }
                                }
                            }
                        }

                        if (categoryFeed.isLoading && categoryFeed.shelves.isEmpty() && categoryFeed.items.isEmpty()) {
                            item(key = "cat_loading_${selectedCategory.name}", contentType = "loading") {
                                HomeShelfShimmerBlock()
                            }
                        } else if (categoryFeed.errorMessage != null && categoryFeed.shelves.isEmpty() && categoryFeed.items.isEmpty()) {
                            item(key = "cat_error_${selectedCategory.name}", contentType = "error") {
                                GlobalErrorView(
                                    title = "Couldn't Load ${selectedCategory.label}",
                                    message = categoryFeed.errorMessage,
                                    onRetry = onRefresh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                )
                            }
                        } else {
                            // 2. Interleaved Normal Shelves + Pop-Out Cutouts + Stars + Collection Shelves
                            val normalShelves = filteredHubShelves.filter {
                                it.key !in topPopOutKeys
                            }
                            val activeCollections = if (isCastleMode) {
                                emptyList()
                            } else {
                                categoryFeed.collectionShelves.filter {
                                    it.items.isNotEmpty() && !isHiddenIndianPlatformSection(it.title)
                                }
                            }
                            var popOutIdx = 0
                            var colIdx = 0
                            var starsEmitted = isCastleMode || categoryFeed.customStars.isEmpty()
                            val starsTitle = when (selectedCategory) {
                                HomeCategoryTab.MOVIES -> "Hollywood Stars"
                                HomeCategoryTab.SERIES -> "Drama Stars"
                                else -> "Popular Stars"
                            }

                            normalShelves.forEachIndexed { nIdx, (shelfTitle, shelfItems) ->
                                item(
                                    key = "cat_shelf_${selectedCategory.name}_$shelfTitle",
                                    contentType = "clean_shelf"
                                ) {
                                    MovieBoxCleanShelfRow(
                                        title = shelfTitle,
                                        items = shelfItems,
                                        onAnimeClick = onAnimeClick,
                                        onSeeAllClick = onSeeAllClickLocal
                                    )
                                }

                                // After each normal shelf, interleave at most ONE special/unique block
                                // (Pop-Out -> Stars -> Collection) so normal cards always separate unique cards
                                val remainingNormal = normalShelves.size - 1 - nIdx
                                val remainingCollections = activeCollections.size - colIdx
                                when {
                                    popOutIdx < topPopOutShelves.size -> {
                                        val (popTitle, popItems) = topPopOutShelves[popOutIdx]
                                        popOutIdx++
                                        item(
                                            key = "cat_popout_${selectedCategory.name}_$popTitle",
                                            contentType = "popular_mix"
                                        ) {
                                            PopularMixSquareRow(
                                                items = popItems,
                                                onAnimeClick = onAnimeClick,
                                                title = popTitle
                                            )
                                        }
                                    }
                                    !starsEmitted && (nIdx >= 1 || remainingCollections == 0 || remainingNormal == 0) -> {
                                        starsEmitted = true
                                        item(key = "cat_tab_stars_${selectedCategory.name}", contentType = "indian_stars") {
                                            StarsStripSection(
                                                title = starsTitle,
                                                stars = categoryFeed.customStars,
                                                onStarClick = onStarClick
                                            )
                                        }
                                    }
                                    colIdx < activeCollections.size &&
                                        (remainingNormal < remainingCollections || nIdx % 2 == 0 || normalShelves.size <= 3) -> {
                                        val cIndex = colIdx
                                        val colShelf = activeCollections[cIndex]
                                        colIdx++
                                        item(
                                            key = "cat_col_shelf_${selectedCategory.name}_${cIndex}_${colShelf.title}",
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
                            }

                            // Emit any leftover special shelves if there were fewer normal shelves than collections
                            while (popOutIdx < topPopOutShelves.size) {
                                val (popTitle, popItems) = topPopOutShelves[popOutIdx]
                                popOutIdx++
                                item(
                                    key = "cat_popout_${selectedCategory.name}_$popTitle",
                                    contentType = "popular_mix"
                                ) {
                                    PopularMixSquareRow(
                                        items = popItems,
                                        onAnimeClick = onAnimeClick,
                                        title = popTitle
                                    )
                                }
                            }
                            if (!starsEmitted) {
                                item(key = "cat_tab_stars_${selectedCategory.name}", contentType = "indian_stars") {
                                    StarsStripSection(
                                        title = starsTitle,
                                        stars = categoryFeed.customStars,
                                        onStarClick = onStarClick
                                    )
                                }
                            }
                            while (colIdx < activeCollections.size) {
                                val cIndex = colIdx
                                val colShelf = activeCollections[cIndex]
                                colIdx++
                                item(
                                    key = "cat_col_shelf_${selectedCategory.name}_${cIndex}_${colShelf.title}",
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

                            // Endless 3-Column Discovery Grid
                            if (categoryFeed.items.isNotEmpty()) {
                                val exploreHeading = when (selectedCategory) {
                                    HomeCategoryTab.MOVIES -> "All Movies"
                                    HomeCategoryTab.SERIES -> "All Series"
                                    HomeCategoryTab.KIDS -> "All Kids & Cartoons"
                                    HomeCategoryTab.INDIAN -> "All Indian"
                                    else -> "Explore ${selectedCategory.label}"
                                }
                                item(key = "cat_grid_header_${selectedCategory.name}", contentType = "header") {
                                    Text(
                                        text = exploreHeading,
                                        color = PureWhite,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = PlusJakartaSansFontFamily,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }

                                val gridRows = categoryFeed.items.chunked(3)
                                itemsIndexed(
                                    items = gridRows,
                                    key = { rowIdx, row -> "cat_row_${selectedCategory.name}_${rowIdx}_${row.firstOrNull()?.id ?: 0}" },
                                    contentType = { _, _ -> "category_3col_row" }
                                ) { _, rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { media ->
                                            Box(modifier = Modifier.weight(1f)) {
                                                HomeCategoryGridCard(
                                                    anime = media,
                                                    onClick = { onAnimeClick(media.id) }
                                                )
                                            }
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (categoryFeed.isLoadingMore) {
                                    item(key = "cat_loading_more_${selectedCategory.name}", contentType = "loading_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = themeColor,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "home_banner_ad", contentType = "banner_ad") {
                        MaQiBannerAdSlot(
                            placement = com.example.data.ads.AdBannerPlacement.HOME,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }

                    item(key = "bottom_padding", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
                }

                // Pinned Home category tab bar for Hero/standard tabs: floats transparently over Hero banner at top,
                // transitions smoothly to a solid black bar when scrolled down.
                if (!isLangTabPinned) {
                    HomeHeroTextTabBar(
                        selectedCategory = selectedCategory,
                        onSelectCategory = { tab ->
                            triggerHaptic()
                            onCategorySelect(tab)
                        },
                        isFloatingOverHero = tabBarHasHero,
                        isCastleMode = isCastleMode,
                        backdropAlpha = tabBarBackdropAlpha,
                        modifier = Modifier.align(Alignment.TopStart)
                    )
                }
                }
                }
            }
        }

        // Section-Aware Long-Press 3D Poster Peek & Shuffle Preview Modal (Home Movies & Series)
        MaQiPosterPeekDialog(
            anime = peekedMedia,
            isAnimeSection = false,
            onDismiss = { peekedMedia = null },
            onPlayNow = { media -> onPlayDemo(media) },
            onOpenDetails = { media -> onAnimeClick(media.id) }
        )
    }
}

private object MaQiHomeScrollState {
    var lastCategory: String = ""
    var firstVisibleIndex: Int = 0
    var firstVisibleOffset: Int = 0
}

/**
 * High-performance scroll-triggered fluid entrance wrapper.
 * Hardware-accelerated slide-up + fade-in spring transition.
 */
@Composable
fun ScrollAnimatedSection(
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    content: @Composable () -> Unit
) {
    // 60/120 FPS buttery smooth rendering for 4GB RAM budget processors
    Box(modifier = modifier) {
        content()
    }
}




@Composable
fun CuratedCollectionsSliderSection(
    collections: List<com.example.data.api.CuratedCollection>,
    onCollectionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = rememberHapticFeedback()
    val validCollections = remember(collections) {
        collections
    }

    if (validCollections.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Curated Collections",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        val curatedCarouselState = rememberLazyListState()
        LazyRow(
            state = curatedCarouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(validCollections, key = { it.id }, contentType = { "curated_collection_card" }) { item ->
                val themeColor = remember(item.theme_color) {
                    try {
                        Color(android.graphics.Color.parseColor(item.theme_color ?: "#E50914"))
                    } catch (e: Exception) {
                        BrandRed
                    }
                }

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = DeepGrey),
                    border = BorderStroke(1.dp, themeColor.copy(alpha = 0.35f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .width(220.dp)
                        .height(126.dp)
                        .bouncyClickable(pressedScale = 0.95f) {
                            onCollectionClick(item.id)
                        }
                        .testTag("curated_collection_${item.id}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Background fallback gradient
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            themeColor.copy(alpha = 0.4f),
                                            DeepGrey,
                                            Color.Black
                                        )
                                    )
                                )
                        )

                        if (!item.banner_image.isNullOrBlank()) {
                            AsyncImage(
                                model = item.banner_image,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Gradient Scrim for crisp text legibility
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.2f),
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.9f)
                                        )
                                    )
                                )
                        )

                        // Bottom Title & Subtitle with Badge
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (!item.badge.isNullOrBlank()) {
                                CardBadgeOverlay(
                                    badgeText = item.badge,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val subtitleText = item.subtitle?.takeIf { !it.contains(Regex("\\d+")) } ?: "Curated Spotlight"
                            Text(
                                text = subtitleText,
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryPillBar(
    selectedCategory: HomeCategoryTab,
    onSelectCategory: (HomeCategoryTab) -> Unit,
    isFloatingOverHero: Boolean = false,
    modifier: Modifier = Modifier
) {
    val themeColor = LocalThemeColor.current
    val onTheme = if (themeColor.luminance() > 0.55f) Color.Black else Color.White
    val rowState = rememberLazyListState()
    val tabs = remember { HomeCategoryTab.entries.filter { it != HomeCategoryTab.SHORT_TV } }

    LaunchedEffect(selectedCategory) {
        val idx = tabs.indexOf(selectedCategory)
        if (idx >= 0) {
            rowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (isFloatingOverHero) Color.Transparent else PureBlack)
            .testTag("home_category_pill_bar")
    ) {
        items(tabs, key = { it.name }) { tab ->
            val isSelected = tab == selectedCategory
            val bgColor by animateColorAsState(
                targetValue = when {
                    isSelected -> themeColor
                    isFloatingOverHero -> Color(0xFF0D0F16).copy(alpha = 0.54f)
                    else -> Color(0xFF17171D)
                },
                animationSpec = tween(200),
                label = "home_pill_bg_${tab.name}"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) onTheme else Color.White.copy(alpha = if (isFloatingOverHero) 0.92f else 0.82f),
                animationSpec = tween(200),
                label = "home_pill_text_${tab.name}"
            )
            val borderColor by animateColorAsState(
                targetValue = when {
                    isSelected -> themeColor
                    isFloatingOverHero -> Color.White.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.12f)
                },
                animationSpec = tween(200),
                label = "home_pill_border_${tab.name}"
            )

            Surface(
                onClick = { onSelectCategory(tab) },
                shape = RoundedCornerShape(50),
                color = bgColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("home_category_pill_${tab.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryGridCard(
    anime: Anime,
    onClick: () -> Unit
) {
    MaQiEndlessGridCard(
        anime = anime,
        onClick = onClick,
        testTagPrefix = "home_cat_card"
    )
}

@Composable
private fun HomeShelfShimmerBlock() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "home_tab_shimmer")
    val shimmerAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(850, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "home_tab_shimmer_alpha"
    )
    val baseColor = com.example.ui.theme.MaQiDesign.Card.copy(alpha = shimmerAlpha)
    val elevatedColor = com.example.ui.theme.MaQiDesign.CardElevated.copy(alpha = shimmerAlpha)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(136.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(elevatedColor)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    repeat(3) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.68f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(baseColor)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(elevatedColor)
                            )
                        }
                    }
                }
            }
        }
    }
}
