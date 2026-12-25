package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Anime
import com.example.ui.theme.*
import com.example.ui.components.LottieEmptyState
import com.example.ui.components.PersistentSearchBar
import com.example.ui.components.SearchSuggestionEngine
import com.example.ui.components.DidYouMeanBanner
import com.example.ui.components.SearchZeroResultsView
import com.example.ui.components.captureContainerOrigin
import com.example.ui.theme.PureBlack
import com.example.ui.theme.PureWhite
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.DeepGrey
import com.example.ui.theme.BorderGrey
import com.example.ui.theme.StarHighlight
import com.example.ui.theme.hapticClickable
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    searchQuery: String,
    selectedGenre: String?,
    searchResults: List<Anime>,
    isLoading: Boolean,
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    trendingAnimeList: List<Anime> = emptyList(),
    popularAnimeList: List<Anime> = emptyList(),
    popularMoviesList: List<Anime> = emptyList(),
    popularTvShowsList: List<Anime> = emptyList(),
    everyoneSearchTerms: List<String> = emptyList(),
    searchSuggestions: List<String> = emptyList(),
    isSearchSubmitted: Boolean,
    searchHistory: List<String> = emptyList(),
    onRemoveSearchHistoryItem: (String) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    onSaveSearchQuery: (String) -> Unit = {},
    onQueryChange: (String) -> Unit,
    onGenreSelect: (String?) -> Unit,
    onSearchSubmittedChange: (Boolean) -> Unit,
    onAnimeClick: (Int) -> Unit,
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val triggerHaptic = rememberHapticFeedback()
    val BrandRed = MaterialTheme.colorScheme.primary
    val coroutineScope = rememberCoroutineScope()
    val genreLazyListState = rememberLazyListState()
    val shimmerBrush = rememberShimmerBrush()

    // Standard high-contrast genres matching the TMDB repository discovery mappings
    val genresList = remember {
        listOf("Action", "Animation", "Drama", "Fantasy", "Romance", "Sci-Fi", "Supernatural", "Thriller", "Sports")
    }

    // Live MovieBox "Everyone is Searching" pills with clean India fallback
    val trendingSearches = remember(everyoneSearchTerms) {
        if (everyoneSearchTerms.isNotEmpty()) {
            everyoneSearchTerms.take(16)
        } else {
            listOf(
                "Pushpa 2",
                "Stree 2",
                "Mirzapur",
                "Panchayat",
                "The Boys",
                "Squid Game",
                "Stranger Things",
                "Spider-Man",
                "Deadpool & Wolverine",
                "Solo Leveling",
                "Avengers",
                "Kalki 2898 AD"
            )
        }
    }

    // Confirmation dialog state for clearing entire search history
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = MaQiDesign.Surface,
            titleContentColor = PureWhite,
            textContentColor = LightGreyText,
            shape = MaQiDesign.DialogShape,
            title = {
                Text(
                    text = "Clear search history?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to delete your entire search history?",
                    fontSize = 13.sp,
                    color = LightGreyText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        triggerHaptic()
                        showClearConfirmDialog = false
                        onClearSearchHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_search_history_btn")
                ) {
                    Text(
                        text = "Clear",
                        color = BrandRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_clear_search_history_btn")
                ) {
                    Text(
                        text = "Cancel",
                        color = LightGreyText
                    )
                }
            }
        )
    }

    // Capture submitted search queries and add to local persistent search history + Edge Telemetry
    LaunchedEffect(searchQuery, isSearchSubmitted) {
        val trimmed = searchQuery.trim()
        if (isSearchSubmitted && trimmed.isNotEmpty()) {
            onSaveSearchQuery(trimmed)
            com.example.data.analytics.DeviceTelemetryManager.trackSearch(context, trimmed, "Home")
        } else if (trimmed.length >= 3) {
            kotlinx.coroutines.delay(1500L)
            com.example.data.analytics.DeviceTelemetryManager.trackSearch(context, trimmed, "Home")
        }
    }

    val isDefaultState = searchQuery.isBlank()
    val isTypingSuggestionsState = searchQuery.isNotBlank() && !isSearchSubmitted

    val dynamicTitles = remember(popularMoviesList, popularTvShowsList) {
        (popularMoviesList.map { it.displayTitle } +
         popularTvShowsList.map { it.displayTitle }).distinct()
    }
    val spellSuggestion = remember(searchQuery, dynamicTitles) {
        SearchSuggestionEngine.findBestSuggestion(searchQuery, dynamicTitles)
    }
    val alternativeSuggestions = remember(searchQuery, dynamicTitles) {
        SearchSuggestionEngine.getAlternativeSuggestions(searchQuery, dynamicTitles)
    }

    var peekedSearchItem by remember { mutableStateOf<Anime?>(null) }

    com.example.ui.components.MaQiPosterPeekDialog(
        anime = peekedSearchItem,
        isAnimeSection = peekedSearchItem?.let {
            !com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) && it.id < 10_000_000
        } == true,
        onDismiss = { peekedSearchItem = null },
        onPlayNow = { item ->
            peekedSearchItem = null
            onAnimeClick(item.id)
        },
        onOpenDetails = { item ->
            peekedSearchItem = null
            onAnimeClick(item.id)
        }
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaQiDesign.Background)
    ) {
        PersistentSearchBar(
            query = searchQuery,
            onQueryChange = onQueryChange,
            isLoading = isLoading && isSearchSubmitted,
            onClearQuery = { onQueryChange("") },
            showLogo = false,
            currentRoute = "search",
            onSearch = {
                keyboardController?.hide()
                onSearchSubmittedChange(true)
                if (searchQuery.isNotBlank()) {
                    onSaveSearchQuery(searchQuery)
                }
            },
            onBackClick = onBackClick
        )

        if (isDefaultState) {
            // =======================================================
            // STATE 1: Default Empty State (Browse Genres & Trending)
            // =======================================================
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 68.dp)
            ) {
                // 1. Recent Searches (If Any Exist)
                if (searchHistory.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = LightGreyText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.recent_searches),
                                    color = PureWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                            Text(
                                text = stringResource(R.string.clear_all),
                                color = BrandRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        triggerHaptic()
                                        showClearConfirmDialog = true
                                    }
                                    .padding(4.dp)
                                    .testTag("clear_recent_searches_btn")
                            )
                        }
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 10.dp)
                        ) {
                            items(
                                items = searchHistory,
                                key = { it },
                                contentType = { "search_history_chip" }
                            ) { query ->
                                Box(
                                    modifier = Modifier
                                        .background(SurfaceContainer, RoundedCornerShape(12.dp))
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            onQueryChange(query)
                                            onSearchSubmittedChange(true)
                                            onSaveSearchQuery(query)
                                        }
                                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                        .testTag("recent_search_chip_$query")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = query,
                                            color = PureWhite,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    onRemoveSearchHistoryItem(query)
                                                }
                                                .testTag("delete_recent_search_$query"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove $query",
                                                tint = LightGreyText,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Trending Searches Header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.TrendingUp,
                            contentDescription = null,
                            tint = BrandRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.trending_searches),
                            color = PureWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // 3. Flow of Trending Search pill tags (compact mobile size)
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                    ) {
                        trendingSearches.forEach { term ->
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF1E1E1E), RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderGrey.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                                    .clickable {
                                        onQueryChange(term)
                                        onSearchSubmittedChange(true)
                                        onSaveSearchQuery(term)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                Text(
                                    text = term,
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // 4. Browse by Genre Header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Category,
                            contentDescription = null,
                            tint = LightGreyText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.browse_by_genre),
                            color = PureWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // 5. Horizontally scrollable row of genre chips (sized to show 4 tabs neatly per screen width)
                item {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        val screenWidth = maxWidth
                        // 16.dp horizontal padding on left & right = 32.dp total + 3 gaps of 6.dp = 18.dp -> total 50.dp spacing
                        val chipWidth = (screenWidth - 50.dp) / 4

                        LazyRow(
                            state = genreLazyListState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(
                                items = genresList,
                                key = { _, genre -> genre },
                                contentType = { _, _ -> "genre_filter_chip" }
                            ) { index, genre ->
                                val isSelected = (selectedGenre == null && index == 0) || selectedGenre.equals(genre, ignoreCase = true)
                                val animatedChipBg by animateColorAsState(
                                    targetValue = if (isSelected) PureWhite else Color(0xFF161616),
                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                    label = "chip_bg"
                                )
                                val animatedTextColor by animateColorAsState(
                                    targetValue = if (isSelected) Color(0xFF050505) else PureWhite,
                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                    label = "chip_text"
                                )
                                Box(
                                    modifier = Modifier
                                        .width(chipWidth)
                                        .pressScaleEffect(0.95f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(animatedChipBg)
                                        .border(
                                            width = if (isSelected) 0.dp else 1.dp,
                                            color = if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.08f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            onQueryChange("")
                                            onGenreSelect(genre)
                                            coroutineScope.launch {
                                                genreLazyListState.animateScrollToItem(index)
                                            }
                                        }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = genre,
                                        color = animatedTextColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Selected Genre Results Header
                val activeGenre = selectedGenre ?: "Action"
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = null,
                            tint = BrandRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$activeGenre Web Series",
                            color = PureWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // 7. Direct Clean Grid for Genre Results (Fast, responsive, zero swipe overhead)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        if (isLoading) {
                                SearchGridSkeleton(shimmerBrush = shimmerBrush)
                            } else if (errorMessage != null && searchResults.isEmpty()) {
                                com.example.ui.components.GlobalErrorView(
                                    title = "Search Request Failed",
                                    message = errorMessage,
                                    onRetry = onRetry,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(340.dp)
                                )
                            } else if (searchResults.isEmpty()) {
                                LottieEmptyState(
                                    assetName = "empty_search.json",
                                    title = "No Matches Found in $activeGenre",
                                    message = "We couldn't find any web series under $activeGenre matching your criteria. Try selecting another category or clear filters!",
                                    actionLabel = if (activeGenre.equals("Action", ignoreCase = true)) "Retry" else "Clear Filter",
                                    onActionClick = {
                                        onQueryChange("")
                                        if (activeGenre.equals("Action", ignoreCase = true)) {
                                            onRetry()
                                        } else {
                                            onGenreSelect("Action")
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                )
                            } else {
                                val chunked = searchResults.chunked(3)
                                chunked.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        rowItems.forEach { anime ->
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .captureContainerOrigin()
                                                    .bouncyCombinedClickable(
                                                        pressedScale = 0.95f,
                                                        onLongClick = { peekedSearchItem = anime },
                                                        onClick = { onAnimeClick(anime.id) }
                                                    )
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .aspectRatio(0.68f)
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(Color(0xFF1E1E1E))
                                                ) {
                                                    AsyncImage(
                                                        model = anime.coverImage.displayImage,
                                                        contentDescription = null,
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                }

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
                                                    Text(
                                                        text = String.format(java.util.Locale.US, "%.1f", (anime.averageScore ?: 84) / 10.0),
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

                                        val remain = 3 - rowItems.size
                                        if (remain > 0) {
                                            repeat(remain) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "search_browse_banner_ad", contentType = "banner_ad") {
                        com.example.ui.components.MaQiBannerAdSlot(
                            placement = com.example.data.ads.AdBannerPlacement.SEARCH,
                            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
                        )
                    }
                }
        } else if (isTypingSuggestionsState) {
            // =======================================================
            // STATE 2: Live Autocomplete Suggestions (MovieBox / YouTube Style)
            // =======================================================
            val displaySuggestions = remember(searchQuery, searchSuggestions) {
                val trimmed = searchQuery.trim()
                if (searchSuggestions.isNotEmpty()) {
                    searchSuggestions
                } else if (trimmed.isNotEmpty()) {
                    listOf(trimmed)
                } else {
                    emptyList()
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PureBlack)
                    .testTag("search_suggestions_list"),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)
            ) {
                itemsIndexed(
                    items = displaySuggestions,
                    key = { idx, item -> "suggest_${idx}_$item" },
                    contentType = { _, _ -> "search_suggestion_row" }
                ) { _, suggestion ->
                    SearchAutocompleteRow(
                        query = searchQuery.trim(),
                        suggestion = suggestion,
                        onSelectSuggestion = { chosen ->
                            triggerHaptic()
                            keyboardController?.hide()
                            onQueryChange(chosen)
                            onSearchSubmittedChange(true)
                            onSaveSearchQuery(chosen)
                        },
                        onFillQuery = { chosen ->
                            triggerHaptic()
                            onQueryChange(chosen)
                        }
                    )
                }
            }
        } else {
            // =======================================================
            // STATE 3: Active Search Results View with Fade-In & Scale Transition
            // =======================================================
            Column(modifier = Modifier.fillMaxSize()) {
                // Header displaying query details
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Search Results for \"$searchQuery\"",
                        color = PureWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Did You Mean Banner for active results if typo/alias detected
                if (!isLoading && searchResults.isNotEmpty() && spellSuggestion != null && spellSuggestion.isDifferent) {
                    DidYouMeanBanner(
                        originalQuery = searchQuery,
                        suggestedTitle = spellSuggestion.suggestedTitle,
                        onApplySuggestion = { suggested ->
                            onQueryChange(suggested)
                            onSearchSubmittedChange(true)
                        }
                    )
                }

                // Vertical list of results matching the custom search query
                if (isLoading) {
                    SearchListSkeleton(shimmerBrush = shimmerBrush)
                } else if (errorMessage != null && searchResults.isEmpty()) {
                    com.example.ui.components.GlobalErrorView(
                        title = "Search Request Failed",
                        message = errorMessage,
                        onRetry = onRetry,
                        secondaryActionLabel = "Clear & Explore",
                        onSecondaryAction = {
                            onQueryChange("")
                            onSearchSubmittedChange(false)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else if (searchResults.isEmpty()) {
                    var showRequestDialog by remember(searchQuery) { mutableStateOf(false) }
                    val reqContext = androidx.compose.ui.platform.LocalContext.current

                    SearchZeroResultsView(
                        searchQuery = searchQuery,
                        spellSuggestion = spellSuggestion,
                        alternativeSuggestions = alternativeSuggestions,
                        popularFallbackList = if (trendingAnimeList.isNotEmpty()) trendingAnimeList else popularAnimeList,
                        onApplySuggestion = { suggested ->
                            onQueryChange(suggested)
                            onSearchSubmittedChange(true)
                        },
                        onClearSearch = {
                            onQueryChange("")
                            onSearchSubmittedChange(false)
                        },
                        onAnimeClick = onAnimeClick,
                        onExploreGenres = {
                            onQueryChange("")
                            onSearchSubmittedChange(false)
                        },
                        onRequestTitle = { showRequestDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )

                    if (showRequestDialog) {
                        com.example.ui.components.ReportRequestDialog(
                            initialKind = "request",
                            initialTitle = searchQuery.trim(),
                            onDismiss = { showRequestDialog = false },
                            onSubmitted = { msg ->
                                android.widget.Toast.makeText(reqContext, msg, android.widget.Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 68.dp)
                    ) {
                        itemsIndexed(
                            items = searchResults,
                            key = { index, anime ->
                                com.example.ui.components.DuplicateSafeLazyKeys.safeKey("search_res", anime.id, index)
                            },
                            contentType = { _, _ -> "search_result_item" }
                        ) { index, anime ->
                            // Premium subtle fade-in and scale animation when search query executes
                            val itemAlpha = remember(searchQuery, searchResults) { Animatable(0f) }
                            val itemScale = remember(searchQuery, searchResults) { Animatable(0.95f) }

                            LaunchedEffect(searchQuery, searchResults) {
                                val delayMs = (index * 35).coerceAtMost(250)
                                itemAlpha.snapTo(0f)
                                itemScale.snapTo(0.95f)
                                delay(delayMs.toLong())
                                launch {
                                    itemAlpha.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                                    )
                                }
                                launch {
                                    itemScale.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = itemAlpha.value
                                        scaleX = itemScale.value
                                        scaleY = itemScale.value
                                    }
                                    .captureContainerOrigin()
                                    .bouncyCombinedClickable(
                                        pressedScale = 0.98f,
                                        onLongClick = { peekedSearchItem = anime },
                                        onClick = { onAnimeClick(anime.id) }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Poster image
                                Box(
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 100.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1E1E1E))
                                ) {
                                    AsyncImage(
                                        model = anime.coverImage.displayImage,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                // Content details Column
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = anime.displayTitle,
                                        color = PureWhite,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DateRange,
                                            contentDescription = null,
                                            tint = LightGreyText,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "${anime.seasonYear ?: 2025}",
                                            color = LightGreyText,
                                            fontSize = 11.sp
                                        )

                                        Text("|", color = LightGreyText.copy(alpha = 0.3f), fontSize = 11.sp)

                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = StarHighlight,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = String.format(java.util.Locale.US, "%.1f", (anime.averageScore ?: 84) / 10.0),
                                            color = LightGreyText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Text("|", color = LightGreyText.copy(alpha = 0.3f), fontSize = 11.sp)

                                        Text(
                                            text = anime.genres?.firstOrNull() ?: "Entertainment",
                                            color = LightGreyText,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Play icon badge
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(Color(0xFF222224), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Play",
                                        tint = PureWhite,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        item(key = "search_results_banner_ad", contentType = "banner_ad") {
                            com.example.ui.components.MaQiBannerAdSlot(
                                placement = com.example.data.ads.AdBannerPlacement.SEARCH,
                                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchAutocompleteRow(
    query: String,
    suggestion: String,
    onSelectSuggestion: (String) -> Unit,
    onFillQuery: (String) -> Unit
) {
    val highlightedText = remember(query, suggestion) {
        buildAnnotatedString {
            if (query.isBlank()) {
                withStyle(SpanStyle(color = Color(0xFF9A9AA2), fontWeight = FontWeight.Normal)) {
                    append(suggestion)
                }
            } else {
                val matchIndex = suggestion.indexOf(query, ignoreCase = true)
                if (matchIndex >= 0) {
                    val matchEnd = (matchIndex + query.length).coerceAtMost(suggestion.length)
                    if (matchIndex > 0) {
                        withStyle(SpanStyle(color = Color(0xFF9A9AA2), fontWeight = FontWeight.Normal)) {
                            append(suggestion.substring(0, matchIndex))
                        }
                    }
                    withStyle(SpanStyle(color = PureWhite, fontWeight = FontWeight.Bold)) {
                        append(suggestion.substring(matchIndex, matchEnd))
                    }
                    if (matchEnd < suggestion.length) {
                        withStyle(SpanStyle(color = Color(0xFF9A9AA2), fontWeight = FontWeight.Normal)) {
                            append(suggestion.substring(matchEnd))
                        }
                    }
                } else {
                    withStyle(SpanStyle(color = PureWhite, fontWeight = FontWeight.SemiBold)) {
                        append(suggestion)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectSuggestion(suggestion) }
            .testTag("search_suggestion_item_$suggestion")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = Color(0xFF8E8E93),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = highlightedText,
                fontSize = 15.5.sp,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onFillQuery(suggestion) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("search_suggestion_fill_$suggestion")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Insert $suggestion into search bar",
                    tint = Color(0xFF8E8E93),
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer { rotationZ = 45f }
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 56.dp, end = 16.dp),
            thickness = 0.5.dp,
            color = Color.White.copy(alpha = 0.06f)
        )
    }
}

@Composable
fun rememberShimmerBrush(): Brush {
    val shimmerColors = listOf(
        Color(0xFF181818),
        Color(0xFF2C2C2C),
        Color(0xFF181818)
    )
    val transition = rememberInfiniteTransition(label = "ShimmerTransition")
    val translateAnim = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ShimmerTranslate"
    )
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(translateAnim.value - 300f, translateAnim.value - 300f),
        end = Offset(translateAnim.value, translateAnim.value)
    )
}

@Composable
fun SearchGridSkeleton(shimmerBrush: Brush) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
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
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .height(12.dp)
                                .fillMaxWidth(0.85f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(shimmerBrush)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .height(10.dp)
                                .fillMaxWidth(0.5f)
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
fun SearchListSkeleton(shimmerBrush: Brush) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 72.dp, height = 100.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(shimmerBrush)
                )

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .height(14.dp)
                            .fillMaxWidth(0.75f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmerBrush)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .height(11.dp)
                            .fillMaxWidth(0.45f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmerBrush)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .height(11.dp)
                            .fillMaxWidth(0.6f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmerBrush)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(shimmerBrush)
                )
            }
        }
    }
}


