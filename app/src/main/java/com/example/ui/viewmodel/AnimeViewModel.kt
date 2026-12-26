package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import com.example.data.model.MovieGenreCard
import com.example.data.model.MovieGenreCardDefaults
import com.example.data.repository.AnimeCatalogRepository
import com.example.data.repository.AnimeRepository
import com.example.data.repository.SearchHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers

class AnimeViewModel(application: Application) : AndroidViewModel(application) {

    // 1. Home Screen Data Source: Movies, Series & TMDB Proxy
    private val homeRepository = com.example.data.repository.HomeRepository(application)
    private val repository get() = homeRepository

    // 2. Anime Screen Data Source: Dedicated GitHub / Cloudflare Anime Catalog
    private val animeCatalogRepository = AnimeCatalogRepository.getInstance(application)
    private val searchHistoryRepository = SearchHistoryRepository(application)
    private val homeContentCache = com.example.data.local.HomeContentCache.getInstance(application)
    private val genreWebseriesCache = java.util.concurrent.ConcurrentHashMap<String, List<Anime>>()

    // Local Search History reactive StateFlow (persisted in DataStore Preferences)
    val searchHistory: StateFlow<List<String>> = searchHistoryRepository.searchHistoryFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            searchHistoryRepository.addSearchQuery(trimmed)
        }
    }

    fun removeSearchQuery(query: String) {
        viewModelScope.launch {
            searchHistoryRepository.removeSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            searchHistoryRepository.clearHistory()
        }
    }

    // Device connection state
    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    // Watchlist Flow (Database reactive state)
    val watchlist: StateFlow<List<AnimeEntity>> = repository.watchlist
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val continueWatchingList: StateFlow<List<ContinueWatchingEntity>> = repository.continueWatchingList
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val continueWatchingHome: StateFlow<List<ContinueWatchingEntity>> = repository.continueWatchingList
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val continueWatchingAnime: StateFlow<List<ContinueWatchingEntity>> = repository.continueWatchingList
        .map { list -> list.filter { it.isAnime } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Home screen states
    private val _trendingAnime = MutableStateFlow<List<Anime>>(emptyList())
    val trendingAnime: StateFlow<List<Anime>> = _trendingAnime.asStateFlow()

    private val _popularAnime = MutableStateFlow<List<Anime>>(emptyList())
    val popularAnime: StateFlow<List<Anime>> = _popularAnime.asStateFlow()

    private val _tmdbAnimeList = MutableStateFlow<List<Anime>>(emptyList())
    val tmdbAnimeList: StateFlow<List<Anime>> = _tmdbAnimeList.asStateFlow()

    private val _popularMovies = MutableStateFlow<List<Anime>>(emptyList())
    val popularMovies: StateFlow<List<Anime>> = _popularMovies.asStateFlow()

    private val _popularTvShows = MutableStateFlow<List<Anime>>(emptyList())
    val popularTvShows: StateFlow<List<Anime>> = _popularTvShows.asStateFlow()

    private val _isLoadingHome = MutableStateFlow(true)
    val isLoadingHome: StateFlow<Boolean> = _isLoadingHome.asStateFlow()

    private val _isLoadingAnime = MutableStateFlow(true)
    val isLoadingAnime: StateFlow<Boolean> = _isLoadingAnime.asStateFlow()

    private val _isRefreshingHome = MutableStateFlow(false)
    val isRefreshingHome: StateFlow<Boolean> = _isRefreshingHome.asStateFlow()

    private val _isRefreshingAnime = MutableStateFlow(false)
    val isRefreshingAnime: StateFlow<Boolean> = _isRefreshingAnime.asStateFlow()

    private val _featuredAnime = MutableStateFlow<Anime?>(null)
    val featuredAnime: StateFlow<Anime?> = _featuredAnime.asStateFlow()

    // Search screen states
    private val _searchResults = MutableStateFlow<List<Anime>>(emptyList())
    val searchResults: StateFlow<List<Anime>> = _searchResults.asStateFlow()

    private val _isLoadingSearch = MutableStateFlow(false)
    val isLoadingSearch: StateFlow<Boolean> = _isLoadingSearch.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearchSubmitted = MutableStateFlow(false)
    val isSearchSubmitted: StateFlow<Boolean> = _isSearchSubmitted.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    fun setSearchSubmitted(submitted: Boolean) {
        _isSearchSubmitted.value = submitted
        if (submitted) {
            val query = _searchQuery.value.trim()
            if (query.isNotEmpty()) {
                addSearchQuery(query)
            }
        }
    }

    private val _selectedGenre = MutableStateFlow<String?>("Action")
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _selectedContentType = MutableStateFlow("All")
    val selectedContentType: StateFlow<String> = _selectedContentType.asStateFlow()

    fun setContentType(contentType: String) {
        _selectedContentType.value = contentType
    }

    private val _trendingHome = MutableStateFlow<List<Anime>>(emptyList())
    val trendingHome: StateFlow<List<Anime>> = _trendingHome.asStateFlow()

    private val _heroItems = MutableStateFlow<List<Anime>>(emptyList())
    val heroItems: StateFlow<List<Anime>> = _heroItems.asStateFlow()

    private val _homeCategories = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val homeCategories: StateFlow<Map<String, List<Anime>>> = _homeCategories.asStateFlow()

    private val _homeSections = MutableStateFlow<List<com.example.data.api.DynamicHomeSection>>(
        emptyList()
    )
    val homeSections: StateFlow<List<com.example.data.api.DynamicHomeSection>> = _homeSections.asStateFlow()

    // Home upgraded interactive sections: Indian Stars, inline Tabbed Movies/Series shelves, Endless Most Trending Grid
    private val _indianStars = MutableStateFlow<List<com.example.data.moviebox.MovieBoxCastMember>>(emptyList())
    val indianStars: StateFlow<List<com.example.data.moviebox.MovieBoxCastMember>> = _indianStars.asStateFlow()

    private val _tabbedMovieShelves = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val tabbedMovieShelves: StateFlow<Map<String, List<Anime>>> = _tabbedMovieShelves.asStateFlow()

    private val _tabbedSeriesShelves = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val tabbedSeriesShelves: StateFlow<Map<String, List<Anime>>> = _tabbedSeriesShelves.asStateFlow()

    private val _globalDramaTabs = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val globalDramaTabs: StateFlow<Map<String, List<Anime>>> = _globalDramaTabs.asStateFlow()

    private val _hollywoodHindiShelf = MutableStateFlow<List<Anime>>(emptyList())
    val hollywoodHindiShelf: StateFlow<List<Anime>> = _hollywoodHindiShelf.asStateFlow()

    private val _freshDropsShelf = MutableStateFlow<List<Anime>>(emptyList())
    val freshDropsShelf: StateFlow<List<Anime>> = _freshDropsShelf.asStateFlow()

    private val _indiaRankingCharts = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val indiaRankingCharts: StateFlow<List<Pair<String, String>>> = _indiaRankingCharts.asStateFlow()

    private val _homeCollectionShelves = MutableStateFlow<List<com.example.data.moviebox.MobileFranchiseShelf>>(emptyList())
    val homeCollectionShelves: StateFlow<List<com.example.data.moviebox.MobileFranchiseShelf>> = _homeCollectionShelves.asStateFlow()

    private val _mostTrendingGridItems = MutableStateFlow<List<Anime>>(emptyList())
    val mostTrendingGridItems: StateFlow<List<Anime>> = _mostTrendingGridItems.asStateFlow()

    private val _isLoadingMoreMostTrending = MutableStateFlow(false)
    val isLoadingMoreMostTrending: StateFlow<Boolean> = _isLoadingMoreMostTrending.asStateFlow()

    private val _hasMoreMostTrending = MutableStateFlow(true)
    val hasMoreMostTrending: StateFlow<Boolean> = _hasMoreMostTrending.asStateFlow()

    private var mostTrendingPage = 0
    private var indianStarsJob: kotlinx.coroutines.Job? = null
    private var initialCacheHydrationJob: kotlinx.coroutines.Job? = null
    private var animeCacheHydrationJob: kotlinx.coroutines.Job? = null
    @Volatile private var homeHydratedFreshFromDisk: Boolean = false
    @Volatile private var animeHydratedFreshFromDisk: Boolean = false
    @Volatile private var networkMonitorRegisteredAtMs: Long = 0L
    private val categoryHubTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // Details screen states
    private val _selectedAnimeDetails = MutableStateFlow<Anime?>(null)
    val selectedAnimeDetails: StateFlow<Anime?> = _selectedAnimeDetails.asStateFlow()

    private val _isLoadingDetails = MutableStateFlow(false)
    val isLoadingDetails: StateFlow<Boolean> = _isLoadingDetails.asStateFlow()

    private val _localWatchlistItem = MutableStateFlow<AnimeEntity?>(null)
    val localWatchlistItem: StateFlow<AnimeEntity?> = _localWatchlistItem.asStateFlow()

    private val _seasonEpisodes = MutableStateFlow<List<com.example.data.api.TmdbEpisode>>(emptyList())
    val seasonEpisodes: StateFlow<List<com.example.data.api.TmdbEpisode>> = _seasonEpisodes.asStateFlow()

    private val _isLoadingEpisodes = MutableStateFlow(false)
    val isLoadingEpisodes: StateFlow<Boolean> = _isLoadingEpisodes.asStateFlow()

    // TMDB / MovieBox Similar & More Like This for Details screen
    private val _detailsSimilarAnime = MutableStateFlow<List<Anime>>(emptyList())
    val detailsSimilarAnime: StateFlow<List<Anime>> = _detailsSimilarAnime.asStateFlow()

    private val _isLoadingSimilar = MutableStateFlow(false)
    val isLoadingSimilar: StateFlow<Boolean> = _isLoadingSimilar.asStateFlow()

    private val _movieBoxDubs = MutableStateFlow<List<com.example.data.moviebox.MovieBoxDubVariant>>(emptyList())
    val movieBoxDubs: StateFlow<List<com.example.data.moviebox.MovieBoxDubVariant>> = _movieBoxDubs.asStateFlow()

    // Home top category filter bar states (All, Movies, Series, Bollywood, South, K-Drama, C-Drama, Short TV)
    private val _selectedHomeCategory = MutableStateFlow(com.example.data.moviebox.HomeCategoryTab.ALL)
    val selectedHomeCategory: StateFlow<com.example.data.moviebox.HomeCategoryTab> = _selectedHomeCategory.asStateFlow()

    private val _homeCategoryFeeds = MutableStateFlow<Map<com.example.data.moviebox.HomeCategoryTab, com.example.data.moviebox.CategoryFeedState>>(emptyMap())
    val homeCategoryFeeds: StateFlow<Map<com.example.data.moviebox.HomeCategoryTab, com.example.data.moviebox.CategoryFeedState>> = _homeCategoryFeeds.asStateFlow()

    // Live Search discovery states (MovieBox everyone-search trending pills)
    private val _everyoneSearchTerms = MutableStateFlow<List<String>>(emptyList())
    val everyoneSearchTerms: StateFlow<List<String>> = _everyoneSearchTerms.asStateFlow()

    // Anime screen categories (100% MovieBox India Animation/Anime)
    private val _selectedAnimeFilter = MutableStateFlow(com.example.data.moviebox.AnimeFilterTab.ALL)
    val selectedAnimeFilter: StateFlow<com.example.data.moviebox.AnimeFilterTab> = _selectedAnimeFilter.asStateFlow()

    private val _animeFilterFeeds = MutableStateFlow<Map<com.example.data.moviebox.AnimeFilterTab, com.example.data.moviebox.CategoryFeedState>>(emptyMap())
    val animeFilterFeeds: StateFlow<Map<com.example.data.moviebox.AnimeFilterTab, com.example.data.moviebox.CategoryFeedState>> = _animeFilterFeeds.asStateFlow()

    private val _animeCategories = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val animeCategories: StateFlow<Map<String, List<Anime>>> = _animeCategories.asStateFlow()

    // Official MovieBox Mobile BFF tabId=8 Anime Hero Banners + Multi-Tab Anime Rankings + Seasonal Anime Collections
    private val _animeHeroItems = MutableStateFlow<List<Anime>>(emptyList())
    val animeHeroItems: StateFlow<List<Anime>> = _animeHeroItems.asStateFlow()

    private val _tabbedAnimeRankings = MutableStateFlow<Map<String, List<Anime>>>(emptyMap())
    val tabbedAnimeRankings: StateFlow<Map<String, List<Anime>>> = _tabbedAnimeRankings.asStateFlow()

    private val _animeCollectionShelves = MutableStateFlow<List<com.example.data.moviebox.MobileFranchiseShelf>>(emptyList())
    val animeCollectionShelves: StateFlow<List<com.example.data.moviebox.MobileFranchiseShelf>> = _animeCollectionShelves.asStateFlow()

    private val _animeFilterChips = MutableStateFlow<List<com.example.data.moviebox.MobileCategoryFilterChip>>(emptyList())
    val animeFilterChips: StateFlow<List<com.example.data.moviebox.MobileCategoryFilterChip>> = _animeFilterChips.asStateFlow()

    // All Animation / Anime grid for endless scroll (100% MovieBox paginated)
    private val _allAnimationAnime = MutableStateFlow<List<Anime>>(emptyList())
    val allAnimationAnime: StateFlow<List<Anime>> = _allAnimationAnime.asStateFlow()

    private val _isLoadingMoreAnimeGrid = MutableStateFlow(false)
    val isLoadingMoreAnimeGrid: StateFlow<Boolean> = _isLoadingMoreAnimeGrid.asStateFlow()

    private var animeAllGridPage = 1
    private var animeAllGridHasMore = true

    // Global Error and UI State flows
    private val _homeError = MutableStateFlow<String?>(null)
    val homeError: StateFlow<String?> = _homeError.asStateFlow()

    // Legacy Curated Collections & Franchise states (disconnected from Cloudflare Worker; kept empty so UI remains clean)
    private val _curatedCollections = MutableStateFlow<List<com.example.data.api.CuratedCollection>>(emptyList())
    val curatedCollections: StateFlow<List<com.example.data.api.CuratedCollection>> = _curatedCollections.asStateFlow()

    private val _franchiseItems = MutableStateFlow<List<com.example.data.api.FranchiseItem>>(emptyList())
    val franchiseItems: StateFlow<List<com.example.data.api.FranchiseItem>> = _franchiseItems.asStateFlow()

    private val _selectedCuratedCollection = MutableStateFlow<com.example.data.api.CuratedCollection?>(null)
    val selectedCuratedCollection: StateFlow<com.example.data.api.CuratedCollection?> = _selectedCuratedCollection.asStateFlow()

    private val _curatedCollectionItems = MutableStateFlow<List<Anime>>(emptyList())
    val curatedCollectionItems: StateFlow<List<Anime>> = _curatedCollectionItems.asStateFlow()

    private val _isLoadingCuratedCollection = MutableStateFlow(false)
    val isLoadingCuratedCollection: StateFlow<Boolean> = _isLoadingCuratedCollection.asStateFlow()

    private val _isLoadingMoreCuratedCollection = MutableStateFlow(false)
    val isLoadingMoreCuratedCollection: StateFlow<Boolean> = _isLoadingMoreCuratedCollection.asStateFlow()

    private val _hasMoreCuratedItems = MutableStateFlow(false)
    val hasMoreCuratedItems: StateFlow<Boolean> = _hasMoreCuratedItems.asStateFlow()

    private var currentCuratedPageIndex = 1
    private var currentCuratedCollectionId: String = ""

    fun loadCuratedCollection(collectionId: String) {
        currentCuratedCollectionId = collectionId
        currentCuratedPageIndex = 1
        _hasMoreCuratedItems.value = false
        _isLoadingMoreCuratedCollection.value = false

        viewModelScope.launch {
            _isLoadingCuratedCollection.value = true
            _selectedCuratedCollection.value = com.example.data.api.CuratedCollection(
                id = collectionId,
                title = "Collection"
            )
            _curatedCollectionItems.value = emptyList()
            try {
                val (listTitle, subjects, _) = com.example.data.moviebox.MovieBoxClient
                    .fetchRankingListById(collectionId)
                    .getOrNull() ?: Triple("", emptyList(), false)
                if (listTitle.isNotBlank()) {
                    _selectedCuratedCollection.value = com.example.data.api.CuratedCollection(
                        id = collectionId,
                        title = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(listTitle).ifBlank { listTitle }
                    )
                }
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(subjects).map { it.toAnime() }
                }
                _curatedCollectionItems.value = mapped
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading MovieBox collection: $collectionId", e)
            } finally {
                _isLoadingCuratedCollection.value = false
            }
        }
    }

    fun loadMoreCuratedItems() {
        _hasMoreCuratedItems.value = false
    }

    // Ranked Genre Movies States (100% MovieBox catalog)
    private val _rankedGenreCard = MutableStateFlow<MovieGenreCard?>(null)
    val rankedGenreCard: StateFlow<MovieGenreCard?> = _rankedGenreCard.asStateFlow()

    private val _rankedGenreTitle = MutableStateFlow("")
    val rankedGenreTitle: StateFlow<String> = _rankedGenreTitle.asStateFlow()

    private val _rankedGenrePoster = MutableStateFlow("")
    val rankedGenrePoster: StateFlow<String> = _rankedGenrePoster.asStateFlow()

    private val _rankedGenreItems = MutableStateFlow<List<Anime>>(emptyList())
    val rankedGenreItems: StateFlow<List<Anime>> = _rankedGenreItems.asStateFlow()

    private val _isLoadingRankedGenre = MutableStateFlow(false)
    val isLoadingRankedGenre: StateFlow<Boolean> = _isLoadingRankedGenre.asStateFlow()

    fun loadRankedGenreMovies(
        genreId: String,
        title: String = "",
        posterUrl: String = "",
        genreKeyword: String = "",
        isCollection: Boolean = false,
        isAnime: Boolean = true
    ) {
        viewModelScope.launch {
            _isLoadingRankedGenre.value = true
            _rankedGenreItems.value = emptyList()
            val card = if (isCollection) null else {
                MovieGenreCardDefaults.sweetLoveCards.find { it.id == genreId }
                    ?: MovieGenreCardDefaults.defaultCards.find { it.id == genreId }
            }
            _rankedGenreCard.value = card
            val cleanedTitle = title.trim().removePrefix("!").trim()
            _rankedGenreTitle.value = when {
                cleanedTitle.isNotBlank() -> com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(cleanedTitle).ifBlank { cleanedTitle }
                card != null -> card.title
                else -> if (isCollection) "Top Collection" else "Ranked Titles"
            }
            _rankedGenrePoster.value = if (posterUrl.isNotBlank()) posterUrl else card?.posterUrl ?: ""

            try {
                val resolvedSubjects = if (isCollection) {
                    val (listTitle, subjects, _) = com.example.data.moviebox.MovieBoxClient
                        .fetchRankingListById(
                            rankingId = genreId,
                            fallbackTitle = _rankedGenreTitle.value,
                            page = 1,
                            perPage = 30
                        )
                        .getOrNull() ?: Triple("", emptyList(), false)
                    if (title.isBlank() && listTitle.isNotBlank()) {
                        _rankedGenreTitle.value = com.example.data.moviebox.MovieBoxCatalogBridge
                            .rebrandShelfTitle(listTitle).ifBlank { listTitle }
                    }
                    subjects
                } else {
                    val searchKey = if (genreKeyword.isNotBlank()) genreKeyword else card?.genreKeyword ?: genreId
                    val filteredSubjects = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1006,
                        page = 1,
                        perPage = 30,
                        genre = searchKey,
                        sort = "Hottest"
                    ).getOrNull()?.first.orEmpty()

                    filteredSubjects.ifEmpty {
                        com.example.data.moviebox.MovieBoxClient.search(searchKey).getOrNull().orEmpty()
                    }
                }
                val hint = if (isAnime) "Anime" else ""
                _rankedGenreItems.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(resolvedSubjects).map { it.toAnime(shelfHint = hint) }
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading ranked titles from MovieBox for $genreId (isCollection=$isCollection)", e)
                _rankedGenreItems.value = emptyList()
            } finally {
                _isLoadingRankedGenre.value = false
            }
        }
    }

    private val _animeError = MutableStateFlow<String?>(null)
    val animeError: StateFlow<String?> = _animeError.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _detailsError = MutableStateFlow<String?>(null)
    val detailsError: StateFlow<String?> = _detailsError.asStateFlow()

    private val _seeAllError = MutableStateFlow<String?>(null)
    val seeAllError: StateFlow<String?> = _seeAllError.asStateFlow()

    private val _globalErrorMessage = MutableStateFlow<String?>(null)
    val globalErrorMessage: StateFlow<String?> = _globalErrorMessage.asStateFlow()

    // Dedicated Worker Anime Details states
    private val _selectedWorkerAnime = MutableStateFlow<Anime?>(null)
    val selectedWorkerAnime: StateFlow<Anime?> = _selectedWorkerAnime.asStateFlow()

    private val _isLoadingWorkerDetails = MutableStateFlow(false)
    val isLoadingWorkerDetails: StateFlow<Boolean> = _isLoadingWorkerDetails.asStateFlow()

    private val _workerDetailsError = MutableStateFlow<String?>(null)
    val workerDetailsError: StateFlow<String?> = _workerDetailsError.asStateFlow()

    private val _workerSimilarAnime = MutableStateFlow<List<Anime>>(emptyList())
    val workerSimilarAnime: StateFlow<List<Anime>> = _workerSimilarAnime.asStateFlow()

    private var workerDetailsLoadJob: kotlinx.coroutines.Job? = null

    fun loadWorkerAnimeDetails(id: Int) {
        workerDetailsLoadJob?.cancel()
        workerDetailsLoadJob = viewModelScope.launch {
            _isLoadingWorkerDetails.value = true
            _workerDetailsError.value = null
            _selectedWorkerAnime.value = null
            _localWatchlistItem.value = null
            _workerSimilarAnime.value = emptyList()
            _movieBoxDubs.value = emptyList()

            // MovieBox Anime path inside MaQi's dedicated Inline-Player AnimeWorkerDetailsScreen
            if (com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id)) {
                try {
                    var subject = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(id)
                    if (subject == null) {
                        val wl = repository.getAnimeFromDatabase(id)
                        val cw = repository.getContinueWatchingById(id)
                        val fallbackTitle = wl?.title ?: cw?.title
                        if (!fallbackTitle.isNullOrBlank()) {
                            val found = com.example.data.moviebox.MovieBoxClient.search(fallbackTitle)
                                .getOrNull()?.firstOrNull()
                            if (found != null) {
                                subject = found
                                com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(id, found)
                            }
                        }
                    }

                    if (subject == null) {
                        _workerDetailsError.value = "Anime details could not be found."
                        return@launch
                    }

                    val cachedDetail = com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(id)
                    if (cachedDetail != null) {
                        val mappedCached = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            cachedDetail.toDetailedAnime(id)
                        }
                        val sortedDubs = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                            cachedDetail.dubs,
                            cachedDetail.subject.subjectId
                        )
                        val dubRawIds = buildSet {
                            if (cachedDetail.subject.subjectId.isNotBlank()) add(cachedDetail.subject.subjectId)
                            sortedDubs.forEach { if (it.subjectId.isNotBlank()) add(it.subjectId) }
                        }
                        _selectedWorkerAnime.value = mappedCached
                        _movieBoxDubs.value = sortedDubs
                        val cleanedRecs = com.example.data.moviebox.MovieBoxCatalogBridge.filterDetailRecommendations(
                            currentSubject = cachedDetail.subject,
                            dubs = sortedDubs,
                            recommendations = cachedDetail.recommendations
                        )
                        _workerSimilarAnime.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            cleanedRecs.map { it.toAnime(shelfHint = "Anime") }
                        }.ifEmpty {
                            com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = _trendingAnime.value + _popularAnime.value,
                                excludeBaseTitle = mappedCached.displayTitle,
                                excludeIds = setOf(id),
                                excludeRawIds = dubRawIds
                            ).take(18)
                        }
                        checkLocalWatchlistStatus(id)
                        _isLoadingWorkerDetails.value = false
                        return@launch
                    }

                    // Show instant card metadata preview while full MovieBox detail & seasons load
                    _selectedWorkerAnime.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        subject.toAnime(shelfHint = "Anime").copy(id = id)
                    }
                    checkLocalWatchlistStatus(id)

                    val detailResult = com.example.data.moviebox.MovieBoxClient.fetchDetail(subject)
                    detailResult.fold(
                        onSuccess = { detail ->
                            com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(id, detail)
                            val detailedAnime = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                detail.toDetailedAnime(id)
                            }
                            val sortedDubs = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                                detail.dubs,
                                detail.subject.subjectId
                            )
                            val dubRawIds = buildSet {
                                if (detail.subject.subjectId.isNotBlank()) add(detail.subject.subjectId)
                                sortedDubs.forEach { if (it.subjectId.isNotBlank()) add(it.subjectId) }
                            }
                            _selectedWorkerAnime.value = detailedAnime
                            _movieBoxDubs.value = sortedDubs
                            val cleanedRecs = com.example.data.moviebox.MovieBoxCatalogBridge.filterDetailRecommendations(
                                currentSubject = detail.subject,
                                dubs = sortedDubs,
                                recommendations = detail.recommendations
                            )
                            val mappedRecs = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                cleanedRecs.map { it.toAnime(shelfHint = "Anime") }
                            }
                            _workerSimilarAnime.value = mappedRecs.ifEmpty {
                                com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                    items = _trendingAnime.value + _popularAnime.value,
                                    excludeBaseTitle = detailedAnime.displayTitle,
                                    excludeIds = setOf(id),
                                    excludeRawIds = dubRawIds
                                ).take(18)
                            }
                        },
                        onFailure = { err ->
                            Loge("AnimeViewModel", "Error fetching MovieBox anime details: $id", err)
                            _workerSimilarAnime.value = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = _trendingAnime.value + _popularAnime.value,
                                excludeBaseTitle = subject.title,
                                excludeIds = setOf(id)
                            ).take(18)
                        }
                    )
                } catch (e: Exception) {
                    Loge("AnimeViewModel", "Error loading MovieBox worker anime details: $id", e)
                    if (_selectedWorkerAnime.value == null) {
                        _workerDetailsError.value = "Unable to load anime details. Please retry."
                    }
                } finally {
                    _isLoadingWorkerDetails.value = false
                }
                return@launch
            }

            try {
                // Legacy Watchlist / ContinueWatching ID fallback -> resolve via MovieBox title search or local disk cache ONLY (zero worker/TMDB network calls)
                val wl = repository.getAnimeFromDatabase(id)
                val cw = repository.getContinueWatchingById(id)
                val savedTitle = wl?.title ?: cw?.title
                var resolvedSubject = if (!savedTitle.isNullOrBlank()) {
                    com.example.data.moviebox.MovieBoxClient.search(savedTitle).getOrNull()?.firstOrNull()
                } else null

                if (resolvedSubject != null) {
                    val detail = com.example.data.moviebox.MovieBoxClient.fetchDetail(resolvedSubject).getOrNull()
                    val finalItem = if (detail != null) {
                        com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(id, detail)
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) { detail.toDetailedAnime(id) }
                    } else {
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) { resolvedSubject.toAnime(shelfHint = "Anime").copy(id = id) }
                    }
                    _selectedWorkerAnime.value = finalItem
                    checkLocalWatchlistStatus(id)
                    _workerSimilarAnime.value = (_trendingAnime.value + _popularAnime.value).filter { it.id != id }.take(18)
                } else {
                    val localCached = animeCatalogRepository.getAnimeDetails(id)
                    _selectedWorkerAnime.value = localCached
                    if (localCached == null) {
                        _workerDetailsError.value = "Anime details could not be found."
                    } else {
                        checkLocalWatchlistStatus(id)
                        _workerSimilarAnime.value = (_trendingAnime.value + _popularAnime.value).filter { it.id != id }.take(18)
                    }
                }
            } catch (e: Exception) {
                _workerDetailsError.value = "Unable to load anime details. Please retry."
            } finally {
                _isLoadingWorkerDetails.value = false
            }
        }
    }

    // Dedicated Anime-Only Search states (Zero TMDB calls)
    enum class AnimeSortOption(val displayName: String, val icon: String) {
        RELEVANCE("Best Match", "🎯"),
        RATING("Top Rated", "⭐"),
        NEWEST("Latest", "📅"),
        EPISODES("Most Episodes", "📺")
    }

    private val _animeSearchQuery = MutableStateFlow("")
    val animeSearchQuery: StateFlow<String> = _animeSearchQuery.asStateFlow()

    private val _animeSearchSelectedGenre = MutableStateFlow<String?>("All")
    val animeSearchSelectedGenre: StateFlow<String?> = _animeSearchSelectedGenre.asStateFlow()

    private val _animeSearchSortOption = MutableStateFlow(AnimeSortOption.RELEVANCE)
    val animeSearchSortOption: StateFlow<AnimeSortOption> = _animeSearchSortOption.asStateFlow()

    private val _animeSearchResults = MutableStateFlow<List<Anime>>(emptyList())
    val animeSearchResults: StateFlow<List<Anime>> = _animeSearchResults.asStateFlow()

    private val _isLoadingAnimeSearch = MutableStateFlow(false)
    val isLoadingAnimeSearch: StateFlow<Boolean> = _isLoadingAnimeSearch.asStateFlow()

    private val _animeSearchSuggestions = MutableStateFlow<List<Anime>>(emptyList())
    val animeSearchSuggestions: StateFlow<List<Anime>> = _animeSearchSuggestions.asStateFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun setupAnimeSearchDebounce() {
        viewModelScope.launch {
            combine(_animeSearchQuery, _animeSearchSelectedGenre, _animeSearchSortOption) { query, genre, sort ->
                Triple(query, genre, sort)
            }
            .debounce { (query, genre, _) ->
                val hasFilter = genre != null && genre != "All" && genre.isNotBlank()
                if (query.isBlank() && !hasFilter) 0L else 300L
            }
            .distinctUntilChanged()
            .collectLatest { (query, genre, sort) ->
                executeWorkerAnimeSearch(query, genre, sort)
            }
        }
    }

    fun setAnimeSearchSort(sortOption: AnimeSortOption) {
        _animeSearchSortOption.value = sortOption
    }

    fun onAnimeSearchQueryChanged(query: String) {
        _animeSearchQuery.value = query
        if (query.isNotBlank() && query.length >= 2) {
            viewModelScope.launch {
                try {
                    val queryPrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(query)
                    val localPool = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        items = _trendingAnime.value + _popularAnime.value + _allAnimationAnime.value + _animeCategories.value.values.flatten(),
                        preferredLanguage = queryPrefLang
                    )
                    val localMatches = localPool.filter { item ->
                        item.displayTitle.contains(query.trim(), ignoreCase = true)
                    }.take(6)
                    if (localMatches.size >= 4) {
                        _animeSearchSuggestions.value = localMatches
                    } else {
                        val remote = com.example.data.moviebox.MovieBoxClient.search(
                            keyword = query.trim(),
                            subjectType = com.example.data.moviebox.MovieBoxSubjectType.ALL,
                            page = 1,
                            perPage = 12
                        ).getOrDefault(emptyList())
                        val animeFiltered = remote.filter { sub ->
                            sub.genres.any { it.contains("anime", ignoreCase = true) || it.contains("animation", ignoreCase = true) } ||
                                sub.country.equals("Japan", ignoreCase = true)
                        }.ifEmpty { remote.take(6) }
                        val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            deduplicateSubjectsByBaseTitle(animeFiltered, preferredLanguage = queryPrefLang)
                                .map { it.toAnime(shelfHint = "Anime") }
                        }
                        _animeSearchSuggestions.value = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = localMatches + mapped,
                            preferredLanguage = queryPrefLang
                        ).take(6)
                    }
                } catch (e: Exception) {
                    _animeSearchSuggestions.value = emptyList()
                }
            }
        } else {
            _animeSearchSuggestions.value = emptyList()
        }
    }

    fun searchWorkerAnime(query: String, genre: String? = null) {
        _animeSearchQuery.value = query
        if (genre != null) {
            _animeSearchSelectedGenre.value = genre
        }
        onAnimeSearchQueryChanged(query)
    }

    fun submitWorkerAnimeSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            addSearchQuery(trimmed)
        }
        _animeSearchQuery.value = query
        _animeSearchSuggestions.value = emptyList()
        viewModelScope.launch {
            executeWorkerAnimeSearch(query, _animeSearchSelectedGenre.value, _animeSearchSortOption.value)
        }
    }

    private suspend fun executeWorkerAnimeSearch(query: String, genre: String?, sort: AnimeSortOption) {
        val effectiveGenre = if (genre == "All" || genre.isNullOrBlank()) null else genre
        if (query.isBlank() && effectiveGenre == null) {
            _animeSearchResults.value = emptyList()
            _isLoadingAnimeSearch.value = false
            return
        }
        _isLoadingAnimeSearch.value = true
        try {
            val queryPrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(query)
            val rawResults = if (query.isBlank() && effectiveGenre != null) {
                val (subjects, _) = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = 1006,
                    page = 1,
                    perPage = 30,
                    country = "Japan",
                    genre = effectiveGenre,
                    sort = "ForYou"
                ).getOrDefault(emptyList<com.example.data.moviebox.MovieBoxSubject>() to false)
                with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = queryPrefLang)
                        .map { it.toAnime(shelfHint = "Anime") }
                }
            } else {
                val localPool = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    items = _trendingAnime.value + _popularAnime.value + _allAnimationAnime.value + _animeCategories.value.values.flatten(),
                    preferredLanguage = queryPrefLang
                )
                val localHits = localPool.filter { item ->
                    val matchesQuery = query.isBlank() || item.displayTitle.contains(query.trim(), ignoreCase = true)
                    val matchesGenre = effectiveGenre == null || item.genres?.any { it.contains(effectiveGenre, ignoreCase = true) } == true
                    matchesQuery && matchesGenre
                }
                val remoteSubjects = com.example.data.moviebox.MovieBoxClient.search(
                    keyword = query.trim(),
                    subjectType = com.example.data.moviebox.MovieBoxSubjectType.ALL,
                    page = 1,
                    perPage = 24
                ).getOrDefault(emptyList())
                val prioritizedRemote = remoteSubjects.filter { sub ->
                    val matchesGenre = effectiveGenre == null || sub.genres.any { it.contains(effectiveGenre, ignoreCase = true) }
                    val isAnimeLike = sub.genres.any {
                        it.contains("anime", ignoreCase = true) || it.contains("animation", ignoreCase = true)
                    } || sub.country.equals("Japan", ignoreCase = true)
                    matchesGenre && isAnimeLike
                }.ifEmpty {
                    if (effectiveGenre == null) remoteSubjects else emptyList()
                }
                val mappedRemote = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(prioritizedRemote, preferredLanguage = queryPrefLang)
                        .map { it.toAnime(shelfHint = "Anime") }
                }
                com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    items = localHits + mappedRemote,
                    preferredLanguage = queryPrefLang
                )
            }

            val sortedResults = when (sort) {
                AnimeSortOption.RELEVANCE -> rawResults
                AnimeSortOption.RATING -> rawResults.sortedWith(
                    compareByDescending<Anime> { it.averageScore ?: 0 }
                        .thenByDescending { it.seasonYear ?: 0 }
                )
                AnimeSortOption.NEWEST -> rawResults.sortedWith(
                    compareByDescending<Anime> { it.seasonYear ?: 0 }
                        .thenByDescending { it.averageScore ?: 0 }
                )
                AnimeSortOption.EPISODES -> rawResults.sortedWith(
                    compareByDescending<Anime> { it.episodes ?: 0 }
                        .thenByDescending { it.averageScore ?: 0 }
                )
            }
            _animeSearchResults.value = sortedResults
        } catch (e: Exception) {
            _animeSearchResults.value = emptyList()
        } finally {
            _isLoadingAnimeSearch.value = false
        }
    }

    fun clearWorkerAnimeSearch() {
        _animeSearchQuery.value = ""
        _animeSearchSelectedGenre.value = "All"
        _animeSearchSortOption.value = AnimeSortOption.RELEVANCE
        _animeSearchResults.value = emptyList()
        _animeSearchSuggestions.value = emptyList()
        _isLoadingAnimeSearch.value = false
    }

    fun isWorkerAnime(id: Int): Boolean {
        if (com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id)) return false
        return animeCatalogRepository.isWorkerAnime(id)
    }

    fun dismissGlobalError() {
        _globalErrorMessage.value = null
    }

    fun setGlobalError(message: String) {
        _globalErrorMessage.value = message
    }

    // "See All" screen feature states
    private val _seeAllTitle = MutableStateFlow("")
    val seeAllTitle: StateFlow<String> = _seeAllTitle.asStateFlow()

    private val _seeAllItems = MutableStateFlow<List<Anime>>(emptyList())
    val seeAllItems: StateFlow<List<Anime>> = _seeAllItems.asStateFlow()

    private val _seeAllCurrentPage = MutableStateFlow(1)
    val seeAllCurrentPage: StateFlow<Int> = _seeAllCurrentPage.asStateFlow()

    private val _isSeeAllLoadingNextPage = MutableStateFlow(false)
    val isSeeAllLoadingNextPage: StateFlow<Boolean> = _isSeeAllLoadingNextPage.asStateFlow()

    private val _isSeeAllRefreshing = MutableStateFlow(false)
    val isSeeAllRefreshing: StateFlow<Boolean> = _isSeeAllRefreshing.asStateFlow()

    private val _hasMoreSeeAll = MutableStateFlow(true)
    val hasMoreSeeAll: StateFlow<Boolean> = _hasMoreSeeAll.asStateFlow()

    private val _isSeeAllAnime = MutableStateFlow(false)
    val isSeeAllAnime: StateFlow<Boolean> = _isSeeAllAnime.asStateFlow()

    private val _seeAllEndpoint = MutableStateFlow<String?>(null)
    val seeAllEndpoint: StateFlow<String?> = _seeAllEndpoint.asStateFlow()

    private val _seeAllRankingId = MutableStateFlow<String?>(null)
    private val _seeAllStaffId = MutableStateFlow<String?>(null)

    fun setIsSeeAllAnime(isAnime: Boolean) {
        _isSeeAllAnime.value = isAnime
    }

    private var seeAllJob: kotlinx.coroutines.Job? = null

    fun openMovieBoxCollection(
        collectionId: String,
        title: String,
        isAnime: Boolean = false
    ) {
        seeAllJob?.cancel()
        _isSeeAllLoadingNextPage.value = false
        _seeAllRankingId.value = collectionId.trim().ifBlank { null }
        _seeAllStaffId.value = null
        _seeAllTitle.value = title.trim().ifBlank { "Collection" }
        _isSeeAllAnime.value = isAnime
        _seeAllEndpoint.value = null
        _seeAllItems.value = emptyList()
        _seeAllCurrentPage.value = 0
        _hasMoreSeeAll.value = true
        _seeAllError.value = null
        refreshSeeAllList()
    }

    fun openStaffFilmography(staff: com.example.data.moviebox.MovieBoxCastMember) {
        seeAllJob?.cancel()
        _isSeeAllLoadingNextPage.value = false
        _seeAllStaffId.value = staff.staffId.trim().ifBlank { null }
        _seeAllRankingId.value = null
        _seeAllTitle.value = staff.name.trim().ifBlank { "Filmography" }
        _isSeeAllAnime.value = false
        _seeAllEndpoint.value = null
        _seeAllItems.value = emptyList()
        _seeAllCurrentPage.value = 0
        _hasMoreSeeAll.value = true
        _seeAllError.value = null
        refreshSeeAllList()
    }

    fun selectSeeAllList(
        title: String,
        list: List<Anime>,
        isAnime: Boolean = false,
        endpoint: String? = null
    ) {
        val isSameActiveOtt = !isAnime &&
            list.isEmpty() &&
            _seeAllRankingId.value == null &&
            _seeAllStaffId.value == null &&
            _seeAllTitle.value.equals(title, ignoreCase = true) &&
            (_isSeeAllRefreshing.value || _isSeeAllLoadingNextPage.value || _seeAllItems.value.isNotEmpty())
        if (isSameActiveOtt) return

        seeAllJob?.cancel()
        _isSeeAllLoadingNextPage.value = false
        _isSeeAllRefreshing.value = false
        _seeAllRankingId.value = null
        _seeAllStaffId.value = null
        _seeAllTitle.value = title
        _isSeeAllAnime.value = isAnime
        val matchedSection = if (!isAnime) {
            _homeSections.value.firstOrNull {
                it.title.equals(title, ignoreCase = true) || it.id.equals(title, ignoreCase = true) ||
                title.contains(it.title, ignoreCase = true) || it.title.contains(title, ignoreCase = true)
            }
        } else null
        val targetEndpoint = endpoint ?: matchedSection?.endpoint
        _seeAllEndpoint.value = targetEndpoint

        val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(title)

        if (isAnime) {
            // 100% MovieBox Anime See All with live pagination
            val rawInitial = when {
                list.isNotEmpty() -> list
                !_animeCategories.value[title].isNullOrEmpty() -> _animeCategories.value[title].orEmpty()
                else -> _animeCategories.value.entries.firstOrNull {
                    it.key.equals(title, ignoreCase = true) || it.key.contains(title, ignoreCase = true)
                }?.value.orEmpty()
            }
            val resolvedInitial = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                items = rawInitial,
                preferredLanguage = prefLang
            )
            _seeAllItems.value = resolvedInitial
            _seeAllCurrentPage.value = 0
            _hasMoreSeeAll.value = true
            _seeAllError.value = null
            // Only fetch immediately when opening an empty category/chip; never auto-refresh populated shelves on open
            if (resolvedInitial.isEmpty()) {
                refreshSeeAllList()
            }
        } else {
            // Home categories & OTT screens: 100% MovieBox (Zero TMDB calls)
            val isOttScreen = isOfficialMovieBoxOttPlatform(title) || isMappedCustomOttPlatform(title)
            val rawInitial = if (isOttScreen && list.isEmpty()) {
                emptyList()
            } else {
                when {
                    list.isNotEmpty() -> list
                    !_homeCategories.value[title].isNullOrEmpty() -> _homeCategories.value[title].orEmpty()
                    else -> _homeCategories.value.entries.firstOrNull {
                        it.key.equals(title, ignoreCase = true) || it.key.contains(title, ignoreCase = true)
                    }?.value.orEmpty()
                }
            }
            val resolvedInitial = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                items = rawInitial,
                preferredLanguage = prefLang
            )
            val capped = resolvedInitial.take(120)
            _seeAllItems.value = capped
            _seeAllCurrentPage.value = 0
            _hasMoreSeeAll.value = capped.size < 120
            _seeAllError.value = null

            // Only fetch page 1 immediately for OTT screens or empty category shortcuts; keep populated shelves steady on open
            if (isOttScreen || capped.isEmpty()) {
                refreshSeeAllList()
            }
        }
    }

    private data class AnimeSeeAllFilterSpec(
        val channelId: Int,
        val country: String? = null,
        val classify: String? = null,
        val genre: String? = null,
        val sort: String = "ForYou"
    )

    private fun resolveMovieBoxAnimeFilterParams(title: String): AnimeSeeAllFilterSpec {
        val t = title.trim().lowercase()
        return when {
            t.contains("donghua") || t.contains("chinese") -> AnimeSeeAllFilterSpec(1006, country = "China")
            t.contains("movie") || t.contains("cinema") || t.contains("feature animation") || t.contains("films") -> AnimeSeeAllFilterSpec(1, genre = "Animation")
            t.contains("hindi") -> AnimeSeeAllFilterSpec(1006, classify = "Hindi dub")
            t.contains("english dub") -> AnimeSeeAllFilterSpec(1006, classify = "English dub")
            t.contains("new episode") || t.contains("latest") -> AnimeSeeAllFilterSpec(1006, country = "Japan", sort = "Latest")
            t.contains("action") || t.contains("shonen") || t.contains("supernatural") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Action")
            t.contains("adventure") || t.contains("classic") || t.contains("iconic") || t.contains("other world") || t.contains("otherworld") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Adventure")
            t.contains("romance") || t.contains("heartfelt") || t.contains("love") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Romance")
            t.contains("comedy") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Comedy")
            t.contains("sci") || t.contains("thrill") || t.contains("time") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Sci-Fi")
            t.contains("fantasy") || t.contains("isekai") || t.contains("reincarnat") || t.contains("second-life") -> AnimeSeeAllFilterSpec(1006, country = "Japan", genre = "Fantasy")
            else -> AnimeSeeAllFilterSpec(1006, country = "Japan")
        }
    }

    private fun resolveMovieBoxSeeAllQuery(title: String): Pair<String?, com.example.data.moviebox.MovieBoxSubjectType> {
        val t = title.trim().lowercase()
        return when {
            t.contains("top 10") || t.contains("trending") || t.contains("most watched") || t.contains("top picks") || t.contains("more to watch") || t == "hot" || t == "top 100" -> null to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("popular movie") || t.contains("top movies") || t.contains("top rated") || t == "movies" || t == "all movies" -> null to com.example.data.moviebox.MovieBoxSubjectType.MOVIE
            t.contains("popular series") || t.contains("top series") || t.contains("top show") || t == "series" || t == "all series" -> null to com.example.data.moviebox.MovieBoxSubjectType.SERIES
            t.contains("k-drama") || t.contains("kdrama") || t.contains("korean") -> "Korean" to com.example.data.moviebox.MovieBoxSubjectType.SERIES
            t.contains("c-drama") || t.contains("cdrama") || t.contains("chinese") -> "Chinese" to com.example.data.moviebox.MovieBoxSubjectType.SERIES
            t.contains("short") || t.contains("reel") || t.contains("mini series") -> "Short" to com.example.data.moviebox.MovieBoxSubjectType.SERIES
            t.contains("anime") -> "Anime" to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("netflix") -> "Netflix" to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("prime") -> "Prime" to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("hotstar") || t.contains("disney") -> "Disney" to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("zee") || t.contains("sony") || t.contains("mx") || t.contains("minitv") -> "Hindi" to com.example.data.moviebox.MovieBoxSubjectType.ALL
            t.contains("crunchyroll") -> "Anime" to com.example.data.moviebox.MovieBoxSubjectType.SERIES
            else -> title.replace(Regex("(?i)\\b(movies?|series|20\\d\\d|new releases?)\\b"), "").trim().ifBlank { title } to com.example.data.moviebox.MovieBoxSubjectType.ALL
        }
    }

    private suspend fun fetchSeeAllHomeSubjects(
        title: String,
        page: Int
    ): Pair<List<com.example.data.moviebox.MovieBoxSubject>, Boolean> {
        val lower = title.trim().lowercase()

        // 1. Official MovieBox OTT Platforms (Netflix, PrimeVideo, Disney/Hotstar, Zee5, AppleTV, Hoichoi, Hulu, Viu, Showmax)
        if (isOfficialMovieBoxOttPlatform(title)) {
            val ottPair = com.example.data.moviebox.MovieBoxClient.fetchPlatformPlaylist(
                platform = title,
                page = page,
                perPage = 5
            ).getOrNull()
            if (ottPair != null && ottPair.first.isNotEmpty()) {
                return ottPair
            }

            // Graceful fallback if a specific OTT page returns empty
            val (query, subjectType) = resolveMovieBoxSeeAllQuery(title)
            val fallback = com.example.data.moviebox.MovieBoxClient.search(
                keyword = query ?: title,
                subjectType = subjectType,
                page = page
            ).getOrDefault(emptyList())
            return fallback to (fallback.size >= 12)
        }

        // 2. Mapped OTT Providers not natively listed in MovieBox's /platform/play-list
        if (lower.contains("crunchyroll")) {
            val seriesPair = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                channelId = 1006,
                page = page,
                perPage = 24,
                country = "Japan",
                sort = "ForYou"
            ).getOrNull()
            val animeSeries = seriesPair?.first.orEmpty()
            val hasMoreSeries = seriesPair?.second ?: false
            val animeMovies = if (page == 1) {
                com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = 1,
                    page = 1,
                    perPage = 12,
                    country = "Japan",
                    genre = "Animation",
                    sort = "ForYou"
                ).getOrNull()?.first.orEmpty()
            } else emptyList()
            val combined = (animeSeries + animeMovies).distinctBy { it.subjectId.ifBlank { it.detailPath } }
            return combined to hasMoreSeries
        }

        if (lower.contains("sony") || lower.contains("mx") || lower.contains("minitv") || lower.contains("jiocinema")) {
            val sortOrder = if (lower.contains("mx")) "Latest" else "ForYou"
            val genreHint = if (lower.contains("minitv")) "Romance" else null
            val seriesPair = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                channelId = 2,
                page = page,
                perPage = 18,
                country = "India",
                genre = genreHint,
                sort = sortOrder
            ).getOrNull()
            val moviesPair = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                channelId = 1,
                page = page,
                perPage = 14,
                country = "India",
                sort = sortOrder
            ).getOrNull()
            val indianSeries = seriesPair?.first.orEmpty()
            val indianMovies = moviesPair?.first.orEmpty()
            val interleaved = mutableListOf<com.example.data.moviebox.MovieBoxSubject>()
            val maxSize = maxOf(indianSeries.size, indianMovies.size)
            for (i in 0 until maxSize) {
                if (i < indianSeries.size) interleaved.add(indianSeries[i])
                if (i < indianMovies.size) interleaved.add(indianMovies[i])
            }
            val hasMore = (seriesPair?.second == true) || (moviesPair?.second == true)
            return interleaved.distinctBy { it.subjectId.ifBlank { it.detailPath } } to hasMore
        }

        // 3. Home Category Filter Tabs (Movies, TV, ShortTV, Kids, Indian, Hindi, Tamil, Telugu)
        val matchedHomeTab = com.example.data.moviebox.HomeCategoryTab.entries.firstOrNull { tab ->
            tab != com.example.data.moviebox.HomeCategoryTab.ALL && (
                title.equals(tab.label, ignoreCase = true) ||
                    (tab.homeShelfMatch != null && title.contains(tab.homeShelfMatch, ignoreCase = true))
                )
        }
        if (matchedHomeTab != null) {
            val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                channelId = matchedHomeTab.channelId,
                page = page,
                perPage = 24,
                country = matchedHomeTab.country,
                classify = matchedHomeTab.classify,
                genre = matchedHomeTab.genre,
                sort = matchedHomeTab.sort
            ).getOrNull()
            return (res?.first.orEmpty()) to (res?.second ?: false)
        }

        // 3b. Dedicated MovieBox filter mapping for Home shelves, inline sub-tabs, Categories strip & India shelves
        val quickFilter: Triple<Int, String?, Pair<String?, String?>>? = when {
            lower.contains("hindi dub") || lower.contains("free in hindi") || lower.contains("free hindi") || lower.contains("dual audio") || lower.contains("dual-audio") -> Triple(1, null, "Hindi dub" to null)
            lower.contains("tamil") -> Triple(1, null, "Tamil dub" to null)
            lower.contains("telugu") -> Triple(1, null, "Telugu dub" to null)
            lower.startsWith("indian ") && lower.contains("action") -> Triple(2, "India", null to "Action")
            lower.startsWith("indian ") && lower.contains("romance") -> Triple(2, "India", null to "Romance")
            lower.startsWith("indian ") && lower.contains("comedy") -> Triple(2, "India", null to "Comedy")
            lower.startsWith("indian ") && (lower.contains("crime") || lower.contains("thriller")) -> Triple(2, "India", null to "Thriller")
            lower.startsWith("indian ") && lower.contains("horror") -> Triple(2, "India", null to "Horror")
            lower.startsWith("indian ") && lower.contains("drama") -> Triple(2, "India", null to "Drama")
            lower == "all indian" || lower == "indian" || lower.contains("indian drama") || lower.contains("indian series") || lower.contains("top indian") || lower == "trending in india" -> Triple(2, "India", null to null)
            lower.contains("bollywood") || lower.contains("hindi movies") || lower.contains("hindi blockbuster") || lower.contains("hindi romance") || lower.contains("in theatres") || lower.contains("theatres") || lower.contains("cinema") || lower.contains("romantic hits") -> Triple(1, "India", null to null)
            lower.contains("south") -> Triple(1, null, "Hindi dub" to null)
            lower.contains("k-drama") || lower.contains("kdrama") || lower.contains("korean") -> Triple(2, "Korea", null to null)
            lower.contains("pakistani") -> Triple(2, "Pakistan", null to null)
            lower.contains("turkish") -> Triple(2, "Turkey", null to null)
            lower.contains("c-drama") || lower.contains("cdrama") || lower.contains("chinese") -> Triple(2, "China", null to null)
            lower.contains("short") || lower.contains("mini tv") || lower.contains("mini series") || lower.contains("reel") -> Triple(7, null, null to null)
            lower.contains("classic toon") || lower.contains("kids") || lower.contains("princess") || lower.contains("family") || lower.contains("cartoon") -> Triple(1, null, null to "Family")
            lower.contains("trending movies") || lower.contains("top movies") || lower.contains("top rated") || lower.contains("all movies") || lower.contains("popular movies") || lower == "top 100" -> Triple(1, null, null to null)
            lower.contains("trending tv") || lower.contains("top series") || lower.contains("top show") || lower.contains("all dramas") || lower.contains("all series") || lower.contains("latest episodes") || lower.contains("popular series") || lower.contains("classic show") -> Triple(2, null, null to null)
            lower.contains("hollywood (hindi)") || lower.contains("hollywood in hindi") || (lower.contains("hollywood") && (lower.contains("hindi") || lower.contains("dub"))) -> Triple(1, "United States", "Hindi dub" to null)
            lower.contains("fresh drops") || lower.contains("just added") || lower.contains("new arrivals") -> Triple(1, null, null to null)
            lower.contains("hollywood") -> Triple(1, "United States", null to null)
            lower.contains("western") -> Triple(2, "United States", null to null)
            lower.contains("punjabi") -> Triple(1, null, "Punjabi dub" to null)
            lower.contains("bengali") -> Triple(1, null, "Bengali dub" to null)
            lower.contains("action") -> Triple(1, null, null to "Action")
            lower.contains("horror") -> Triple(1, null, null to "Horror")
            lower.contains("romance") -> Triple(1, null, null to "Romance")
            lower.contains("comedy") -> Triple(1, null, null to "Comedy")
            lower.contains("fantasy") -> Triple(1, null, null to "Fantasy")
            lower.contains("sci-fi") || lower.contains("scifi") -> Triple(1, null, null to "Sci-Fi")
            lower.contains("crime") -> Triple(2, null, null to "Crime")
            lower.contains("thriller") || lower.contains("mystery") -> Triple(1, null, null to "Thriller")
            lower.contains("anime") -> Triple(1006, "Japan", null to null)
            else -> null
        }
        if (quickFilter != null) {
            val (chId, country, classifyGenre) = quickFilter
            val sortParam = when {
                lower.contains("hollywood (hindi)") || lower.contains("hollywood in hindi") || (lower.contains("hollywood") && (lower.contains("hindi") || lower.contains("dub"))) -> "Hottest"
                lower.contains("cinema") || lower.contains("theatres") || lower.contains("latest") || lower.contains("new") || lower.contains("fresh drops") -> "Latest"
                else -> "ForYou"
            }
            val filtered = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                channelId = chId,
                page = page,
                perPage = 24,
                country = country,
                classify = classifyGenre.first,
                genre = classifyGenre.second,
                sort = sortParam
            ).getOrNull()
            if (filtered != null && filtered.first.isNotEmpty()) {
                return filtered
            }
        }

        // 4. Generic Home Shelf / Trending / Keyword Search fallback
        val (query, subjectType) = resolveMovieBoxSeeAllQuery(title)
        return if (query.isNullOrBlank()) {
            val raw = com.example.data.moviebox.MovieBoxClient.fetchTrending(page = (page - 1).coerceAtLeast(0))
                .getOrDefault(emptyList())
            val filtered = when (subjectType) {
                com.example.data.moviebox.MovieBoxSubjectType.MOVIE -> raw.filter { !it.isSeries }
                com.example.data.moviebox.MovieBoxSubjectType.SERIES -> raw.filter { it.isSeries }
                else -> raw
            }
            filtered to (raw.size >= 12)
        } else {
            val searched = com.example.data.moviebox.MovieBoxClient.search(
                keyword = query,
                subjectType = subjectType,
                page = page
            ).getOrDefault(emptyList())
            searched to (searched.size >= 12)
        }
    }

    private suspend fun fetchSeeAllPageInternal(
        title: String,
        isAnime: Boolean,
        rankingId: String?,
        staffId: String?,
        page: Int
    ): Pair<List<Anime>, Boolean> {
        val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(title)
        return when {
            !rankingId.isNullOrBlank() -> {
                val (resolvedTitle, subjects, hasMore) = com.example.data.moviebox.MovieBoxClient.fetchRankingListById(
                    rankingId = rankingId,
                    fallbackTitle = title,
                    page = page,
                    perPage = 24
                ).getOrDefault(Triple(title, emptyList<com.example.data.moviebox.MovieBoxSubject>(), false))
                if (page == 1 && resolvedTitle.isNotBlank() && (title.isBlank() || title.equals("Collection", ignoreCase = true))) {
                    _seeAllTitle.value = resolvedTitle
                }
                val effectiveTitle = resolvedTitle.ifBlank { title }
                val effectivePrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(effectiveTitle) ?: prefLang
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = effectivePrefLang)
                        .map { it.toAnime(shelfHint = effectiveTitle) }
                }
                mapped to hasMore
            }
            !staffId.isNullOrBlank() -> {
                val (staffSubjects, hasMore) = com.example.data.moviebox.MovieBoxClient.fetchStaffSubjects(
                    staffId = staffId,
                    page = page,
                    perPage = 24
                ).getOrDefault(emptyList<com.example.data.moviebox.MovieBoxSubject>() to false)
                val resolvedSubjects = if (staffSubjects.isNotEmpty()) {
                    staffSubjects
                } else if (page == 1 && title.isNotBlank()) {
                    com.example.data.moviebox.MovieBoxClient.search(
                        keyword = title,
                        subjectType = com.example.data.moviebox.MovieBoxSubjectType.ALL,
                        page = 1,
                        perPage = 24
                    ).getOrDefault(emptyList())
                } else emptyList()
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(resolvedSubjects, preferredLanguage = prefLang)
                        .map { it.toAnime(shelfHint = title) }
                }
                mapped to (hasMore && staffSubjects.isNotEmpty())
            }
            isAnime -> {
                val spec = resolveMovieBoxAnimeFilterParams(title)
                val (subjects, hasMore) = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = spec.channelId,
                    page = page,
                    perPage = 24,
                    country = spec.country,
                    classify = spec.classify,
                    genre = spec.genre,
                    sort = spec.sort
                ).getOrDefault(emptyList<com.example.data.moviebox.MovieBoxSubject>() to false)
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = prefLang)
                        .map { it.toAnime(shelfHint = title) }
                }
                mapped to hasMore
            }
            else -> {
                val (fetched, hasMore) = fetchSeeAllHomeSubjects(title = title, page = page)
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(fetched, preferredLanguage = prefLang)
                        .map { it.toAnime(shelfHint = title) }
                }
                mapped to hasMore
            }
        }
    }

    fun loadSeeAllNextPage() {
        val title = _seeAllTitle.value
        val isAnime = _isSeeAllAnime.value
        val rankingId = _seeAllRankingId.value
        val staffId = _seeAllStaffId.value
        if (_isSeeAllLoadingNextPage.value || _isSeeAllRefreshing.value || !_hasMoreSeeAll.value) return
        if (!isAnime && _seeAllItems.value.size >= 120) {
            _hasMoreSeeAll.value = false
            return
        }
        _isSeeAllLoadingNextPage.value = true
        _seeAllError.value = null
        seeAllJob = viewModelScope.launch {
            try {
                val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(title)
                val currentList = _seeAllItems.value
                var targetPage = _seeAllCurrentPage.value
                var mergedList = currentList
                var backendHasMore = true
                var lastRawNotEmpty = false
                var attempts = 0

                // Advance up to 3 pages if duplicate-dub collapsing produces zero net new unique titles
                while (attempts < 3 && backendHasMore && mergedList.size == currentList.size) {
                    attempts++
                    targetPage = (targetPage + 1).coerceAtLeast(1)
                    val (nextItems, pageHasMore) = fetchSeeAllPageInternal(
                        title = title,
                        isAnime = isAnime,
                        rankingId = rankingId,
                        staffId = staffId,
                        page = targetPage
                    )
                    backendHasMore = pageHasMore
                    lastRawNotEmpty = nextItems.isNotEmpty()
                    if (!lastRawNotEmpty) break
                    mergedList = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        items = mergedList + nextItems,
                        preferredLanguage = prefLang
                    )
                }

                val finalList = if (!isAnime && mergedList.size > 120) mergedList.take(120) else mergedList
                val addedNewItems = finalList.size > currentList.size
                if (finalList != currentList) {
                    _seeAllItems.value = finalList
                }
                _seeAllCurrentPage.value = targetPage
                val reachedHomeCap = !isAnime && finalList.size >= 120
                _hasMoreSeeAll.value = !reachedHomeCap && backendHasMore && lastRawNotEmpty && (addedNewItems || attempts < 3)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading next page for $title", e)
                _seeAllError.value = "Failed to load more titles. Check your connection."
            } finally {
                _isSeeAllLoadingNextPage.value = false
            }
        }
    }

    fun refreshSeeAllList() {
        val title = _seeAllTitle.value
        val isAnime = _isSeeAllAnime.value
        val rankingId = _seeAllRankingId.value
        val staffId = _seeAllStaffId.value
        seeAllJob?.cancel()
        _isSeeAllLoadingNextPage.value = false
        _isSeeAllRefreshing.value = true
        _seeAllError.value = null
        seeAllJob = viewModelScope.launch {
            try {
                val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(title)
                var (mappedRemote, remoteHasMore) = fetchSeeAllPageInternal(
                    title = title,
                    isAnime = isAnime,
                    rankingId = rankingId,
                    staffId = staffId,
                    page = 1
                )
                var loadedPage = 1

                // When heavy dub duplication collapses page 1 below 12 unique titles (e.g., actor filmography),
                // pre-pull page 2 once so the initial grid opens well-populated instead of half-empty.
                if (mappedRemote.size < 12 && remoteHasMore) {
                    val (page2Items, page2HasMore) = fetchSeeAllPageInternal(
                        title = title,
                        isAnime = isAnime,
                        rankingId = rankingId,
                        staffId = staffId,
                        page = 2
                    )
                    if (page2Items.isNotEmpty()) {
                        mappedRemote = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = mappedRemote + page2Items,
                            preferredLanguage = prefLang
                        )
                        loadedPage = 2
                    }
                    remoteHasMore = page2HasMore
                }

                val refreshedItems: List<Anime>
                val computedHasMore: Boolean
                when {
                    !rankingId.isNullOrBlank() || !staffId.isNullOrBlank() -> {
                        refreshedItems = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = mappedRemote,
                            preferredLanguage = prefLang
                        )
                        computedHasMore = remoteHasMore && refreshedItems.isNotEmpty()
                    }
                    isAnime -> {
                        val existing = _animeCategories.value[title].orEmpty()
                        refreshedItems = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = existing + mappedRemote,
                            preferredLanguage = prefLang
                        )
                        computedHasMore = remoteHasMore && refreshedItems.isNotEmpty()
                    }
                    else -> {
                        val isOttScreen = isOfficialMovieBoxOttPlatform(title) || isMappedCustomOttPlatform(title)
                        val existingShelf = if (isOttScreen) emptyList() else _homeCategories.value[title].orEmpty()
                        refreshedItems = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = existingShelf + mappedRemote,
                            preferredLanguage = prefLang
                        )
                        computedHasMore = remoteHasMore && refreshedItems.isNotEmpty()
                    }
                }

                if (refreshedItems.isNotEmpty()) {
                    val finalList = if (!isAnime && refreshedItems.size > 120) refreshedItems.take(120) else refreshedItems
                    _seeAllItems.value = finalList
                    _seeAllCurrentPage.value = loadedPage
                    _hasMoreSeeAll.value = computedHasMore && (isAnime || finalList.size < 120)
                } else {
                    _hasMoreSeeAll.value = false
                    if (_seeAllItems.value.isEmpty()) {
                        _seeAllError.value = "No titles available for ${_seeAllTitle.value} right now. Tap Retry to refresh."
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error refreshing see all list for $title", e)
                if (_seeAllItems.value.isEmpty()) {
                    _seeAllError.value = "Unable to load '$title'. Check your internet connection and try again."
                }
            } finally {
                _isSeeAllRefreshing.value = false
            }
        }
    }

    fun retrySeeAll() {
        refreshSeeAllList()
    }

    private fun isOfficialMovieBoxOttPlatform(title: String): Boolean {
        val t = title.lowercase().trim()
        return t.contains("netflix") || t.contains("prime") || t.contains("disney") ||
            t.contains("hotstar") || t.contains("zee") || t.contains("apple") ||
            t.contains("hoichoi") || t.contains("hulu") || t.contains("viu") || t.contains("showmax")
    }

    private fun isMappedCustomOttPlatform(title: String): Boolean {
        val t = title.lowercase().trim()
        return t.contains("crunchyroll") || t.contains("sony") || t.contains("mx") ||
            t.contains("minitv") || t.contains("jiocinema")
    }

    fun loadSearchDiscoveryData(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            try {
                initialCacheHydrationJob?.join()
                if (!forceRefresh && _everyoneSearchTerms.value.isNotEmpty() && homeHydratedFreshFromDisk) {
                    return@launch
                }
                val terms = com.example.data.moviebox.MovieBoxClient.fetchEveryoneSearch().getOrDefault(emptyList())
                if (terms.isNotEmpty()) {
                    _everyoneSearchTerms.value = terms
                    homeContentCache.updateHomeExtras(everyoneSearchTerms = terms)
                }
            } catch (_: Exception) {
                // Silent graceful fallback to defaults
            }
        }
    }

    // =========================================================================
    // HOME CATEGORY TAB BAR (Trending | Movie | TV | ShortTV | Kids | Indian | Hindi | Tamil | Telugu)
    // Rich Curated Hub per Tab + MovieBox-Style Language Filter Catalogs (Hindi / Tamil / Telugu)
    // =========================================================================

    fun selectHomeCategory(tab: com.example.data.moviebox.HomeCategoryTab) {
        _selectedHomeCategory.value = tab
        if (tab == com.example.data.moviebox.HomeCategoryTab.ALL) return

        val existing = _homeCategoryFeeds.value[tab]
        val hubKey = "home_${tab.name}"
        val lastSavedMs = categoryHubTimestamps[hubKey] ?: 0L
        val isFresh = lastSavedMs > 0L &&
            (System.currentTimeMillis() - lastSavedMs) in 0 until com.example.data.local.HomeContentCache.CACHE_FRESHNESS_DURATION_MS
        if (existing != null && (existing.shelves.isNotEmpty() || existing.items.isNotEmpty()) && existing.currentPage >= 1 && isFresh) {
            return
        }

        // Instant zero-latency pre-seed from already loaded India Home shelves (hub tabs only)
        if (!tab.isLanguageCatalogTab) {
            val preseeded = findPreseededHomeItems(tab)
            if (preseeded.isNotEmpty() && existing == null) {
                val seedShelves = linkedMapOf<String, List<Anime>>()
                if (tab.homeShelfMatch != null) {
                    seedShelves[tab.homeShelfMatch] = preseeded
                }
                updateHomeCategoryFeed(tab) {
                    it.copy(
                        heroItems = if (tab.hasHeroBanner) preseeded.take(6) else emptyList(),
                        shelves = seedShelves,
                        items = preseeded,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            }
        }
        fetchHomeCategoryPage(tab, page = 1, replace = false)
    }

    fun updateLanguageCatalogFilter(
        tab: com.example.data.moviebox.HomeCategoryTab,
        newFilter: com.example.data.moviebox.LanguageCatalogFilter
    ) {
        if (!tab.isLanguageCatalogTab) return
        val normalized = if (!tab.supportsAnimeSubTab && newFilter.mediaType == "Anime") {
            newFilter.copy(mediaType = "Movie")
        } else {
            newFilter
        }
        updateHomeCategoryFeed(tab) {
            it.copy(
                languageFilter = normalized,
                items = emptyList(),
                currentPage = 0,
                hasMore = true,
                isLoading = true,
                isLoadingMore = false,
                errorMessage = null
            )
        }
        fetchHomeCategoryPage(tab, page = 1, replace = true, forceReload = true)
    }

    fun selectShortTvQuickSort(sortLabel: String) {
        val tab = com.example.data.moviebox.HomeCategoryTab.SHORT_TV
        val normalized = when (sortLabel) {
            "Latest", "Hottest", "All" -> sortLabel
            else -> "All"
        }
        updateHomeCategoryFeed(tab) {
            it.copy(shortTvSort = normalized, isLoadingMore = true, errorMessage = null)
        }
        val apiSort = when (normalized) {
            "Latest" -> "Latest"
            "Hottest" -> "Hottest"
            else -> "ForYou"
        }
        viewModelScope.launch {
            try {
                val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = 7,
                    page = 1,
                    perPage = 24,
                    sort = apiSort
                )
                val (subjects, hasMore) = res.getOrDefault(emptyList<com.example.data.moviebox.MovieBoxSubject>() to false)
                val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(subjects).map { it.toAnime(shelfHint = "ShortTV") }
                }
                updateHomeCategoryFeed(tab) { state ->
                    state.copy(
                        heroItems = if (mapped.isNotEmpty()) mapped.take(8) else state.heroItems,
                        items = mapped.ifEmpty { state.items },
                        currentPage = 1,
                        hasMore = hasMore && mapped.isNotEmpty(),
                        isLoading = false,
                        isLoadingMore = false
                    )
                }
            } catch (_: Exception) {
                updateHomeCategoryFeed(tab) { it.copy(isLoading = false, isLoadingMore = false) }
            }
        }
    }

    fun loadMoreHomeCategory() {
        val tab = _selectedHomeCategory.value
        if (tab == com.example.data.moviebox.HomeCategoryTab.ALL) return
        val current = _homeCategoryFeeds.value[tab] ?: return
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        fetchHomeCategoryPage(tab, page = (current.currentPage + 1).coerceAtLeast(1), replace = false)
    }

    fun loadMoreShortTvReels() {
        val tab = com.example.data.moviebox.HomeCategoryTab.SHORT_TV
        val current = _homeCategoryFeeds.value[tab] ?: com.example.data.moviebox.CategoryFeedState()
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val nextPage = if (current.items.isEmpty()) 1 else (current.currentPage + 1).coerceAtLeast(1)
        fetchHomeCategoryPage(tab, page = nextPage, replace = false)
    }

    fun refreshActiveHomeCategory() {
        val tab = _selectedHomeCategory.value
        if (tab == com.example.data.moviebox.HomeCategoryTab.ALL) {
            refreshHomeScreenData()
            return
        }
        fetchHomeCategoryPage(tab, page = 1, replace = true, forceReload = true)
    }

    private fun findPreseededHomeItems(tab: com.example.data.moviebox.HomeCategoryTab): List<Anime> {
        val cats = _homeCategories.value
        val matchKey = tab.homeShelfMatch
        if (!matchKey.isNullOrBlank()) {
            val direct = cats.entries.firstOrNull { it.key.contains(matchKey, ignoreCase = true) }?.value.orEmpty()
            if (direct.isNotEmpty()) return direct
        }
        return when (tab) {
            com.example.data.moviebox.HomeCategoryTab.MOVIES -> _popularMovies.value
            com.example.data.moviebox.HomeCategoryTab.SERIES -> _popularTvShows.value
            com.example.data.moviebox.HomeCategoryTab.INDIAN -> cats.entries.firstOrNull {
                it.key.contains("Indian", ignoreCase = true) || it.key.contains("Bollywood", ignoreCase = true)
            }?.value.orEmpty()
            else -> emptyList()
        }
    }

    private fun updateHomeCategoryFeed(
        tab: com.example.data.moviebox.HomeCategoryTab,
        transform: (com.example.data.moviebox.CategoryFeedState) -> com.example.data.moviebox.CategoryFeedState
    ) {
        val currentMap = _homeCategoryFeeds.value.toMutableMap()
        val existing = currentMap[tab] ?: com.example.data.moviebox.CategoryFeedState()
        currentMap[tab] = transform(existing)
        _homeCategoryFeeds.value = currentMap
    }

    private fun fetchHomeCategoryPage(
        tab: com.example.data.moviebox.HomeCategoryTab,
        page: Int,
        replace: Boolean,
        forceReload: Boolean = false
    ) {
        if (tab == com.example.data.moviebox.HomeCategoryTab.ALL) return
        val current = _homeCategoryFeeds.value[tab] ?: com.example.data.moviebox.CategoryFeedState()
        if (!forceReload && page == 1 && current.isLoading) return
        if (!forceReload && page > 1 && current.isLoadingMore) return

        updateHomeCategoryFeed(tab) {
            if (page == 1) {
                it.copy(isLoading = (it.items.isEmpty() && it.shelves.isEmpty()) || replace, errorMessage = null)
            } else {
                it.copy(isLoadingMore = true, errorMessage = null)
            }
        }

        viewModelScope.launch {
            try {
                // =============================================================
                // A. LANGUAGE FILTER CATALOG TABS (Hindi / Tamil / Telugu)
                // Direct filterable 3-column catalog — no hero banner
                // =============================================================
                if (tab.isLanguageCatalogTab) {
                    val activeFilter = (_homeCategoryFeeds.value[tab] ?: com.example.data.moviebox.CategoryFeedState()).languageFilter
                    val targetChannel = when (activeFilter.mediaType) {
                        "TV/Series" -> 2
                        "Anime" -> 1006
                        else -> 1
                    }
                    val targetGenre = when {
                        !activeFilter.genre.isNullOrBlank() -> activeFilter.genre
                        activeFilter.mediaType == "Anime" -> "Animation"
                        else -> null
                    }
                    val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = targetChannel,
                        page = page,
                        perPage = 24,
                        country = activeFilter.country,
                        classify = tab.classify,
                        genre = targetGenre,
                        sort = "ForYou",
                        year = activeFilter.year
                    )
                    res.fold(
                        onSuccess = { (subjects, hasMore) ->
                            val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(tab.label)
                            val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = prefLang)
                                    .map { it.toAnime(shelfHint = tab.label) }
                            }
                            updateHomeCategoryFeed(tab) { state ->
                                // Guard against stale response if user switched filter mid-flight
                                if (state.languageFilter != activeFilter) return@updateHomeCategoryFeed state
                                val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                    items = if (page == 1 || replace) mapped else (state.items + mapped),
                                    preferredLanguage = prefLang
                                )
                                state.copy(
                                    heroItems = emptyList(),
                                    shelves = emptyMap(),
                                    items = merged,
                                    currentPage = page,
                                    hasMore = hasMore && mapped.isNotEmpty(),
                                    isLoading = false,
                                    isLoadingMore = false,
                                    errorMessage = if (merged.isEmpty()) "No ${tab.label} titles matched these filters." else null
                                )
                            }
                            if (page == 1 && activeFilter == com.example.data.moviebox.LanguageCatalogFilter()) {
                                val updatedState = _homeCategoryFeeds.value[tab]
                                if (updatedState != null && updatedState.items.isNotEmpty()) {
                                    val hubKey = "home_${tab.name}"
                                    val now = System.currentTimeMillis()
                                    categoryHubTimestamps[hubKey] = now
                                    homeContentCache.upsertCategoryHubToDisk(
                                        key = hubKey,
                                        entry = com.example.data.local.CategoryHubCachedEntry(
                                            items = updatedState.items.take(30),
                                            currentPage = 1,
                                            hasMore = updatedState.hasMore,
                                            timestamp = now
                                        )
                                    )
                                }
                            }
                        },
                        onFailure = {
                            updateHomeCategoryFeed(tab) { state ->
                                state.copy(
                                    isLoading = false,
                                    isLoadingMore = false,
                                    errorMessage = if (state.items.isEmpty()) "Unable to load ${tab.label} catalog. Tap Retry." else null
                                )
                            }
                        }
                    )
                    return@launch
                }

                // =============================================================
                // B. CURATED HUB TABS (Movie / TV / ShortTV / Kids / Indian)
                // =============================================================
                if (page == 1) {
                    // 1. Resolve official MovieBox Android Mobile BFF tabId (static for Movie=2/TV=5/ShortTV=7,
                    //    dynamic via `/subject-api/home-tab` for India-region tabs like "Indian"!)
                    val effectiveTabOpId = tab.tabOperatingId ?: when (tab) {
                        com.example.data.moviebox.HomeCategoryTab.INDIAN ->
                            com.example.data.moviebox.MovieBoxClient.resolveMobileTabId("Indian")
                        else -> null
                    }
                    val officialMobileDef = effectiveTabOpId?.let { opTabId ->
                        async { com.example.data.moviebox.MovieBoxClient.fetchMobileTabOperating(opTabId).getOrNull() }
                    }
                    val officialTabDef = effectiveTabOpId?.let { opTabId ->
                        async { com.example.data.moviebox.MovieBoxClient.fetchTabOperating(opTabId).getOrNull() }
                    }

                    val curatedShelfDefs = tab.curatedShelves.map { spec ->
                        spec to async {
                            com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                                channelId = spec.channelId,
                                page = 1,
                                perPage = 16,
                                country = spec.country,
                                classify = spec.classify,
                                genre = spec.genre,
                                sort = spec.sort
                            ).getOrNull()?.first.orEmpty()
                        }
                    }

                    val activeSort = if (tab == com.example.data.moviebox.HomeCategoryTab.SHORT_TV) {
                        when (current.shortTvSort) {
                            "Latest" -> "Latest"
                            "Hottest" -> "Hottest"
                            else -> "ForYou"
                        }
                    } else {
                        tab.sort
                    }

                    val baseGridDef = async {
                        com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                            channelId = tab.channelId,
                            page = 1,
                            perPage = 24,
                            country = tab.country,
                            classify = tab.classify,
                            genre = tab.genre,
                            sort = activeSort
                        )
                    }

                    val shelvesMap = linkedMapOf<String, List<Anime>>()
                    val heroPool = mutableListOf<Anime>()
                    val tabMultiRankings = mutableListOf<Pair<String, Map<String, List<Anime>>>>()

                    val preseeded = findPreseededHomeItems(tab)
                    if (preseeded.isNotEmpty() && tab.homeShelfMatch != null && tab != com.example.data.moviebox.HomeCategoryTab.INDIAN) {
                        heroPool.addAll(preseeded.take(6))
                    }

                    // Helper to keep Anime shelves inside the Anime Hub, while allowing Kids & Cartoons inside HomeCategoryTab.KIDS
                    fun isAnimationShelfTitle(title: String): Boolean {
                        val l = title.lowercase()
                        if (tab == com.example.data.moviebox.HomeCategoryTab.KIDS) {
                            return l == "japanese anime" || l.contains("donghua") || l.contains("isekai")
                        }
                        return l == "animation" || l.contains("anime") || l.contains("cartoon") || l.contains("kids") || l.contains("donghua")
                    }

                    // Helper to remove "Searching in platform" / "Searching on platform" card sections from Indian tab
                    fun isHiddenIndianPlatformSection(title: String): Boolean {
                        if (tab != com.example.data.moviebox.HomeCategoryTab.INDIAN) return false
                        val l = title.lowercase().trim()
                        return (l.contains("searching") && l.contains("platform")) ||
                            l.contains("searching in platform") ||
                            l.contains("searching on platform") ||
                            l == "searching platform"
                    }

                    // 1A. Official MovieBox Android Mobile BFF payload (exact banners + categories + rankings + stars + official shelves in exact MovieBox order!)
                    val officialMobile = officialMobileDef?.await()?.takeUnless {
                        tab == com.example.data.moviebox.HomeCategoryTab.INDIAN && it.isAfricaFallback
                    }
                    val officialData = if (officialMobile != null && (officialMobile.banners.isNotEmpty() || officialMobile.shelves.isNotEmpty())) {
                        Pair(officialMobile.banners, officialMobile.shelves)
                    } else {
                        officialTabDef?.await()
                    }

                    if (officialMobile != null && officialMobile.rankings.isNotEmpty()) {
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            officialMobile.rankings.forEach { ranking ->
                                if (!isHiddenIndianPlatformSection(ranking.title)) {
                                    val mappedTabs = LinkedHashMap<String, List<Anime>>()
                                    ranking.tabs.forEach { (tabName, subs) ->
                                        if (!isAnimationShelfTitle(tabName) && !isHiddenIndianPlatformSection(tabName)) {
                                            val cleanTab = rebrandSubTabTitle(tabName).ifBlank { tabName }
                                            val prefLang = detectExplicitLanguage(tabName)
                                            val items = deduplicateSubjectsByBaseTitle(subs, preferredLanguage = prefLang)
                                                .map { it.toAnime(shelfHint = cleanTab) }
                                            if (items.isNotEmpty()) mappedTabs[cleanTab] = items
                                        }
                                    }
                                    if (mappedTabs.isNotEmpty()) {
                                        tabMultiRankings.add(rebrandShelfTitle(ranking.title) to mappedTabs)
                                    }
                                }
                            }
                        }
                    }

                    var officialShelfCount = 0
                    if (officialData != null) {
                        val (bannerSubs, officialShelves) = officialData
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            if (bannerSubs.isNotEmpty()) {
                                heroPool.addAll(
                                    0,
                                    deduplicateSubjectsByBaseTitle(bannerSubs).map { it.toAnime(shelfHint = tab.label) }
                                )
                            }
                            officialShelves.forEach { shelf ->
                                val cleanTitle = rebrandShelfTitle(shelf.title).ifBlank { shelf.title }
                                if (!isAnimationShelfTitle(cleanTitle) &&
                                    !isAnimationShelfTitle(shelf.title) &&
                                    !isHiddenIndianPlatformSection(cleanTitle) &&
                                    !isHiddenIndianPlatformSection(shelf.title)
                                ) {
                                    val isDup = shelvesMap.keys.any { it.equals(cleanTitle, ignoreCase = true) }
                                    if (!isDup && shelf.items.size >= 3) {
                                        val prefLang = detectExplicitLanguage(shelf.title)
                                        val deduped = deduplicateSubjectsByBaseTitle(shelf.items, preferredLanguage = prefLang)
                                            .map { it.toAnime(shelfHint = cleanTitle) }
                                        if (deduped.size >= 3) {
                                            shelvesMap[cleanTitle] = deduped
                                            officialShelfCount++
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1B. For Indian tab: if live official MovieBox Indian shelves loaded (2+), preserve native layout with rebranded shelf names!
                    val skipSyntheticCurated = tab == com.example.data.moviebox.HomeCategoryTab.INDIAN && officialShelfCount >= 2
                    if (!skipSyntheticCurated) {
                        if (tab == com.example.data.moviebox.HomeCategoryTab.INDIAN && preseeded.size >= 3 &&
                            shelvesMap.keys.none { it.equals("Trending in India", ignoreCase = true) }
                        ) {
                            shelvesMap["Trending in India"] = preseeded
                        }
                        for ((spec, deferred) in curatedShelfDefs) {
                            val raw = deferred.await()
                            val cleaned = if (spec.excludeAnimation) {
                                raw.filterNot { sub ->
                                    sub.genres.any { it.equals("Animation", ignoreCase = true) || it.equals("Anime", ignoreCase = true) }
                                }
                            } else raw
                            if (cleaned.size >= 3) {
                                val isDup = shelvesMap.keys.any { it.equals(spec.title, ignoreCase = true) }
                                if (!isDup) {
                                    val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(spec.title)
                                    val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                        deduplicateSubjectsByBaseTitle(cleaned, preferredLanguage = prefLang)
                                            .map { it.toAnime(shelfHint = spec.title) }
                                    }
                                    if (mapped.size >= 3) {
                                        shelvesMap[spec.title] = mapped
                                        if (tab.hasHeroBanner && heroPool.size < 8) {
                                            heroPool.addAll(mapped.take(3))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val gridRes = baseGridDef.await()
                    val (gridSubjects, hasMore) = gridRes.getOrDefault(emptyList<com.example.data.moviebox.MovieBoxSubject>() to false)
                    val tabPrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(tab.label)
                    val mappedGrid = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(gridSubjects, preferredLanguage = tabPrefLang)
                            .map { it.toAnime(shelfHint = tab.label) }
                    }
                    val mergedGrid = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        items = mappedGrid + preseeded + shelvesMap.values.flatten().take(24),
                        preferredLanguage = tabPrefLang
                    )
                    val finalHero = if (tab.hasHeroBanner) {
                        com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = heroPool + mergedGrid.take(6),
                            preferredLanguage = tabPrefLang
                        ).take(if (tab == com.example.data.moviebox.HomeCategoryTab.SHORT_TV) 8 else 6)
                    } else {
                        emptyList()
                    }

                    updateHomeCategoryFeed(tab) { state ->
                        val keepDeepItems = !replace && state.currentPage > 1 && state.items.size > mergedGrid.size
                        val finalGrid = if (keepDeepItems) {
                            com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = mergedGrid + state.items,
                                preferredLanguage = tabPrefLang
                            )
                        } else {
                            mergedGrid
                        }
                        state.copy(
                            heroItems = finalHero,
                            shelves = shelvesMap,
                            items = finalGrid,
                            currentPage = if (keepDeepItems) state.currentPage else 1,
                            hasMore = if (keepDeepItems) state.hasMore else (hasMore && mappedGrid.isNotEmpty()),
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = if (finalGrid.isEmpty() && shelvesMap.isEmpty()) "No ${tab.label} titles available right now." else null,
                            officialFilterChips = officialMobile?.filterChips.orEmpty(),
                            multiTabRankings = tabMultiRankings,
                            customStars = officialMobile?.customStars.orEmpty(),
                            collectionShelves = officialMobile?.collectionShelves.orEmpty()
                                .map { shelf ->
                                    shelf.copy(
                                        title = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(shelf.title)
                                            .ifBlank { shelf.title }
                                    )
                                }
                                .filterNot { isHiddenIndianPlatformSection(it.title) }
                        )
                    }
                    val savedState = _homeCategoryFeeds.value[tab]
                    if (savedState != null && (savedState.shelves.isNotEmpty() || savedState.items.isNotEmpty())) {
                        val hubKey = "home_${tab.name}"
                        val now = System.currentTimeMillis()
                        categoryHubTimestamps[hubKey] = now
                        homeContentCache.upsertCategoryHubToDisk(
                            key = hubKey,
                            entry = com.example.data.local.CategoryHubCachedEntry(
                                heroItems = savedState.heroItems,
                                shelves = savedState.shelves,
                                items = savedState.items.take(30),
                                currentPage = 1,
                                hasMore = savedState.hasMore,
                                officialFilterChips = savedState.officialFilterChips,
                                multiTabRankings = savedState.multiTabRankings.map { (t, tabs) ->
                                    com.example.data.local.RankedShelfCacheEntry(title = t, tabs = tabs)
                                },
                                customStars = savedState.customStars,
                                collectionShelves = savedState.collectionShelves,
                                timestamp = now
                            )
                        )
                    }
                } else {
                    val activeSort = if (tab == com.example.data.moviebox.HomeCategoryTab.SHORT_TV) {
                        when (current.shortTvSort) {
                            "Latest" -> "Latest"
                            "Hottest" -> "Hottest"
                            else -> "ForYou"
                        }
                    } else {
                        tab.sort
                    }
                    val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = tab.channelId,
                        page = page,
                        perPage = 24,
                        country = tab.country,
                        classify = tab.classify,
                        genre = tab.genre,
                        sort = activeSort
                    )
                    res.fold(
                        onSuccess = { (subjects, hasMore) ->
                            val tabPrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(tab.label)
                            val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = tabPrefLang)
                                    .map { it.toAnime(shelfHint = tab.label) }
                            }
                            updateHomeCategoryFeed(tab) { state ->
                                val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                    items = state.items + mapped,
                                    preferredLanguage = tabPrefLang
                                )
                                state.copy(
                                    items = merged,
                                    currentPage = page,
                                    hasMore = hasMore && mapped.isNotEmpty(),
                                    isLoading = false,
                                    isLoadingMore = false
                                )
                            }
                        },
                        onFailure = {
                            updateHomeCategoryFeed(tab) { state ->
                                state.copy(isLoading = false, isLoadingMore = false)
                            }
                        }
                    )
                }
            } catch (e: Exception) {
                updateHomeCategoryFeed(tab) { state ->
                    state.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = if (state.items.isEmpty() && state.shelves.isEmpty()) "Unable to load ${tab.label}. Tap Retry." else null
                    )
                }
            }
        }
    }

    // =========================================================================
    // 100% MOVIEBOX ANIME TAB (ZERO GITHUB JSON / ZERO DEAD CLOUDFLARE WORKER)
    // =========================================================================

    fun selectAnimeFilter(tab: com.example.data.moviebox.AnimeFilterTab) {
        _selectedAnimeFilter.value = tab
        if (tab == com.example.data.moviebox.AnimeFilterTab.ALL) return

        val existing = _animeFilterFeeds.value[tab]
        val hubKey = "anime_${tab.name}"
        val lastSavedMs = categoryHubTimestamps[hubKey] ?: 0L
        val isFresh = lastSavedMs > 0L &&
            (System.currentTimeMillis() - lastSavedMs) in 0 until com.example.data.local.HomeContentCache.CACHE_FRESHNESS_DURATION_MS
        if (existing != null && (existing.items.isNotEmpty() || existing.shelves.isNotEmpty()) && existing.currentPage >= 1 && isFresh) {
            return
        }

        val preseeded = tab.shelfKey?.let { _animeCategories.value[it] }.orEmpty()
        if (preseeded.isNotEmpty() && existing == null) {
            updateAnimeFilterFeed(tab) {
                it.copy(items = preseeded, currentPage = 1, isLoading = false, errorMessage = null)
            }
        }
        fetchAnimeFilterPage(tab, page = 1, replace = false)
    }

    fun loadMoreAnimeFilter() {
        val tab = _selectedAnimeFilter.value
        if (tab == com.example.data.moviebox.AnimeFilterTab.ALL) {
            loadMoreAllAnimeGrid()
            return
        }
        val current = _animeFilterFeeds.value[tab] ?: return
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        fetchAnimeFilterPage(tab, page = (current.currentPage + 1).coerceAtLeast(1), replace = false)
    }

    fun loadMoreAllAnimeGrid() {
        if (_isLoadingMoreAnimeGrid.value || !animeAllGridHasMore) return
        if (_allAnimationAnime.value.size >= 150) {
            animeAllGridHasMore = false
            return
        }
        _isLoadingMoreAnimeGrid.value = true
        viewModelScope.launch {
            try {
                val nextPage = animeAllGridPage + 1
                val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = 1006,
                    page = nextPage,
                    perPage = 24,
                    country = "Japan",
                    sort = "ForYou"
                )
                res.onSuccess { (subjects, hasMore) ->
                    val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(subjects).map { it.toAnime(shelfHint = "Anime") }
                    }
                    if (mapped.isNotEmpty()) {
                        val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = _allAnimationAnime.value + mapped
                        )
                        val addedNew = merged.size > _allAnimationAnime.value.size
                        _allAnimationAnime.value = merged
                        animeAllGridPage = nextPage
                        animeAllGridHasMore = hasMore && (addedNew || nextPage <= 4)
                    } else {
                        animeAllGridHasMore = false
                    }
                }.onFailure {
                    animeAllGridHasMore = false
                }
            } catch (_: Exception) {
                // Keep existing items smoothly
            } finally {
                _isLoadingMoreAnimeGrid.value = false
            }
        }
    }

    private fun updateAnimeFilterFeed(
        tab: com.example.data.moviebox.AnimeFilterTab,
        transform: (com.example.data.moviebox.CategoryFeedState) -> com.example.data.moviebox.CategoryFeedState
    ) {
        val currentMap = _animeFilterFeeds.value.toMutableMap()
        val existing = currentMap[tab] ?: com.example.data.moviebox.CategoryFeedState()
        currentMap[tab] = transform(existing)
        _animeFilterFeeds.value = currentMap
    }

    private fun fetchAnimeFilterPage(
        tab: com.example.data.moviebox.AnimeFilterTab,
        page: Int,
        replace: Boolean
    ) {
        if (tab == com.example.data.moviebox.AnimeFilterTab.ALL) return
        val current = _animeFilterFeeds.value[tab] ?: com.example.data.moviebox.CategoryFeedState()
        if (page == 1 && current.isLoading) return
        if (page > 1 && current.isLoadingMore) return

        updateAnimeFilterFeed(tab) {
            if (page == 1) {
                it.copy(isLoading = it.items.isEmpty() || replace, errorMessage = null)
            } else {
                it.copy(isLoadingMore = true, errorMessage = null)
            }
        }

        viewModelScope.launch {
            try {
                // On page 1, load official MovieBox Mobile BFF tabOperatingId (e.g., Kids & Cartoons tabId=23) + curated shelves in parallel
                val officialAnimeTabDef = if (page == 1 && tab.tabOperatingId != null) {
                    async { com.example.data.moviebox.MovieBoxClient.fetchMobileTabOperating(tab.tabOperatingId).getOrNull() }
                } else {
                    null
                }

                val shelvesDef = if (page == 1 && tab.curatedShelves.isNotEmpty()) {
                    tab.curatedShelves.map { spec ->
                        spec.title to async {
                            com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                                channelId = spec.channelId,
                                page = 1,
                                perPage = 16,
                                country = spec.country,
                                classify = spec.classify,
                                genre = spec.genre,
                                sort = spec.sort
                            ).getOrNull()?.first.orEmpty()
                        }
                    }
                } else {
                    emptyList()
                }

                val res = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = tab.channelId,
                    page = page,
                    perPage = 24,
                    country = tab.country,
                    classify = tab.classify,
                    genre = tab.genre,
                    sort = tab.sort
                )

                val officialTab = officialAnimeTabDef?.await()
                val animeTabPrefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(tab.label)
                val officialHero = if (officialTab != null && officialTab.banners.isNotEmpty()) {
                    with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(officialTab.banners, preferredLanguage = animeTabPrefLang)
                            .map { it.toAnime(shelfHint = tab.label) }
                    }
                } else {
                    emptyList()
                }

                val resolvedShelves = if (officialTab != null || shelvesDef.isNotEmpty()) {
                    val map = LinkedHashMap<String, List<Anime>>()
                    // 1. Official MovieBox Mobile BFF shelves first (e.g., Kids tabId=23: Top Kids Picks, Disney, Princess, Classic Cartoons)
                    if (officialTab != null) {
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            officialTab.shelves.forEach { shelf ->
                                val cleanTitle = rebrandShelfTitle(shelf.title).ifBlank { shelf.title }
                                val prefLang = detectExplicitLanguage(shelf.title) ?: animeTabPrefLang
                                val mappedShelf = deduplicateSubjectsByBaseTitle(shelf.items, preferredLanguage = prefLang)
                                    .map { it.toAnime(shelfHint = cleanTitle) }
                                if (mappedShelf.size >= 3 && !map.containsKey(cleanTitle)) {
                                    map[cleanTitle] = mappedShelf
                                }
                            }
                        }
                    }
                    // 2. Curated supplemental shelves
                    shelvesDef.forEach { (shelfTitle, def) ->
                        val subs = def.await()
                        val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(shelfTitle) ?: animeTabPrefLang
                        val mappedShelf = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            deduplicateSubjectsByBaseTitle(subs, preferredLanguage = prefLang)
                                .map { it.toAnime(shelfHint = shelfTitle) }
                        }
                        if (mappedShelf.size >= 3 && !map.containsKey(shelfTitle)) {
                            map[shelfTitle] = mappedShelf
                        }
                    }
                    map
                } else {
                    null
                }

                res.fold(
                    onSuccess = { (subjects, hasMore) ->
                        val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            deduplicateSubjectsByBaseTitle(subjects, preferredLanguage = animeTabPrefLang)
                                .map { it.toAnime(shelfHint = tab.label) }
                        }
                        updateAnimeFilterFeed(tab) { state ->
                            val seed = if (replace) tab.shelfKey?.let { _animeCategories.value[it] }.orEmpty() else state.items
                            val shelfFallback = resolvedShelves?.values?.flatten().orEmpty()
                            val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = seed + mapped + if (mapped.isEmpty()) shelfFallback else emptyList(),
                                preferredLanguage = animeTabPrefLang
                            )
                            state.copy(
                                heroItems = if (officialHero.isNotEmpty()) officialHero else state.heroItems,
                                shelves = resolvedShelves ?: state.shelves,
                                items = merged,
                                currentPage = page,
                                hasMore = hasMore && mapped.isNotEmpty(),
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = if (merged.isEmpty() && (resolvedShelves ?: state.shelves).isEmpty()) "No ${tab.label} titles available." else null,
                                collectionShelves = officialTab?.collectionShelves?.map { shelf ->
                                    shelf.copy(
                                        title = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(shelf.title)
                                            .ifBlank { shelf.title }
                                    )
                                } ?: state.collectionShelves
                            )
                        }
                        if (page == 1) {
                            val savedState = _animeFilterFeeds.value[tab]
                            if (savedState != null && (savedState.items.isNotEmpty() || savedState.shelves.isNotEmpty())) {
                                val hubKey = "anime_${tab.name}"
                                val now = System.currentTimeMillis()
                                categoryHubTimestamps[hubKey] = now
                                homeContentCache.upsertCategoryHubToDisk(
                                    key = hubKey,
                                    entry = com.example.data.local.CategoryHubCachedEntry(
                                        heroItems = savedState.heroItems,
                                        shelves = savedState.shelves,
                                        items = savedState.items.take(30),
                                        currentPage = 1,
                                        hasMore = savedState.hasMore,
                                        collectionShelves = savedState.collectionShelves,
                                        timestamp = now
                                    )
                                )
                            }
                        }
                    },
                    onFailure = { err ->
                        updateAnimeFilterFeed(tab) { state ->
                            val finalShelves = resolvedShelves ?: state.shelves
                            state.copy(
                                shelves = finalShelves,
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = if (state.items.isEmpty() && finalShelves.isEmpty()) (err.message ?: "Unable to load ${tab.label}.") else null
                            )
                        }
                    }
                )
            } catch (e: Exception) {
                updateAnimeFilterFeed(tab) { state ->
                    state.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = if (state.items.isEmpty() && state.shelves.isEmpty()) "Unable to load ${tab.label}. Tap Retry." else null
                    )
                }
            }
        }
    }

    fun retryHome() {
        if (_selectedHomeCategory.value == com.example.data.moviebox.HomeCategoryTab.ALL) {
            loadHomeScreenData(forceRefresh = true)
        } else {
            refreshActiveHomeCategory()
        }
    }

    fun retryAnime() {
        val activeTab = _selectedAnimeFilter.value
        if (activeTab == com.example.data.moviebox.AnimeFilterTab.ALL) {
            loadAnimeCatalogData(forceRefresh = true)
        } else {
            fetchAnimeFilterPage(activeTab, page = 1, replace = true)
        }
    }

    fun loadAnimeCatalogData(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            animeCacheHydrationJob?.join()
            val hasValidCache = _trendingAnime.value.isNotEmpty() || _animeCategories.value.isNotEmpty()
            if (!hasValidCache) {
                _isLoadingAnime.value = true
            } else {
                _isLoadingAnime.value = false
                if (!forceRefresh && animeHydratedFreshFromDisk) {
                    return@launch
                }
            }
            _animeError.value = null
            try {
                if (isOffline.value && hasValidCache) {
                    _isLoadingAnime.value = false
                    return@launch
                }

                // 1. Official MovieBox Android Mobile BFF Anime tab (tabId=8: Banner_anime + Anime Rankings + official shelves)
                val mobileAnimeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchMobileTabOperating(8).getOrNull()
                }
                // 2. Parallel Animation Hub catalogs: Japanese Anime, Latest, Animated Movies, Donghua, Kids & Hindi Cartoons
                val topJapanDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1006, page = 1, perPage = 24, country = "Japan", sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }
                val latestDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1006, page = 1, perPage = 20, country = "Japan", sort = "Latest"
                    ).getOrNull()?.first.orEmpty()
                }
                val animatedMoviesDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1, page = 1, perPage = 18, genre = "Animation", sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }
                val donghuaDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1006, page = 1, perPage = 18, country = "China", sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }
                val hindiAnimeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1006, page = 1, perPage = 18, classify = "Hindi dub", sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }

                val mapAnime: (List<com.example.data.moviebox.MovieBoxSubject>, String) -> List<Anime> = { list, hint ->
                    with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        val prefLang = detectExplicitLanguage(hint)
                        deduplicateSubjectsByBaseTitle(list, preferredLanguage = prefLang)
                            .map { it.toAnime(shelfHint = hint) }
                    }
                }

                val mobileAnime = mobileAnimeDef.await()
                val topJapan = mapAnime(topJapanDef.await(), "Popular in Japan")
                val latest = mapAnime(latestDef.await(), "New Episodes")
                val animatedMovies = mapAnime(animatedMoviesDef.await(), "Animated Movies")
                val donghua = mapAnime(donghuaDef.await(), "Chinese Animation")
                val hindiAnime = mapAnime(hindiAnimeDef.await(), "Hindi Dubbed Anime")

                val shelves = linkedMapOf<String, List<Anime>>()
                val heroList = mutableListOf<Anime>()
                val rankingMap = linkedMapOf<String, List<Anime>>()

                if (mobileAnime != null) {
                    if (mobileAnime.banners.isNotEmpty()) {
                        heroList.addAll(mapAnime(mobileAnime.banners, "Anime"))
                    }
                    // Official Anime Rankings multi-tab with MaQi sub-tab names
                    mobileAnime.rankings.firstOrNull()?.tabs?.forEach { (tabName, subs) ->
                        val cleanTab = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandSubTabTitle(tabName).ifBlank { tabName }
                        val mapped = mapAnime(subs, cleanTab)
                        if (mapped.isNotEmpty()) {
                            rankingMap[cleanTab] = mapped
                        }
                    }
                    // Official tabId=8 shelves with rebranded MaQi titles
                    mobileAnime.shelves.forEach { shelf ->
                        val cleanTitle = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(shelf.title)
                            .ifBlank { shelf.title }
                        val mapped = mapAnime(shelf.items, cleanTitle)
                        if (mapped.size >= 3 && !shelves.containsKey(cleanTitle)) {
                            shelves[cleanTitle] = mapped
                        }
                    }
                }

                // Fallback / supplement if Mobile BFF returned sparse shelves
                if (shelves.isEmpty()) {
                    if (topJapan.isNotEmpty()) shelves["Popular in Japan"] = topJapan
                    if (latest.isNotEmpty()) shelves["New Episodes"] = latest
                } else if (!shelves.keys.any { it.contains("Episodes", ignoreCase = true) || it.contains("Latest", ignoreCase = true) } && latest.isNotEmpty()) {
                    shelves["New Episodes"] = latest
                }

                // Unified Animation Hub shelves: Animated Movies, Hindi Dubbed Anime, Donghua
                if (animatedMovies.size >= 3) {
                    shelves["Animated Movies"] = animatedMovies
                }
                if (hindiAnime.size >= 3) {
                    shelves["Hindi Dubbed Anime"] = hindiAnime
                }
                if (donghua.size >= 3) {
                    shelves["Chinese Animation"] = donghua
                }

                val finalHero = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    heroList + rankingMap.values.firstOrNull().orEmpty().take(6) + topJapan.take(6)
                ).take(8)
                val primaryTrending = rankingMap.values.firstOrNull().orEmpty()
                    .ifEmpty { shelves.values.firstOrNull().orEmpty() }
                    .ifEmpty { topJapan }
                val allPool = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    topJapan + animatedMovies + donghua + latest + shelves.values.flatten()
                )

                if (allPool.isNotEmpty() || shelves.isNotEmpty()) {
                    val mappedCollections = mobileAnime?.collectionShelves.orEmpty().map { shelf ->
                        shelf.copy(
                            title = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(shelf.title)
                                .ifBlank { shelf.title }
                        )
                    }
                    val mergeAllAnime = if (!forceRefresh && animeAllGridPage > 1 && _allAnimationAnime.value.size > allPool.size) {
                        com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                            items = allPool + _allAnimationAnime.value
                        )
                    } else {
                        animeAllGridPage = 1
                        allPool
                    }
                    val mappedFilterChips = mobileAnime?.filterChips.orEmpty()
                    _animeHeroItems.value = finalHero
                    _tabbedAnimeRankings.value = rankingMap
                    _animeCollectionShelves.value = mappedCollections
                    _animeFilterChips.value = mappedFilterChips
                    _trendingAnime.value = primaryTrending
                    _popularAnime.value = latest.ifEmpty { allPool.drop(6).take(24) }
                    _featuredAnime.value = finalHero.firstOrNull() ?: primaryTrending.firstOrNull()
                    _animeCategories.value = shelves
                    _allAnimationAnime.value = mergeAllAnime
                    animeAllGridHasMore = true
                    _animeError.value = null
                    animeHydratedFreshFromDisk = true

                    homeContentCache.saveAnimeToDisk(
                        com.example.data.local.AnimeCachedData(
                            heroItems = finalHero,
                            tabbedRankings = rankingMap,
                            collectionShelves = mappedCollections,
                            categories = shelves,
                            trendingAnime = primaryTrending,
                            popularAnime = _popularAnime.value,
                            allAnimation = mergeAllAnime.take(60),
                            filterChips = mappedFilterChips,
                            cacheVersion = 2,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                } else if (_trendingAnime.value.isEmpty()) {
                    _animeError.value = "Unable to load Anime catalog. Check your connection and tap Retry."
                }
                _tmdbAnimeList.value = emptyList()
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading MovieBox anime catalog", e)
                if (_trendingAnime.value.isEmpty() && _animeCategories.value.isEmpty()) {
                    _animeError.value = "Unable to load Anime catalog. Tap to retry."
                }
            } finally {
                _isLoadingAnime.value = false
            }
        }
    }

    fun refreshAnimeScreenData() {
        val activeTab = _selectedAnimeFilter.value
        if (activeTab != com.example.data.moviebox.AnimeFilterTab.ALL) {
            fetchAnimeFilterPage(activeTab, page = 1, replace = true)
            return
        }
        if (_isRefreshingAnime.value) return
        _isRefreshingAnime.value = true
        _animeError.value = null
        viewModelScope.launch {
            try {
                com.example.data.moviebox.MovieBoxClient.ensureGuestSession(forceRefresh = true)
                loadAnimeCatalogData(forceRefresh = true)
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error refreshing anime catalog", e)
            } finally {
                _isRefreshingAnime.value = false
            }
        }
    }

    fun retrySearch() {
        viewModelScope.launch {
            performSearch(_searchQuery.value, _selectedGenre.value, _selectedContentType.value)
        }
    }

    fun retryDetails(id: Int) {
        loadAnimeDetails(id)
    }

    init {
        // Initialize MovieBox engine & subject persistence before any catalog or search calls
        com.example.data.moviebox.MovieBoxClient.init(application.applicationContext)
        com.example.data.moviebox.MovieBoxCatalogBridge.init(application.applicationContext)

        // Step 1: Immediate local persistent cache hydration (0ms instant startup)
        initialCacheHydrationJob = hydrateFromLocalCache()

        monitorNetworkStatus()
        loadHomeScreenData()
        loadAnimeCatalogData()
        loadSearchDiscoveryData()
        cleanupSeededContinueWatching()
        setupSearchDebounce()
        setupAnimeSearchDebounce()

        // Handle offline cached search load automatically on signal loss
        viewModelScope.launch {
            isOffline.collect { offline ->
                if (offline) {
                    if (_searchResults.value.isEmpty() && _trendingHome.value.isNotEmpty()) {
                        _searchResults.value = _trendingHome.value
                    }
                }
            }
        }
    }

    /**
     * Instantly hydrates Home, Anime, and Category Hubs from persistent MovieBox GZIP disk cache
     * in independent parallel coroutines on Dispatchers.IO so cold start renders instantly without
     * Anime waiting for Home or vice versa. Heavy base-title dedup runs only on live network fetches.
     */
    private fun hydrateFromLocalCache(): kotlinx.coroutines.Job {
        val homeJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val cachedHome = homeContentCache.loadFromDisk()
                val filteredHomeCategories = cachedHome?.homeCategories?.filterKeys { key ->
                    !key.contains("Nollywood", ignoreCase = true) && !key.contains("Bet+", ignoreCase = true)
                }.orEmpty()
                val isMovieBoxCache = cachedHome != null && (
                    cachedHome.trendingHome.any { com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) } ||
                    cachedHome.heroItems.any { com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) } ||
                    filteredHomeCategories.values.any { list -> list.any { com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) } }
                )
                if (isMovieBoxCache && cachedHome != null) {
                    with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        registerAllFromCached(cachedHome.trendingHome)
                        registerAllFromCached(cachedHome.popularMovies)
                        registerAllFromCached(cachedHome.popularTvShows)
                        registerAllFromCached(cachedHome.heroItems)
                        registerAllFromCached(cachedHome.mostTrendingGrid)
                        filteredHomeCategories.values.forEach { registerAllFromCached(it) }
                        cachedHome.tabbedMovieShelves.values.forEach { registerAllFromCached(it) }
                        cachedHome.tabbedSeriesShelves.values.forEach { registerAllFromCached(it) }
                    }

                    val rebuiltSections = filteredHomeCategories.keys.mapIndexed { idx, title ->
                        com.example.data.api.DynamicHomeSection(
                            id = "mb_cached_$idx",
                            title = title,
                            endpoint = "moviebox://cached/$idx",
                            badge = if (title.contains("Top 10", ignoreCase = true)) "TOP 10" else null,
                            show_crown = title.contains("Top 10", ignoreCase = true) || title.contains("Popular", ignoreCase = true),
                            card_type = if (title.contains("short", ignoreCase = true)) "REEL" else "STANDARD",
                            enabled = true,
                            tab_name = title.split(" ").take(2).joinToString(" ").take(14),
                            show_in_tabs = true
                        )
                    }
                    val cleanTrendingHome = cachedHome.trendingHome.distinctBy { it.id }
                    val cleanPopularMovies = cachedHome.popularMovies.distinctBy { it.id }
                    val cleanHeroHome = cachedHome.heroItems.distinctBy { it.id }
                    val cleanHomeCategories = filteredHomeCategories.mapValues { (_, list) ->
                        list.distinctBy { it.id }
                    }
                    val cachedTv = cachedHome.popularTvShows
                        .ifEmpty { cleanTrendingHome.filter { !it.isMovie } }
                        .distinctBy { it.id }

                    _trendingHome.value = cleanTrendingHome
                    _popularMovies.value = cleanPopularMovies
                    _popularTvShows.value = cachedTv
                    _homeCategories.value = cleanHomeCategories
                    _homeSections.value = rebuiltSections
                    if (cleanHeroHome.isNotEmpty()) {
                        _heroItems.value = cleanHeroHome
                    }
                    if (cachedHome.collectionShelves.isNotEmpty()) {
                        _homeCollectionShelves.value = cachedHome.collectionShelves
                    }
                    if (cachedHome.rankingCharts.isNotEmpty()) {
                        _indiaRankingCharts.value = cachedHome.rankingCharts.map { it.id to it.name }
                    }
                    if (cachedHome.stars.isNotEmpty()) {
                        _indianStars.value = cachedHome.stars
                    }
                    if (cachedHome.mostTrendingGrid.isNotEmpty()) {
                        _mostTrendingGridItems.value = cachedHome.mostTrendingGrid.distinctBy { it.id }
                    }
                    if (cachedHome.everyoneSearchTerms.isNotEmpty()) {
                        _everyoneSearchTerms.value = cachedHome.everyoneSearchTerms
                    }
                    seedHomeInteractiveShelves(
                        feed = com.example.data.moviebox.MovieBoxHomeFeedData(
                            heroItems = cleanHeroHome,
                            trendingHome = cleanTrendingHome,
                            popularMovies = cleanPopularMovies,
                            popularTvShows = cachedTv,
                            sections = rebuiltSections,
                            categories = cleanHomeCategories,
                            seedIndiaSubjects = emptyList()
                        ),
                        fromCache = true
                    )
                    if (cachedHome.tabbedMovieShelves.isNotEmpty()) {
                        _tabbedMovieShelves.value = cachedHome.tabbedMovieShelves.mapValues { (_, list) ->
                            list.distinctBy { it.id }
                        }
                    }
                    if (cachedHome.tabbedSeriesShelves.isNotEmpty()) {
                        _tabbedSeriesShelves.value = cachedHome.tabbedSeriesShelves.mapValues { (_, list) ->
                            list.distinctBy { it.id }
                        }
                    }
                    homeHydratedFreshFromDisk = homeContentCache.isHomeCacheFresh(cachedHome)
                    _isLoadingHome.value = false
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error hydrating Home from local cache", e)
            }
        }

        // Hydrate Anime Tab snapshot independently so Anime renders instantly without waiting for Home
        animeCacheHydrationJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val cachedAnime = homeContentCache.loadAnimeFromDisk()
                if (cachedAnime != null && (cachedAnime.trendingAnime.isNotEmpty() || cachedAnime.categories.isNotEmpty())) {
                    with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        registerAllFromCached(cachedAnime.heroItems)
                        registerAllFromCached(cachedAnime.trendingAnime)
                        registerAllFromCached(cachedAnime.popularAnime)
                        registerAllFromCached(cachedAnime.allAnimation)
                        cachedAnime.tabbedRankings.values.forEach { registerAllFromCached(it) }
                        cachedAnime.categories.values.forEach { registerAllFromCached(it) }
                    }
                    val cleanAnimeHero = cachedAnime.heroItems.distinctBy { it.id }
                    val cleanAnimeTrending = cachedAnime.trendingAnime.distinctBy { it.id }
                    val cleanAnimePopular = cachedAnime.popularAnime.distinctBy { it.id }
                    val cleanAnimeAll = cachedAnime.allAnimation.distinctBy { it.id }
                    _animeHeroItems.value = cleanAnimeHero
                    _tabbedAnimeRankings.value = cachedAnime.tabbedRankings.mapValues { (_, list) ->
                        list.distinctBy { it.id }
                    }
                    _animeCollectionShelves.value = cachedAnime.collectionShelves
                    _animeFilterChips.value = cachedAnime.filterChips
                    _trendingAnime.value = cleanAnimeTrending
                    _popularAnime.value = cleanAnimePopular
                    _featuredAnime.value = cleanAnimeHero.firstOrNull() ?: cleanAnimeTrending.firstOrNull()
                    _animeCategories.value = cachedAnime.categories.mapValues { (_, list) ->
                        list.distinctBy { it.id }
                    }
                    _allAnimationAnime.value = cleanAnimeAll
                    animeAllGridHasMore = true
                    animeHydratedFreshFromDisk = homeContentCache.isAnimeCacheFresh(cachedAnime) && cachedAnime.cacheVersion >= 2
                    _isLoadingAnime.value = false
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error hydrating Anime from local cache", e)
            }
        }

        // Hydrate Category Hub tabs in parallel (Movie, TV, ShortTV, Indian, Hindi, Tamil, Telugu, Anime sub-tabs)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cachedHubs = homeContentCache.loadCategoryHubsFromDisk()
                if (cachedHubs.isNotEmpty()) {
                    val homeHubs = _homeCategoryFeeds.value.toMutableMap()
                    val animeHubs = _animeFilterFeeds.value.toMutableMap()
                    cachedHubs.forEach { (key, entry) ->
                        categoryHubTimestamps[key] = entry.timestamp
                        with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            registerAllFromCached(entry.heroItems)
                            registerAllFromCached(entry.items)
                            entry.shelves.values.forEach { registerAllFromCached(it) }
                            entry.multiTabRankings.forEach { r -> r.tabs.values.forEach { registerAllFromCached(it) } }
                        }
                        val state = com.example.data.moviebox.CategoryFeedState(
                            heroItems = entry.heroItems.distinctBy { it.id },
                            shelves = entry.shelves.mapValues { (_, sList) -> sList.distinctBy { it.id } },
                            items = entry.items.distinctBy { it.id },
                            currentPage = entry.currentPage.coerceAtLeast(1),
                            hasMore = entry.hasMore,
                            isLoading = false,
                            officialFilterChips = entry.officialFilterChips,
                            multiTabRankings = entry.multiTabRankings.map { r ->
                                r.title to r.tabs.mapValues { (_, tabList) -> tabList.distinctBy { it.id } }
                            },
                            customStars = entry.customStars,
                            collectionShelves = entry.collectionShelves
                        )
                        if (key.startsWith("home_")) {
                            val tabName = key.removePrefix("home_")
                            com.example.data.moviebox.HomeCategoryTab.entries.firstOrNull { it.name == tabName }?.let { tab ->
                                homeHubs.putIfAbsent(tab, state)
                            }
                        } else if (key.startsWith("anime_")) {
                            val tabName = key.removePrefix("anime_")
                            com.example.data.moviebox.AnimeFilterTab.entries.firstOrNull { it.name == tabName }?.let { tab ->
                                animeHubs.putIfAbsent(tab, state)
                            }
                        }
                    }
                    if (homeHubs.isNotEmpty()) _homeCategoryFeeds.value = homeHubs
                    if (animeHubs.isNotEmpty()) _animeFilterFeeds.value = animeHubs
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error hydrating category hubs from local cache", e)
            }
        }

        return homeJob
    }

    private var networkConnectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun monitorNetworkStatus() {
        val connectivityManager = getApplication<Application>().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        networkConnectivityManager = connectivityManager

        // Initial check
        val activeNetwork = connectivityManager.activeNetwork
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
        val isConnected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        _isOffline.value = !isConnected
        networkMonitorRegisteredAtMs = System.currentTimeMillis()

        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = _isOffline.value
                    _isOffline.value = false
                    val elapsedSinceRegister = System.currentTimeMillis() - networkMonitorRegisteredAtMs
                    // Ignore Android's immediate initial callback on launch to avoid double-fetching Home!
                    if (!wasOffline && elapsedSinceRegister < 4_000L && _trendingHome.value.isNotEmpty()) {
                        return
                    }
                    viewModelScope.launch {
                        if (wasOffline && _searchQuery.value.isNotEmpty()) {
                            performSearch(_searchQuery.value, _selectedGenre.value)
                        } else if (wasOffline && _trendingHome.value.isEmpty()) {
                            loadHomeScreenData(forceRefresh = true)
                        } else if (_trendingHome.value.isEmpty()) {
                            loadHomeScreenData(forceRefresh = false)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    val activeNet = connectivityManager.activeNetwork
                    val caps = connectivityManager.getNetworkCapabilities(activeNet)
                    val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                    _isOffline.value = !hasInternet
                }
            }
            networkCallback?.let { prev ->
                runCatching { connectivityManager.unregisterNetworkCallback(prev) }
            }
            networkCallback = callback
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (e: Exception) {
            android.util.Log.e("AnimeViewModel", "Error registering network observer", e)
        }
    }

    private var immediateSearchJob: kotlinx.coroutines.Job? = null
    @Volatile private var lastImmediateSearchKey: Triple<String, String?, String>? = null
    @Volatile private var lastImmediateSearchTimeMs: Long = 0L

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun setupSearchDebounce() {
        // 1. Genre browse & submitted search pipeline
        viewModelScope.launch {
            combine(_searchQuery, _selectedGenre, _selectedContentType) { query, genre, contentType ->
                Triple(query, genre, contentType)
            }
            .debounce { (query, genre, _) ->
                if (query.isBlank() && genre.isNullOrBlank()) 0L else 300L
            }
            .distinctUntilChanged()
            .collectLatest { (query, genre, contentType) ->
                if (query.isBlank() || _isSearchSubmitted.value) {
                    val key = Triple(query.trim(), genre, contentType)
                    val recentlyTriggered = key == lastImmediateSearchKey &&
                        (System.currentTimeMillis() - lastImmediateSearchTimeMs) < 2_000L
                    if (!recentlyTriggered) {
                        immediateSearchJob?.cancel()
                        performSearch(query, genre, contentType)
                    }
                }
            }
        }

        // 2. Fast live autocomplete suggestions pipeline while typing
        viewModelScope.launch {
            _searchQuery
                .debounce { q -> if (q.isBlank()) 0L else 150L }
                .distinctUntilChanged()
                .collectLatest { rawQuery ->
                    val q = rawQuery.trim()
                    if (q.isEmpty()) {
                        _searchSuggestions.value = emptyList()
                        return@collectLatest
                    }
                    // Instant 0ms local prefix/title suggestions while live API fetches
                    val localSuggestions = buildLocalSearchSuggestions(q)
                    if (localSuggestions.isNotEmpty()) {
                        _searchSuggestions.value = localSuggestions
                    }
                    if (q.length >= 2 && !isOffline.value) {
                        val remote = com.example.data.moviebox.MovieBoxClient.fetchSearchSuggestions(q)
                        if (remote.isNotEmpty()) {
                            _searchSuggestions.value = mergeSearchSuggestions(remote, localSuggestions)
                        } else if (localSuggestions.isEmpty()) {
                            _searchSuggestions.value = emptyList()
                        }
                    }
                }
        }
    }

    private val offlinePopularTitles: List<String> by lazy {
        runCatching {
            getApplication<Application>().assets.open("popular_titles.txt")
                .bufferedReader()
                .useLines { seq ->
                    seq.map { it.trim() }.filter { it.isNotBlank() }.distinct().toList()
                }
        }.getOrDefault(emptyList())
    }

    private fun buildLocalSearchSuggestions(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val pool = LinkedHashSet<String>()
        searchHistory.value.forEach { if (it.isNotBlank()) pool.add(it.trim()) }
        _everyoneSearchTerms.value.forEach { if (it.isNotBlank()) pool.add(it.trim()) }
        _trendingHome.value.forEach { pool.add(it.displayTitle) }
        _trendingAnime.value.forEach { pool.add(it.displayTitle) }
        _popularMovies.value.forEach { pool.add(it.displayTitle) }
        _popularTvShows.value.forEach { pool.add(it.displayTitle) }
        _allAnimationAnime.value.forEach { pool.add(it.displayTitle) }
        _homeCategories.value.values.forEach { list -> list.forEach { pool.add(it.displayTitle) } }
        _animeCategories.value.values.forEach { list -> list.forEach { pool.add(it.displayTitle) } }
        pool.addAll(offlinePopularTitles)

        val startsWith = mutableListOf<String>()
        val contains = mutableListOf<String>()
        val seenKeys = HashSet<String>()
        for (raw in pool) {
            val clean = raw.replace(Regex("""\s*\[[^\]]+\]"""), "").trim()
            if (clean.isBlank()) continue
            val lower = clean.lowercase()
            val key = lower.replace(Regex("[^a-z0-9]+"), " ").trim()
            if (key.isBlank() || !seenKeys.add(key)) continue
            when {
                lower.startsWith(q) -> startsWith.add(clean)
                lower.contains(q) -> contains.add(clean)
            }
        }
        return (startsWith + contains).take(8)
    }

    private fun mergeSearchSuggestions(remote: List<String>, local: List<String>): List<String> {
        val seen = HashSet<String>()
        val merged = mutableListOf<String>()
        for (item in remote + local) {
            val trimmed = item.trim()
            val key = trimmed.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
            if (trimmed.isNotBlank() && key.isNotBlank() && seen.add(key)) {
                merged.add(trimmed)
            }
            if (merged.size >= 10) break
        }
        return merged
    }

    fun triggerImmediateSearch(overrideQuery: String? = null) {
        if (overrideQuery != null) {
            _searchQuery.value = overrideQuery
        }
        _isSearchSubmitted.value = true
        val query = _searchQuery.value.trim()
        if (query.isNotEmpty()) {
            addSearchQuery(query)
        }
        lastImmediateSearchKey = Triple(query, _selectedGenre.value, _selectedContentType.value)
        lastImmediateSearchTimeMs = System.currentTimeMillis()
        immediateSearchJob?.cancel()
        immediateSearchJob = viewModelScope.launch {
            performSearch(_searchQuery.value, _selectedGenre.value, _selectedContentType.value)
        }
    }

    private suspend fun performSearch(query: String, genre: String?, contentType: String = "All") {
        val effectiveGenre = if (query.isBlank()) genre?.takeIf { it.isNotBlank() } ?: "Action" else genre
        if (query.isBlank() && effectiveGenre.isNullOrBlank()) {
            _searchResults.value = if (isOffline.value) _trendingHome.value else emptyList()
            _isLoadingSearch.value = false
            _searchError.value = null
            return
        }
        _isLoadingSearch.value = true
        _searchError.value = null

        val subjectType = when (contentType.lowercase()) {
            "movies", "movie" -> com.example.data.moviebox.MovieBoxSubjectType.MOVIE
            "tv shows", "web series", "series", "tv" -> com.example.data.moviebox.MovieBoxSubjectType.SERIES
            else -> com.example.data.moviebox.MovieBoxSubjectType.ALL
        }

        // Browsing by genre chip on Search Screen (100% MovieBox filtered catalog + fallback search)
        if (query.isBlank() && !effectiveGenre.isNullOrBlank()) {
            val activeGenre = effectiveGenre
            try {
                val cachedGenreItems = genreWebseriesCache[activeGenre]
                if (!cachedGenreItems.isNullOrEmpty() &&
                    cachedGenreItems.all { com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) }
                ) {
                    _searchResults.value = cachedGenreItems
                    _isLoadingSearch.value = false
                    return
                }

                val localMatches = _homeCategories.value.entries
                    .filter { (shelfTitle, _) -> shelfTitle.contains(activeGenre, ignoreCase = true) }
                    .flatMap { it.value } +
                    _homeCategories.value.values.flatten().filter { item ->
                        item.genres?.any { it.contains(activeGenre, ignoreCase = true) } == true
                    }

                val channelId = when {
                    activeGenre.equals("Animation", ignoreCase = true) -> 1006
                    subjectType == com.example.data.moviebox.MovieBoxSubjectType.MOVIE -> 1
                    else -> 2
                }
                val catalogSubjects = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = channelId,
                    page = 1,
                    perPage = 24,
                    genre = if (channelId == 1006) null else activeGenre,
                    sort = "ForYou"
                ).getOrNull()?.first.orEmpty()

                val remoteGenre = if (catalogSubjects.isNotEmpty()) {
                    catalogSubjects
                } else {
                    com.example.data.moviebox.MovieBoxClient.search(
                        keyword = activeGenre,
                        subjectType = subjectType,
                        page = 1
                    ).getOrDefault(emptyList())
                }
                val mappedRemote = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                    deduplicateSubjectsByBaseTitle(remoteGenre).map { it.toAnime(shelfHint = activeGenre) }
                }

                val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    mappedRemote + localMatches
                )
                if (merged.isNotEmpty()) {
                    genreWebseriesCache[activeGenre] = merged
                    _searchResults.value = merged
                } else {
                    _searchResults.value = _trendingHome.value
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error searching MovieBox genre $activeGenre", e)
                _searchResults.value = _trendingHome.value
            } finally {
                _isLoadingSearch.value = false
            }
            return
        }

        try {
            // 100% MovieBox Search (Zero TMDB calls)
            val explicitQueryLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(query)
            if (isOffline.value) {
                val localPool = (_trendingHome.value + _homeCategories.value.values.flatten()).distinctBy { it.id }
                _searchResults.value = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    items = localPool.filter { item ->
                        item.displayTitle.contains(query, ignoreCase = true) ||
                            item.genres?.any { it.contains(query, ignoreCase = true) } == true
                    },
                    preferredLanguage = explicitQueryLang
                )
            } else {
                val result = com.example.data.moviebox.MovieBoxClient.search(
                    keyword = query,
                    subjectType = subjectType,
                    page = 1
                )
                result.fold(
                    onSuccess = { subjects ->
                        val visible = subjects.filterNot { sub ->
                            val typeKey = if (sub.isSeries) "tv" else "movie"
                            com.example.data.ops.AppOpsManager.isContentHidden(sub.subjectId, typeKey)
                        }
                        val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            deduplicateSubjectsByBaseTitle(visible, preferredLanguage = explicitQueryLang)
                                .map { it.toAnime(shelfHint = query) }
                        }
                        _searchResults.value = mapped
                        _searchError.value = null
                        com.example.data.ops.AppOpsManager.logSearchEvent(
                            query = query,
                            resultCount = mapped.size,
                            category = contentType
                        )
                    },
                    onFailure = { err ->
                        Loge("AnimeViewModel", "Error searching MovieBox for '$query'", err)
                        _searchResults.value = emptyList()
                        _searchError.value = "Failed to search for '$query'. Check your connection."
                    }
                )
            }
        } catch (e: Exception) {
            Loge("AnimeViewModel", "Error searching MovieBox", e)
            _searchError.value = "Failed to search for '$query'. Check your connection."
        } finally {
            _isLoadingSearch.value = false
        }
    }

    fun loadHomeScreenData(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            initialCacheHydrationJob?.join()

            val hasValidMovieBoxHome = _trendingHome.value.any {
                com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id)
            } && _homeCategories.value.isNotEmpty()

            if (!hasValidMovieBoxHome) {
                _isLoadingHome.value = true
            } else {
                _isLoadingHome.value = false
                if (!forceRefresh && homeHydratedFreshFromDisk) {
                    return@launch
                }
            }

            _homeError.value = null

            try {
                if (isOffline.value) {
                    _isLoadingHome.value = false
                    return@launch
                }

                // Fetch Official MovieBox Android Mobile BFF (tabId=0), H5 India BFF, Pakistani/Turkish Dramas, Hollywood Hindi & Fresh Drops in parallel
                val mobileHomeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchMobileTabOperating(0).getOrNull()
                }
                val h5HomeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchHomeCatalog()
                }
                val pakistaniDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 2,
                        page = 1,
                        perPage = 18,
                        country = "Pakistan",
                        sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }
                val hollywoodHindiDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1,
                        page = 1,
                        perPage = 14,
                        country = "United States",
                        classify = "Hindi dub",
                        sort = "Hottest"
                    ).getOrNull()?.first.orEmpty()
                }
                val freshDropsDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1,
                        page = 1,
                        perPage = 15,
                        sort = "Latest"
                    ).getOrNull()?.first.orEmpty()
                }
                val rankingIndexDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchRankingListIndex().getOrDefault(emptyList())
                }

                val mobileHome = mobileHomeDef.await()
                val h5Result = h5HomeDef.await()
                val pakistaniItems = pakistaniDef.await()
                val hollywoodHindiItems = hollywoodHindiDef.await()
                val freshDropsItems = freshDropsDef.await()
                val rankingCharts = rankingIndexDef.await()
                if (rankingCharts.isNotEmpty()) {
                    _indiaRankingCharts.value = rankingCharts
                }

                val useOfficialMobile = mobileHome != null &&
                    !mobileHome.isAfricaFallback &&
                    (mobileHome.banners.isNotEmpty() || mobileHome.shelves.isNotEmpty())

                val pakistaniShelf = if (pakistaniItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_pakistani_dramas",
                        title = "Pakistani Shows",
                        type = "SUBJECTS_MOVIE",
                        items = pakistaniItems
                    )
                } else null
                val hollywoodHindiShelfObj = if (hollywoodHindiItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_hollywood_hindi",
                        title = "Hollywood (Hindi)",
                        type = "SUBJECTS_MOVIE",
                        items = hollywoodHindiItems
                    )
                } else null
                val freshDropsShelfObj = if (freshDropsItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_fresh_drops",
                        title = "New Arrivals",
                        type = "SUBJECTS_MOVIE",
                        items = freshDropsItems
                    )
                } else null

                if (useOfficialMobile && mobileHome != null) {
                    val h5Pair = h5Result.getOrNull()
                    val h5Trending = h5Pair?.second.orEmpty()
                    val combinedShelves = buildList {
                        if (mobileHome.banners.isNotEmpty()) {
                            add(
                                com.example.data.moviebox.MovieBoxShelf(
                                    id = "mobile_banner_0",
                                    title = "IN Banner",
                                    type = "BANNER",
                                    items = mobileHome.banners
                                )
                            )
                        }
                        addAll(mobileHome.shelves)
                        if (pakistaniShelf != null) add(pakistaniShelf)
                        if (hollywoodHindiShelfObj != null) add(hollywoodHindiShelfObj)
                        if (freshDropsShelfObj != null) add(freshDropsShelfObj)
                    }
                    val feed = com.example.data.moviebox.MovieBoxCatalogBridge.buildHomeFeed(
                        shelves = combinedShelves,
                        trending = h5Trending
                    )
                    applyHomeFeedState(feed, mobileHome)
                } else {
                    h5Result.fold(
                        onSuccess = { (shelves, mbTrending) ->
                            val enrichedShelves = buildList {
                                addAll(shelves)
                                if (pakistaniShelf != null) add(pakistaniShelf)
                                if (hollywoodHindiShelfObj != null) add(hollywoodHindiShelfObj)
                                if (freshDropsShelfObj != null) add(freshDropsShelfObj)
                            }
                            val feed = com.example.data.moviebox.MovieBoxCatalogBridge.buildHomeFeed(
                                shelves = enrichedShelves,
                                trending = mbTrending
                            )
                            applyHomeFeedState(feed, null)
                        },
                        onFailure = { err ->
                            Loge("AnimeViewModel", "Error fetching MovieBox home catalog", err)
                            if (_trendingHome.value.isEmpty() && _homeCategories.value.isEmpty()) {
                                _homeError.value = err.message ?: "Unable to load catalog. Tap to retry."
                            }
                        }
                    )
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading home screen data", e)
                if (_trendingHome.value.isEmpty() && _homeCategories.value.isEmpty()) {
                    _homeError.value = "Network error: Unable to load movies and shows. Tap to retry."
                }
            } finally {
                _isLoadingHome.value = false
            }
        }
    }

    private suspend fun applyHomeFeedState(
        feed: com.example.data.moviebox.MovieBoxHomeFeedData,
        mobileHome: com.example.data.moviebox.MobileTabOperatingData?
    ) {
        _heroItems.value = feed.heroItems
        _trendingHome.value = feed.trendingHome
        _popularMovies.value = feed.popularMovies
        _popularTvShows.value = feed.popularTvShows
        _homeSections.value = feed.sections
        _homeCategories.value = feed.categories
        _homeError.value = null
        seedHomeInteractiveShelves(feed)

        // Overlay official MovieBox Android Mobile BFF multi-tab rankings & Indian Stars when on India IP!
        if (mobileHome != null && !mobileHome.isAfricaFallback) {
            with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                mobileHome.rankings.forEach { ranking ->
                    val lower = ranking.title.lowercase()
                    val mappedTabs = LinkedHashMap<String, List<Anime>>()
                    ranking.tabs.forEach { (tabName, subs) ->
                        val cleanTab = rebrandSubTabTitle(tabName).ifBlank { tabName }
                        val prefLang = detectExplicitLanguage(cleanTab) ?: detectExplicitLanguage(tabName)
                        val items = deduplicateSubjectsByBaseTitle(subs, preferredLanguage = prefLang)
                            .map { it.toAnime(shelfHint = cleanTab) }
                        if (items.isNotEmpty()) mappedTabs[cleanTab] = items
                    }
                    if (mappedTabs.isNotEmpty()) {
                        when {
                            lower.contains("movie") -> {
                                val hwHindi = feed.categories.entries.firstOrNull {
                                    it.key.equals("Hollywood (Hindi)", ignoreCase = true) ||
                                        it.key.equals("Hollywood in Hindi", ignoreCase = true)
                                }?.value
                                if (!hwHindi.isNullOrEmpty() && mappedTabs.keys.none { it.contains("hollywood", ignoreCase = true) && (it.contains("dub", ignoreCase = true) || it.contains("hindi", ignoreCase = true)) }) {
                                    mappedTabs["Hindi Dub"] = hwHindi
                                }
                                // Preserve any richer sub-tabs already loaded by the user in this session
                                _tabbedMovieShelves.value.forEach { (k, existingList) ->
                                    if (existingList.size > mappedTabs[k].orEmpty().size) {
                                        mappedTabs[k] = existingList
                                    }
                                }
                                _tabbedMovieShelves.value = mappedTabs
                            }
                            lower.contains("series") || lower.contains("tv") -> {
                                _tabbedSeriesShelves.value.forEach { (k, existingList) ->
                                    if (existingList.size > mappedTabs[k].orEmpty().size) {
                                        mappedTabs[k] = existingList
                                    }
                                }
                                _tabbedSeriesShelves.value = mappedTabs
                            }
                        }
                    }
                }
            }
            if (mobileHome.customStars.isNotEmpty()) {
                _indianStars.value = mobileHome.customStars
            }
            _homeCollectionShelves.value = mobileHome.collectionShelves.map { shelf ->
                shelf.copy(
                    title = com.example.data.moviebox.MovieBoxCatalogBridge.rebrandShelfTitle(shelf.title)
                        .ifBlank { shelf.title }
                )
            }
        } else if (_homeCollectionShelves.value.isEmpty()) {
            _homeCollectionShelves.value = emptyList()
        }

        if (feed.trendingHome.isNotEmpty() || feed.categories.isNotEmpty() || feed.heroItems.isNotEmpty()) {
            homeHydratedFreshFromDisk = true
            homeContentCache.saveToDisk(
                com.example.data.local.HomeCachedData(
                    trendingHome = feed.trendingHome,
                    popularMovies = feed.popularMovies,
                    homeCategories = feed.categories,
                    heroItems = feed.heroItems,
                    popularTvShows = feed.popularTvShows,
                    tabbedMovieShelves = _tabbedMovieShelves.value,
                    tabbedSeriesShelves = _tabbedSeriesShelves.value,
                    collectionShelves = _homeCollectionShelves.value,
                    rankingCharts = _indiaRankingCharts.value.map {
                        com.example.data.local.ChartEntryCache(id = it.first, name = it.second)
                    },
                    stars = _indianStars.value,
                    mostTrendingGrid = _mostTrendingGridItems.value.take(60),
                    everyoneSearchTerms = _everyoneSearchTerms.value,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun refreshHomeScreenData() {
        if (_isRefreshingHome.value) return
        _isRefreshingHome.value = true
        _homeError.value = null
        viewModelScope.launch {
            try {
                android.util.Log.d("AnimeViewModel", "Manual pull-to-refresh triggered on HomeScreen: fetching fresh MovieBox catalog")
                com.example.data.moviebox.MovieBoxClient.ensureGuestSession(forceRefresh = true)
                val mobileHomeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchMobileTabOperating(0).getOrNull()
                }
                val h5HomeDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchHomeCatalog()
                }
                val pakistaniDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 2,
                        page = 1,
                        perPage = 18,
                        country = "Pakistan",
                        sort = "ForYou"
                    ).getOrNull()?.first.orEmpty()
                }
                val hollywoodHindiDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1,
                        page = 1,
                        perPage = 14,
                        country = "United States",
                        classify = "Hindi dub",
                        sort = "Hottest"
                    ).getOrNull()?.first.orEmpty()
                }
                val freshDropsDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                        channelId = 1,
                        page = 1,
                        perPage = 15,
                        sort = "Latest"
                    ).getOrNull()?.first.orEmpty()
                }
                val rankingIndexDef = async {
                    com.example.data.moviebox.MovieBoxClient.fetchRankingListIndex().getOrDefault(emptyList())
                }
                val mobileHome = mobileHomeDef.await()
                val h5Result = h5HomeDef.await()
                val pakistaniItems = pakistaniDef.await()
                val hollywoodHindiItems = hollywoodHindiDef.await()
                val freshDropsItems = freshDropsDef.await()
                val rankingCharts = rankingIndexDef.await()
                if (rankingCharts.isNotEmpty()) {
                    _indiaRankingCharts.value = rankingCharts
                }
                genreWebseriesCache.clear()

                val useOfficialMobile = mobileHome != null &&
                    !mobileHome.isAfricaFallback &&
                    (mobileHome.banners.isNotEmpty() || mobileHome.shelves.isNotEmpty())

                val pakistaniShelf = if (pakistaniItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_pakistani_dramas",
                        title = "Pakistani Shows",
                        type = "SUBJECTS_MOVIE",
                        items = pakistaniItems
                    )
                } else null
                val hollywoodHindiShelfObj = if (hollywoodHindiItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_hollywood_hindi",
                        title = "Hollywood (Hindi)",
                        type = "SUBJECTS_MOVIE",
                        items = hollywoodHindiItems
                    )
                } else null
                val freshDropsShelfObj = if (freshDropsItems.size >= 3) {
                    com.example.data.moviebox.MovieBoxShelf(
                        id = "mb_fresh_drops",
                        title = "New Arrivals",
                        type = "SUBJECTS_MOVIE",
                        items = freshDropsItems
                    )
                } else null

                if (useOfficialMobile && mobileHome != null) {
                    val h5Pair = h5Result.getOrNull()
                    val combinedShelves = buildList {
                        if (mobileHome.banners.isNotEmpty()) {
                            add(
                                com.example.data.moviebox.MovieBoxShelf(
                                    id = "mobile_banner_0",
                                    title = "IN Banner",
                                    type = "BANNER",
                                    items = mobileHome.banners
                                )
                            )
                        }
                        addAll(mobileHome.shelves)
                        if (pakistaniShelf != null) add(pakistaniShelf)
                        if (hollywoodHindiShelfObj != null) add(hollywoodHindiShelfObj)
                        if (freshDropsShelfObj != null) add(freshDropsShelfObj)
                    }
                    val feed = com.example.data.moviebox.MovieBoxCatalogBridge.buildHomeFeed(
                        shelves = combinedShelves,
                        trending = h5Pair?.second.orEmpty()
                    )
                    applyHomeFeedState(feed, mobileHome)
                } else {
                    h5Result.fold(
                        onSuccess = { (shelves, mbTrending) ->
                            val enrichedShelves = buildList {
                                addAll(shelves)
                                if (pakistaniShelf != null) add(pakistaniShelf)
                                if (hollywoodHindiShelfObj != null) add(hollywoodHindiShelfObj)
                                if (freshDropsShelfObj != null) add(freshDropsShelfObj)
                            }
                            val feed = com.example.data.moviebox.MovieBoxCatalogBridge.buildHomeFeed(
                                shelves = enrichedShelves,
                                trending = mbTrending
                            )
                            applyHomeFeedState(feed, null)
                        },
                        onFailure = { err ->
                            Loge("AnimeViewModel", "Error during MovieBox home refresh", err)
                            if (_trendingHome.value.isEmpty() && _homeCategories.value.isEmpty()) {
                                _homeError.value = err.message ?: "Failed to refresh catalog. Check your connection."
                            }
                        }
                    )
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error during manual home refresh", e)
                if (_trendingHome.value.isEmpty() && _homeCategories.value.isEmpty()) {
                    _homeError.value = "Failed to refresh content. Check your network connection."
                }
            } finally {
                _isRefreshingHome.value = false
            }
        }
    }

    private fun seedHomeInteractiveShelves(
        feed: com.example.data.moviebox.MovieBoxHomeFeedData,
        fromCache: Boolean = false
    ) {
        val cats = feed.categories
        fun findCat(vararg needles: String): List<Anime> {
            for (needle in needles) {
                val match = cats.entries.firstOrNull { it.key.contains(needle, ignoreCase = true) }?.value
                if (!match.isNullOrEmpty()) return match
            }
            return emptyList()
        }

        val movieTabs = LinkedHashMap<String, List<Anime>>()
        movieTabs["Theatres"] = findCat("In Theatres", "Cinema", "New in Cinema").ifEmpty { feed.popularMovies.take(12) }
        movieTabs["Top Rated"] = feed.popularMovies.ifEmpty { feed.trendingHome.filter { it.isMovie } }.take(15)
        movieTabs["Hindi"] = findCat("Hindi Movies", "Bollywood").ifEmpty { feed.popularMovies.take(12) }
        movieTabs["South"] = findCat("South Hits", "South Indian", "South").ifEmpty { findCat("Free in Hindi", "Free Now", "Free Hindi") }
        movieTabs["Hollywood"] = findCat("Hollywood Hits", "Hollywood")
        movieTabs["Hindi Dub"] = findCat("Hollywood (Hindi)", "Hollywood in Hindi")
        movieTabs["Dual Audio"] = findCat("Free in Hindi", "Free Now", "Free Hindi", "Hindi").ifEmpty { feed.popularMovies.filter { it.isHindiDubbed } }
        if (!fromCache && _tabbedMovieShelves.value.isNotEmpty()) {
            _tabbedMovieShelves.value.forEach { (k, existingList) ->
                if (existingList.size > movieTabs[k].orEmpty().size) {
                    movieTabs[k] = existingList
                }
            }
        }
        _tabbedMovieShelves.value = movieTabs

        val seriesTabs = LinkedHashMap<String, List<Anime>>()
        seriesTabs["Top Shows"] = feed.popularTvShows.ifEmpty { feed.trendingHome.filter { !it.isMovie } }.take(15)
        seriesTabs["Anime"] = findCat("Top Rated Anime", "Top Anime", "Anime")
        seriesTabs["Indian"] = findCat("Indian Series", "Indian Drama")
        seriesTabs["Korean"] = findCat("Korean Dramas", "Original K-Dramas", "K-Drama")
        seriesTabs["Western"] = findCat("Western Series", "Original Western TV", "Western")
        seriesTabs["Chinese"] = findCat("Chinese Dramas", "Original C-Dramas", "C-Drama")
        if (!fromCache && _tabbedSeriesShelves.value.isNotEmpty()) {
            _tabbedSeriesShelves.value.forEach { (k, existingList) ->
                if (existingList.size > seriesTabs[k].orEmpty().size) {
                    seriesTabs[k] = existingList
                }
            }
        }
        _tabbedSeriesShelves.value = seriesTabs

        _globalDramaTabs.value = emptyMap()

        _hollywoodHindiShelf.value = findCat("Hollywood (Hindi)", "Hollywood in Hindi")
        _freshDropsShelf.value = findCat("New Arrivals", "Fresh Drops")

        // Seed endless Most Trending 3-column grid with unseen titles (excluding Hero & Top 10 duplicates)
        val topDisplayedIds = (
            feed.heroItems.map { it.id } +
                feed.categories["Top 10 Trending in India"].orEmpty().map { it.id } +
                movieTabs["Theatres"].orEmpty().take(8).map { it.id }
            ).toSet()
        val topDisplayedBaseTitles = (
            feed.heroItems +
                feed.categories["Top 10 Trending in India"].orEmpty() +
                movieTabs["Theatres"].orEmpty().take(8)
            )
            .map { com.example.data.moviebox.MovieBoxCatalogBridge.canonicalBaseTitle(it.displayTitle) }
            .filter { it.isNotBlank() }
            .toSet()
        val unseenSeed = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
            items = (feed.trendingHome.drop(10) + feed.popularMovies + feed.popularTvShows)
        )
            .filterNot {
                it.id in topDisplayedIds ||
                    com.example.data.moviebox.MovieBoxCatalogBridge.canonicalBaseTitle(it.displayTitle) in topDisplayedBaseTitles
            }
            .ifEmpty {
                com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    feed.trendingHome + feed.popularMovies
                )
            }

        if (unseenSeed.isNotEmpty()) {
            if (!fromCache && mostTrendingPage > 0 && _mostTrendingGridItems.value.size > unseenSeed.size) {
                // Keep user's paginated grid intact and only prepend/merge fresh unseen items
                _mostTrendingGridItems.value = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                    items = unseenSeed + _mostTrendingGridItems.value
                )
            } else {
                _mostTrendingGridItems.value = unseenSeed
                mostTrendingPage = 0
                _hasMoreMostTrending.value = true
                // Pre-load page 1 in background so the bottom grid feels genuinely fresh & deep
                if (!fromCache && unseenSeed.size < 18) {
                    loadMoreMostTrendingHome()
                }
            }
        }
    }

    fun loadInlineMovieSubTab(subTab: String) {
        val current = _tabbedMovieShelves.value[subTab].orEmpty()
        if (current.size >= 8) return
        viewModelScope.launch {
            try {
                val (country, classify, sort) = when (subTab) {
                    "Theatres", "Cinema" -> Triple("India", null, "Latest")
                    "Top Rated", "TOP Movies", "Top Movies" -> Triple(null, null, "Hottest")
                    "Hindi", "Bollywood" -> Triple("India", null, "ForYou")
                    "South", "South Indian" -> Triple(null, "Hindi dub", "ForYou")
                    "Hollywood" -> Triple("United States", null, "ForYou")
                    "Hindi Dub", "Hollywood Hindi" -> Triple("United States", "Hindi dub", "Hottest")
                    "Dual Audio" -> Triple(null, "Hindi dub", "Hottest")
                    else -> Triple(null, null, "ForYou")
                }
                val fetched = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = 1,
                    page = 1,
                    perPage = 16,
                    country = country,
                    classify = classify,
                    sort = sort
                ).getOrNull()?.first.orEmpty()
                if (fetched.isNotEmpty()) {
                    val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(subTab)
                    val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(fetched, preferredLanguage = prefLang)
                            .map { it.toAnime(shelfHint = subTab) }
                    }
                    val updated = _tabbedMovieShelves.value.toMutableMap()
                    updated[subTab] = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        items = current + mapped,
                        preferredLanguage = prefLang
                    )
                    _tabbedMovieShelves.value = updated
                }
            } catch (_: Exception) {}
        }
    }

    fun loadInlineSeriesSubTab(subTab: String) {
        val current = _tabbedSeriesShelves.value[subTab].orEmpty()
        if (current.size >= 8) return
        viewModelScope.launch {
            try {
                val (chId, country, sort) = when (subTab) {
                    "Top Shows", "Top Series" -> Triple(2, null, "Hottest")
                    "Indian", "Indian Drama" -> Triple(2, "India", "ForYou")
                    "Korean", "K-Drama" -> Triple(2, "Korea", "ForYou")
                    "Western", "Western TV" -> Triple(2, "United States", "ForYou")
                    "Chinese", "C-Drama" -> Triple(2, "China", "ForYou")
                    "Anime" -> Triple(1006, "Japan", "ForYou")
                    else -> Triple(2, null, "ForYou")
                }
                val fetched = com.example.data.moviebox.MovieBoxClient.fetchFilteredCatalog(
                    channelId = chId,
                    page = 1,
                    perPage = 16,
                    country = country,
                    sort = sort
                ).getOrNull()?.first.orEmpty()
                if (fetched.isNotEmpty()) {
                    val prefLang = com.example.data.moviebox.MovieBoxCatalogBridge.detectExplicitLanguage(subTab)
                    val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(fetched, preferredLanguage = prefLang)
                            .map { it.toAnime(shelfHint = subTab) }
                    }
                    val updated = _tabbedSeriesShelves.value.toMutableMap()
                    updated[subTab] = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        items = current + mapped,
                        preferredLanguage = prefLang
                    )
                    _tabbedSeriesShelves.value = updated
                }
            } catch (_: Exception) {}
        }
    }

    fun loadMoreMostTrendingHome() {
        if (_isLoadingMoreMostTrending.value || !_hasMoreMostTrending.value) return
        if (_mostTrendingGridItems.value.size >= 120) {
            _hasMoreMostTrending.value = false
            return
        }
        _isLoadingMoreMostTrending.value = true
        viewModelScope.launch {
            try {
                val nextPage = mostTrendingPage + 1
                val fetched = com.example.data.moviebox.MovieBoxClient.fetchTrending(
                    page = nextPage,
                    perPage = 24
                ).getOrDefault(emptyList())
                if (fetched.isEmpty()) {
                    _hasMoreMostTrending.value = false
                } else {
                    val mapped = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        deduplicateSubjectsByBaseTitle(fetched).map { it.toAnime(shelfHint = "Most Trending") }
                    }
                    val merged = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                        _mostTrendingGridItems.value + mapped
                    )
                    if (merged.size == _mostTrendingGridItems.value.size) {
                        _hasMoreMostTrending.value = false
                    } else {
                        _mostTrendingGridItems.value = merged
                        mostTrendingPage = nextPage
                    }
                }
            } catch (_: Exception) {
            } finally {
                _isLoadingMoreMostTrending.value = false
            }
        }
    }

    fun searchAnime(query: String, genre: String? = null) {
        val queryChanged = _searchQuery.value != query
        _searchQuery.value = query
        if (query.isBlank()) {
            // Default blank browse to "Action" to match SearchScreen's highlighted chip & header
            val targetGenre = genre?.takeIf { it.isNotBlank() } ?: "Action"
            _selectedGenre.value = targetGenre
            _searchSuggestions.value = emptyList()
            _isSearchSubmitted.value = false
            _searchError.value = null
            val cached = genreWebseriesCache[targetGenre]
            if (!cached.isNullOrEmpty() &&
                cached.all { com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(it.id) }
            ) {
                _searchResults.value = cached
                _isLoadingSearch.value = false
            } else {
                _isLoadingSearch.value = true
                lastImmediateSearchKey = Triple("", targetGenre, _selectedContentType.value)
                lastImmediateSearchTimeMs = System.currentTimeMillis()
                immediateSearchJob?.cancel()
                immediateSearchJob = viewModelScope.launch {
                    performSearch("", targetGenre, _selectedContentType.value)
                }
            }
        } else {
            _selectedGenre.value = genre
            if (queryChanged) {
                // User is actively typing -> show live autocomplete suggestions until submitted
                _isSearchSubmitted.value = false
                _isLoadingSearch.value = false
                _searchError.value = null
                val instant = buildLocalSearchSuggestions(query)
                if (instant.isNotEmpty()) {
                    _searchSuggestions.value = instant
                }
            }
        }
    }

    fun selectGenre(genre: String?) {
        _selectedGenre.value = genre
        searchAnime(_searchQuery.value, genre)
    }

    fun switchMovieBoxDub(
        dub: com.example.data.moviebox.MovieBoxDubVariant,
        isWorkerScreen: Boolean = false
    ): Int {
        val activeAnime = if (isWorkerScreen) _selectedWorkerAnime.value else _selectedAnimeDetails.value
        val currentDetail = activeAnime?.id?.let {
            com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(it)
        }
        val baseSubject = currentDetail?.subject ?: com.example.data.moviebox.MovieBoxSubject(
            subjectId = dub.subjectId,
            detailPath = dub.detailPath,
            title = activeAnime?.displayTitle.orEmpty(),
            posterUrl = activeAnime?.coverImage?.displayImage.orEmpty(),
            backdropUrl = activeAnime?.bannerImage.orEmpty(),
            subjectType = if (activeAnime?.isMovie == false) 2 else 1
        )
        val switchedSubject = baseSubject.copy(
            subjectId = dub.subjectId,
            detailPath = dub.detailPath.ifBlank { baseSubject.detailPath }
        )
        val newLocalId = com.example.data.moviebox.MovieBoxCatalogBridge.register(switchedSubject)
        com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(newLocalId, switchedSubject)
        return newLocalId
    }

    private var detailsLoadJob: kotlinx.coroutines.Job? = null

    fun loadAnimeDetails(id: Int, source: String = "auto") {
        detailsLoadJob?.cancel()
        detailsLoadJob = viewModelScope.launch {
            _isLoadingDetails.value = true
            _selectedAnimeDetails.value = null
            _localWatchlistItem.value = null
            _seasonEpisodes.value = emptyList()
            _detailsSimilarAnime.value = emptyList()
            _movieBoxDubs.value = emptyList()
            _detailsError.value = null

            // 100% MovieBox Details Path inside MaQi's original AnimeDetailsScreen (Zero TMDB calls)
            if (com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id)) {
                try {
                    var subject = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(id)
                    if (subject == null) {
                        // Recover from Room Watchlist or Continue Watching if opened after cache reset
                        val wl = repository.getAnimeFromDatabase(id)
                        val cw = repository.getContinueWatchingById(id)
                        val fallbackTitle = wl?.title ?: cw?.title
                        if (!fallbackTitle.isNullOrBlank()) {
                            val found = com.example.data.moviebox.MovieBoxClient.search(fallbackTitle)
                                .getOrNull()?.firstOrNull()
                            if (found != null) {
                                subject = found
                                com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(id, found)
                            }
                        }
                    }

                    if (subject == null) {
                        _detailsError.value = "Could not load title details. Please try again."
                        return@launch
                    }

                    // Show instant preview from MovieBox card metadata while full detail loads
                    val cachedDetail = com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(id)
                    if (cachedDetail != null) {
                        val mappedCached = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            cachedDetail.toDetailedAnime(id)
                        }
                        val sortedDubs = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                            cachedDetail.dubs,
                            cachedDetail.subject.subjectId
                        )
                        val dubRawIds = buildSet {
                            if (cachedDetail.subject.subjectId.isNotBlank()) add(cachedDetail.subject.subjectId)
                            sortedDubs.forEach { if (it.subjectId.isNotBlank()) add(it.subjectId) }
                        }
                        _selectedAnimeDetails.value = mappedCached
                        _movieBoxDubs.value = sortedDubs
                        if (!mappedCached.isMovie) {
                            val firstSeason = cachedDetail.seasons.minOfOrNull { it.seasonNumber } ?: 1
                            _seasonEpisodes.value = com.example.data.moviebox.MovieBoxCatalogBridge.buildSeasonEpisodes(cachedDetail, firstSeason)
                        }
                        val cleanedRecs = com.example.data.moviebox.MovieBoxCatalogBridge.filterDetailRecommendations(
                            currentSubject = cachedDetail.subject,
                            dubs = sortedDubs,
                            recommendations = cachedDetail.recommendations
                        )
                        _detailsSimilarAnime.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            cleanedRecs.map { it.toAnime() }
                        }.ifEmpty {
                            com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = _trendingHome.value,
                                excludeBaseTitle = mappedCached.displayTitle,
                                excludeIds = setOf(id),
                                excludeRawIds = dubRawIds
                            ).take(12)
                        }
                        checkLocalWatchlistStatus(id)
                        _isLoadingDetails.value = false
                        return@launch
                    }

                    _selectedAnimeDetails.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                        subject.toAnime().copy(id = id)
                    }
                    checkLocalWatchlistStatus(id)
                    _isLoadingSimilar.value = true

                    val detailResult = com.example.data.moviebox.MovieBoxClient.fetchDetail(subject)
                    detailResult.fold(
                        onSuccess = { detail ->
                            com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(id, detail)
                            val detailedAnime = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                detail.toDetailedAnime(id)
                            }
                            val sortedDubs = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(
                                detail.dubs,
                                detail.subject.subjectId
                            )
                            val dubRawIds = buildSet {
                                if (detail.subject.subjectId.isNotBlank()) add(detail.subject.subjectId)
                                sortedDubs.forEach { if (it.subjectId.isNotBlank()) add(it.subjectId) }
                            }
                            _selectedAnimeDetails.value = detailedAnime
                            _movieBoxDubs.value = sortedDubs

                            if (!detailedAnime.isMovie) {
                                val firstSeason = detail.seasons.minOfOrNull { it.seasonNumber } ?: 1
                                _seasonEpisodes.value = com.example.data.moviebox.MovieBoxCatalogBridge.buildSeasonEpisodes(detail, firstSeason)
                            }

                            val cleanedRecs = com.example.data.moviebox.MovieBoxCatalogBridge.filterDetailRecommendations(
                                currentSubject = detail.subject,
                                dubs = sortedDubs,
                                recommendations = detail.recommendations
                            )
                            val mappedRecs = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                                cleanedRecs.map { it.toAnime() }
                            }
                            _detailsSimilarAnime.value = mappedRecs.ifEmpty {
                                com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                    items = _trendingHome.value,
                                    excludeBaseTitle = detailedAnime.displayTitle,
                                    excludeIds = setOf(id),
                                    excludeRawIds = dubRawIds
                                ).take(12)
                            }
                        },
                        onFailure = { err ->
                            Loge("AnimeViewModel", "Error fetching MovieBox details: $id", err)
                            // Keep preview anime visible if available; populate fallback recommendations
                            _detailsSimilarAnime.value = com.example.data.moviebox.MovieBoxCatalogBridge.deduplicateAnimeByBaseTitle(
                                items = _trendingHome.value,
                                excludeBaseTitle = subject.title,
                                excludeIds = setOf(id)
                            ).take(12)
                        }
                    )
                } catch (e: Exception) {
                    Loge("AnimeViewModel", "Error loading MovieBox details: $id", e)
                    if (_selectedAnimeDetails.value == null) {
                        _detailsError.value = "Failed to load title details. Check your internet connection."
                    }
                } finally {
                    _isLoadingSimilar.value = false
                    _isLoadingDetails.value = false
                }
                return@launch
            }

            try {
                // Legacy non-MovieBox Watchlist / ContinueWatching ID fallback -> resolve via MovieBox title search or local disk cache (zero TMDB/Cloudflare Worker calls)
                val wl = repository.getAnimeFromDatabase(id)
                val cw = repository.getContinueWatchingById(id)
                val savedTitle = wl?.title ?: cw?.title
                val resolvedSubject = if (!savedTitle.isNullOrBlank()) {
                    com.example.data.moviebox.MovieBoxClient.search(savedTitle).getOrNull()?.firstOrNull()
                } else null

                if (resolvedSubject != null) {
                    com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(id, resolvedSubject)
                    val detail = com.example.data.moviebox.MovieBoxClient.fetchDetail(resolvedSubject).getOrNull()
                    if (detail != null) {
                        com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(id, detail)
                        val detailedAnime = with(com.example.data.moviebox.MovieBoxCatalogBridge) { detail.toDetailedAnime(id) }
                        _selectedAnimeDetails.value = detailedAnime
                        _movieBoxDubs.value = com.example.data.moviebox.MovieBoxCatalogBridge.sortDubsForIndia(detail.dubs, detail.subject.subjectId)
                        if (!detailedAnime.isMovie) {
                            val firstSeason = detail.seasons.minOfOrNull { it.seasonNumber } ?: 1
                            _seasonEpisodes.value = com.example.data.moviebox.MovieBoxCatalogBridge.buildSeasonEpisodes(detail, firstSeason)
                        }
                        _detailsSimilarAnime.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) {
                            detail.recommendations.map { it.toAnime() }
                        }.ifEmpty { _trendingHome.value.filter { it.id != id }.take(12) }
                    } else {
                        _selectedAnimeDetails.value = with(com.example.data.moviebox.MovieBoxCatalogBridge) { resolvedSubject.toAnime().copy(id = id) }
                        _detailsSimilarAnime.value = _trendingHome.value.filter { it.id != id }.take(12)
                    }
                    checkLocalWatchlistStatus(id)
                } else {
                    val localCached = animeCatalogRepository.getAnimeDetails(id)
                    _selectedAnimeDetails.value = localCached
                    if (localCached == null) {
                        _detailsError.value = "Could not load title details. Please try again."
                    } else {
                        checkLocalWatchlistStatus(id)
                        _detailsSimilarAnime.value = _trendingHome.value.filter { it.id != id }.take(12)
                    }
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error loading details: $id", e)
                _detailsError.value = "Failed to load title details. Check your internet connection."
            } finally {
                _isLoadingDetails.value = false
            }
        }
    }

    fun loadSeasonEpisodes(tvId: Int, seasonNumber: Int) {
        viewModelScope.launch {
            _isLoadingEpisodes.value = true
            try {
                var detail = com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(tvId)
                if (detail == null) {
                    val subject = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(tvId)
                    if (subject != null) {
                        detail = com.example.data.moviebox.MovieBoxClient.fetchDetail(subject).getOrNull()?.also {
                            com.example.data.moviebox.MovieBoxCatalogBridge.cacheDetail(tvId, it)
                        }
                    }
                }
                if (detail != null) {
                    _seasonEpisodes.value = com.example.data.moviebox.MovieBoxCatalogBridge.buildSeasonEpisodes(detail, seasonNumber)
                } else {
                    _seasonEpisodes.value = animeCatalogRepository.getSeasonEpisodes(tvId, seasonNumber)
                }
            } catch (e: Exception) {
                Loge("AnimeViewModel", "Error fetching season episodes: Series $tvId Season $seasonNumber", e)
            } finally {
                _isLoadingEpisodes.value = false
            }
        }
    }

    fun checkLocalWatchlistStatus(id: Int) {
        viewModelScope.launch {
            val localItem = repository.getAnimeFromDatabase(id)
            _localWatchlistItem.value = localItem
        }
    }

    // Local Watchlist Actions
    fun adjustWatchlist(anime: Anime, status: String, forceType: String? = null) {
        viewModelScope.launch {
            val isMovieBox = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(anime.id)
            if (isMovieBox) {
                com.example.data.moviebox.MovieBoxCatalogBridge.resolve(anime.id)?.let { subj ->
                    com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(anime.id, subj)
                }
            }

            val resolvedType = when {
                !forceType.isNullOrBlank() -> forceType
                isMovieBox -> if (anime.isMovie) "movie" else "tv"
                animeCatalogRepository.isWorkerAnime(anime.id) ||
                !anime.rawId.isNullOrBlank() ||
                anime.seasonsData != null ||
                (anime.id < 10_000_000 && anime.status?.lowercase() != "tv" && anime.status?.lowercase() != "movie") -> "anime"
                anime.id >= 10_000_000 || anime.status?.lowercase() == "movie" -> "movie"
                anime.status?.lowercase() == "tv" -> "tv"
                else -> "anime"
            }

            val existing = repository.getAnimeFromDatabase(anime.id)
            if (existing != null) {
                // Update status of existing item
                repository.updateWatchlistStatus(anime.id, status)
                if (existing.type != resolvedType) {
                    val updated = existing.copy(type = resolvedType, status = status)
                    repository.saveToWatchlist(updated)
                }
            } else {
                // Insert new item
                val entity = AnimeEntity(
                    id = anime.id,
                    title = anime.displayTitle,
                    coverImage = anime.coverImage.displayImage,
                    bannerImage = anime.bannerImage,
                    type = resolvedType,
                    status = status,
                    episodeProgress = 0,
                    totalEpisodes = anime.episodes,
                    score = (anime.averageScore ?: 0) / 10.0
                )
                repository.saveToWatchlist(entity)
            }
            checkLocalWatchlistStatus(anime.id)
        }
    }

    fun updateEpisodeProgress(id: Int, progress: Int) {
        viewModelScope.launch {
            val current = repository.getAnimeFromDatabase(id)
            if (current != null) {
                val safeProgress = if (current.totalEpisodes != null) {
                    progress.coerceIn(0, current.totalEpisodes)
                } else {
                    progress.coerceAtLeast(0)
                }
                repository.updateWatchlistProgress(id, safeProgress)
                checkLocalWatchlistStatus(id)
            }
        }
    }

    fun updateWatchlistStatus(id: Int, status: String) {
        viewModelScope.launch {
            repository.updateWatchlistStatus(id, status)
            checkLocalWatchlistStatus(id)
        }
    }

    fun removeFromWatchlist(id: Int) {
        viewModelScope.launch {
            repository.deleteFromWatchlistById(id)
            _localWatchlistItem.value = null
        }
    }

    fun clearWatchlist() {
        viewModelScope.launch {
            repository.clearWatchlist()
            _localWatchlistItem.value = null
        }
    }

    fun savePlaybackProgress(
        animeId: Int,
        title: String,
        coverImage: String,
        bannerImage: String?,
        episodeNumber: Int,
        episodeTitle: String,
        progressSeconds: Int,
        totalSeconds: Int,
        playerType: String? = null,
        seasonNumber: Int = 1
    ) {
        viewModelScope.launch {
            val isMovieBox = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(animeId)
            val mbSubject = if (isMovieBox) {
                com.example.data.moviebox.MovieBoxCatalogBridge.resolve(animeId)?.also {
                    com.example.data.moviebox.MovieBoxCatalogBridge.persistSubject(animeId, it)
                }
            } else null

            val detail = if (isMovieBox) {
                null
            } else {
                animeCatalogRepository.getAnimeDetails(animeId)
            }

            val mbDetail = if (isMovieBox) com.example.data.moviebox.MovieBoxCatalogBridge.resolveDetail(animeId) else null
            val isAnim = if (isMovieBox) {
                val g = mbDetail?.subject?.genres?.ifEmpty { mbSubject?.genres.orEmpty() }
                    ?: mbSubject?.genres.orEmpty()
                val sType = mbDetail?.subject?.subjectType ?: mbSubject?.subjectType ?: 0
                sType == 1006 || g.any {
                    it.contains("anim", ignoreCase = true) || it.equals("anime", ignoreCase = true)
                }
            } else {
                detail?.genres?.any { it.equals("Animation", ignoreCase = true) } == true
                    || detail?.isHindiDubbed == true
                    || animeCatalogRepository.getAnimeDetails(animeId) != null
                    || (animeId == 21 || animeId == 11061)
            }

            val existing = repository.getContinueWatchingById(animeId)
            // Prevent zeroing out existing progress if user just briefly started playback
            if (existing != null && existing.episodeNumber == episodeNumber && progressSeconds <= 2 && existing.progressSeconds > 15) {
                return@launch
            }

            val prefs = getApplication<Application>().getSharedPreferences("aniflux_profile_prefs", android.content.Context.MODE_PRIVATE)
            val effectivePlayerType = when {
                isMovieBox -> "MOVIEBOX_DIRECT"
                !playerType.isNullOrBlank() -> playerType
                !existing?.playerType.isNullOrBlank() -> existing!!.playerType
                else -> prefs.getString("anime_provider_$animeId", null)
                    ?: prefs.getString("preferred_player_type", null)
                    ?: "MOVIEBOX_DIRECT"
            }
            try {
                if (!isMovieBox) {
                    prefs.edit()
                        .putString("anime_provider_$animeId", effectivePlayerType)
                        .putString("preferred_player_type", effectivePlayerType)
                        .apply()
                }
            } catch (_: Exception) {}

            val effectiveCover = if (coverImage.isNotBlank()) coverImage else (mbSubject?.posterUrl ?: detail?.coverImage?.displayImage ?: "")
            val effectiveBanner = if (!bannerImage.isNullOrBlank()) bannerImage else (mbSubject?.backdropUrl?.ifBlank { null } ?: detail?.bannerImage)
            val effectiveTitle = if (title.isNotBlank()) title else (mbSubject?.title ?: detail?.displayTitle ?: "Title #$animeId")
            val effectiveTotal = if (totalSeconds > 0) totalSeconds else (existing?.totalSeconds ?: 1440)

            val entity = ContinueWatchingEntity(
                animeId = animeId,
                title = effectiveTitle,
                coverImage = effectiveCover,
                bannerImage = effectiveBanner,
                episodeNumber = episodeNumber,
                episodeTitle = episodeTitle,
                progressSeconds = progressSeconds,
                totalSeconds = effectiveTotal,
                isAnime = isAnim,
                lastWatchedAt = System.currentTimeMillis(),
                playerType = effectivePlayerType
            )
            repository.saveContinueWatching(entity)

            // Auto-track watchlist when episode/movie finishes (>= 90% or within final 90s credits):
            // Movies and the final episode of the final season automatically move to COMPLETED.
            val finishedCurrentItem = effectiveTotal > 0 && (
                progressSeconds >= effectiveTotal * 0.9 ||
                    (effectiveTotal >= 300 && effectiveTotal - progressSeconds <= 90)
                )
            if (finishedCurrentItem) {
                val existingAnime = repository.getAnimeFromDatabase(animeId)
                val safeSeason = seasonNumber.coerceAtLeast(1)
                val isSeriesItem = when {
                    isMovieBox -> (mbDetail?.subject?.isSeries ?: mbSubject?.isSeries) == true
                    existingAnime != null -> !existingAnime.type.equals("movie", ignoreCase = true)
                    else -> effectiveTotal <= 5000
                }

                // Compute season-aware progress & final-episode status for multi-season series
                val mbSeasons = mbDetail?.seasons
                    ?.filter { it.seasonNumber > 0 }
                    ?.sortedBy { it.seasonNumber }
                    .orEmpty()
                val detailSeasons = detail?.seasons
                    ?.filter { it.season_number > 0 && it.episode_count > 0 }
                    ?.sortedBy { it.season_number }
                    .orEmpty()

                val totalKnownEpisodes: Int
                val absoluteEpisodeNumber: Int
                val isFinalEpisode: Boolean

                when {
                    !isSeriesItem -> {
                        totalKnownEpisodes = 1
                        absoluteEpisodeNumber = 1
                        isFinalEpisode = true
                    }
                    mbSeasons.isNotEmpty() -> {
                        val seasonEpCount: (com.example.data.moviebox.MovieBoxSeason) -> Int = { se ->
                            maxOf(se.maxEpisodes, se.availableEpisodes.maxOrNull() ?: 0)
                        }
                        val sumAll = mbSeasons.sumOf(seasonEpCount)
                        val beforeCurrent = mbSeasons.filter { it.seasonNumber < safeSeason }.sumOf(seasonEpCount)
                        val lastSeason = mbSeasons.last()
                        val lastSeasonMax = seasonEpCount(lastSeason)
                        totalKnownEpisodes = sumAll
                        absoluteEpisodeNumber = (beforeCurrent + episodeNumber).coerceAtLeast(episodeNumber)
                        isFinalEpisode = lastSeasonMax > 0 &&
                            safeSeason >= lastSeason.seasonNumber &&
                            episodeNumber >= lastSeasonMax
                    }
                    detailSeasons.size > 1 -> {
                        val sumAll = detailSeasons.sumOf { it.episode_count }
                        val beforeCurrent = detailSeasons.filter { it.season_number < safeSeason }.sumOf { it.episode_count }
                        val lastSeason = detailSeasons.last()
                        totalKnownEpisodes = sumAll
                        absoluteEpisodeNumber = (beforeCurrent + episodeNumber).coerceAtLeast(episodeNumber)
                        isFinalEpisode = safeSeason >= lastSeason.season_number &&
                            episodeNumber >= lastSeason.episode_count
                    }
                    else -> {
                        val knownSingle = existingAnime?.totalEpisodes?.takeIf { it > 0 }
                            ?: detail?.episodes?.takeIf { it > 0 }
                            ?: detailSeasons.firstOrNull()?.episode_count?.takeIf { it > 0 }
                            ?: 0
                        totalKnownEpisodes = knownSingle
                        absoluteEpisodeNumber = episodeNumber
                        isFinalEpisode = knownSingle > 0 && episodeNumber >= knownSingle
                    }
                }

                val targetStatus = if (isFinalEpisode) "COMPLETED" else "WATCHING"
                val finalProgress = if (isFinalEpisode && totalKnownEpisodes > 0) {
                    maxOf(absoluteEpisodeNumber, totalKnownEpisodes)
                } else {
                    absoluteEpisodeNumber
                }

                if (existingAnime != null) {
                    val wasAlreadyCompleted = existingAnime.status == "COMPLETED"
                    if (isFinalEpisode && !wasAlreadyCompleted) {
                        repository.updateWatchlistStatus(animeId, "COMPLETED")
                        com.example.ui.components.MaQiToaster.success("Completed '$effectiveTitle'")
                    } else if (!isFinalEpisode && (existingAnime.status == "PLAN_TO_WATCH" || existingAnime.status == "PLANNING")) {
                        repository.updateWatchlistStatus(animeId, "WATCHING")
                    }
                    if (existingAnime.episodeProgress < finalProgress) {
                        repository.updateWatchlistProgress(animeId, finalProgress)
                    }
                } else {
                    val completedType = when {
                        isMovieBox -> if (isSeriesItem) "tv" else "movie"
                        animeCatalogRepository.isWorkerAnime(animeId) || animeId < 10_000_000 -> "anime"
                        isSeriesItem -> "tv"
                        else -> "movie"
                    }
                    val watchlistEntity = com.example.data.local.AnimeEntity(
                        id = animeId,
                        title = effectiveTitle,
                        coverImage = effectiveCover,
                        bannerImage = effectiveBanner,
                        type = completedType,
                        status = targetStatus,
                        episodeProgress = finalProgress,
                        totalEpisodes = if (totalKnownEpisodes > 0) totalKnownEpisodes else if (!isSeriesItem) 1 else 0,
                        score = 7.5
                    )
                    repository.saveToWatchlist(watchlistEntity)
                    if (isFinalEpisode) {
                        com.example.ui.components.MaQiToaster.success("Completed '$effectiveTitle'")
                    }
                }
                checkLocalWatchlistStatus(animeId)
            }
        }
    }

    fun deleteContinueWatching(animeId: Int) {
        viewModelScope.launch {
            repository.deleteContinueWatchingById(animeId)
        }
    }

    fun markContinueWatchingAsWatched(cw: ContinueWatchingEntity) {
        viewModelScope.launch {
            val isMovieBox = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(cw.animeId)
            val mbSubject = if (isMovieBox) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(cw.animeId) else null
            val existingAnime = repository.getAnimeFromDatabase(cw.animeId)
            val targetEpisode = cw.episodeNumber.coerceAtLeast(1)

            if (existingAnime != null) {
                repository.updateWatchlistStatus(cw.animeId, "COMPLETED")
                if (existingAnime.episodeProgress < targetEpisode) {
                    repository.updateWatchlistProgress(cw.animeId, targetEpisode)
                }
            } else {
                val isMovie = cw.episodeTitle.contains("Movie", ignoreCase = true) ||
                    cw.episodeTitle.contains("Film", ignoreCase = true) ||
                    (mbSubject != null && !mbSubject.isSeries)
                val resolvedType = when {
                    isMovieBox -> if (mbSubject?.isSeries == true) "tv" else "movie"
                    cw.isAnime || animeCatalogRepository.isWorkerAnime(cw.animeId) || cw.animeId < 10_000_000 -> "anime"
                    isMovie -> "movie"
                    else -> "tv"
                }
                val completedEntity = com.example.data.local.AnimeEntity(
                    id = cw.animeId,
                    title = cw.title.ifBlank { mbSubject?.title ?: "Title #${cw.animeId}" },
                    coverImage = cw.coverImage.ifBlank { mbSubject?.posterUrl ?: "" },
                    bannerImage = cw.bannerImage ?: mbSubject?.backdropUrl?.ifBlank { null },
                    type = resolvedType,
                    status = "COMPLETED",
                    episodeProgress = targetEpisode,
                    totalEpisodes = targetEpisode,
                    score = 7.5
                )
                repository.saveToWatchlist(completedEntity)
            }

            repository.deleteContinueWatchingById(cw.animeId)
            checkLocalWatchlistStatus(cw.animeId)
        }
    }

    fun clearContinueWatching() {
        viewModelScope.launch {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("aniflux_profile_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit().putBoolean("has_cleared_continue_watching", true).apply()
            } catch (_: Exception) {}
            repository.clearContinueWatching()
        }
    }

    private fun cleanupSeededContinueWatching() {
        viewModelScope.launch {
            try {
                val currentList = repository.continueWatchingList.first()
                for (item in currentList) {
                    val isOnePieceSeed = item.animeId == 21 && (item.episodeNumber == 1015 || item.title.contains("One Piece", ignoreCase = true))
                    val isHxhSeed = item.animeId == 11061 && (item.episodeNumber == 131 || item.title.contains("Hunter", ignoreCase = true))
                    val isDummySunrise = item.animeId == 11109999 || item.title.contains("The Last Sunrise", ignoreCase = true)
                    val isDummyAot = item.animeId == 16498 && item.episodeNumber == 15 && item.progressSeconds == 720
                    if (isOnePieceSeed || isHxhSeed || isDummySunrise || isDummyAot) {
                        repository.deleteContinueWatchingById(item.animeId)
                        try {
                            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                            if (uid != null) {
                                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("users").document(uid)
                                    .collection("continue_watching").document(item.animeId.toString())
                                    .delete()
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("AnimeViewModel", "Error cleaning up seeded Continue Watching", e)
            }
        }
    }

    private fun listenToCustomConfigs() {
        val database = com.example.data.ProfileSyncManager.getFirebaseDatabaseInstance() ?: return
        try {
            database.getReference("configs/heroCarousel").addListenerForSingleValueEvent(object : com.google.firebase.database.ValueEventListener {
                override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                    if (snapshot.exists()) {
                        val customList = mutableListOf<Anime>()
                        for (child in snapshot.children) {
                            try {
                                val id = child.child("id").getValue(Long::class.java)?.toInt() ?: continue
                                val engTitle = child.child("title/english").getValue(String::class.java)
                                val romTitle = child.child("title/romaji").getValue(String::class.java) ?: engTitle
                                val natTitle = child.child("title/native").getValue(String::class.java) ?: engTitle
                                val titleObj = AnimeTitle(romaji = romTitle, english = engTitle, native = natTitle)

                                val coverLarge = child.child("coverImage/large").getValue(String::class.java)
                                val coverExtraLarge = child.child("coverImage/extraLarge").getValue(String::class.java) ?: coverLarge
                                val coverObj = CoverImage(large = coverLarge, extraLarge = coverExtraLarge)

                                val bannerImage = child.child("bannerImage").getValue(String::class.java)
                                val desc = child.child("description").getValue(String::class.java)
                                val score = child.child("averageScore").getValue(Long::class.java)?.toInt() ?: 80
                                
                                val genresList = mutableListOf<String>()
                                child.child("genres").children.forEach { gSnap ->
                                    gSnap.getValue(String::class.java)?.let { genresList.add(it) }
                                }
                                val statusStr = child.child("status").getValue(String::class.java) ?: "FINISHED"

                                val anime = Anime(
                                    id = id,
                                    title = titleObj,
                                    coverImage = coverObj,
                                    bannerImage = bannerImage,
                                    description = desc,
                                    seasonYear = 2026,
                                    episodes = 12,
                                    duration = 24,
                                    averageScore = score,
                                    genres = if (genresList.isNotEmpty()) genresList else listOf("Action"),
                                    status = statusStr
                                )
                                customList.add(anime)
                            } catch (e: Exception) {
                                android.util.Log.e("AnimeViewModel", "Error parsing custom firebase anime", e)
                            }
                        }
                        if (customList.isNotEmpty()) {
                            _trendingAnime.value = customList
                            _featuredAnime.value = customList.firstOrNull()
                        }
                    }
                    try { database.goOffline() } catch (_: Exception) {}
                }

                override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                    android.util.Log.w("AnimeViewModel", "Failed to read heroCarousel: ${error.message}")
                    try { database.goOffline() } catch (_: Exception) {}
                }
            })
        } catch (e: Exception) {
            android.util.Log.e("AnimeViewModel", "Error reading custom hero config", e)
        }
    }

    override fun onCleared() {
        super.onCleared()
        val cb = networkCallback
        val cm = networkConnectivityManager
        if (cb != null && cm != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        networkConnectivityManager = null
    }

    private fun Loge(tag: String, message: String, throwable: Throwable) {
        android.util.Log.e(tag, message, throwable)
    }
}
