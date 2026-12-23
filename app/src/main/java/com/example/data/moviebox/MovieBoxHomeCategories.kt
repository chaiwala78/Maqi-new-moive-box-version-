package com.example.data.moviebox

import com.example.data.model.Anime

/**
 * Defines a curated horizontal shelf inside any Home category hub.
 */
data class CuratedShelfSpec(
    val title: String,
    val channelId: Int,
    val country: String? = null,
    val classify: String? = null,
    val genre: String? = null,
    val sort: String = "ForYou",
    val excludeAnimation: Boolean = false
)

/**
 * Active filter state for MovieBox-style Language Catalog tabs (Hindi, Tamil, Telugu)
 * and quick-sort state for ShortTV (Latest / Hottest / All).
 */
data class LanguageCatalogFilter(
    val mediaType: String = "Movie", // "Movie", "TV/Series", "Anime"
    val genre: String? = null,
    val country: String? = null,
    val year: String? = null
)

/**
 * Top-level MovieBox India Home tabs (clean catalog only — skipping Football, Cricket,
 * Education, Music, Game, and Anime which lives in the dedicated bottom nav tab).
 *
 * Order: Trending | Movie | TV | ShortTV | Kids | Indian | Hindi | Tamil | Telugu
 */
enum class HomeCategoryTab(
    val label: String,
    val channelId: Int = 0,
    val country: String? = null,
    val classify: String? = null,
    val genre: String? = null,
    val sort: String = "ForYou",
    val homeShelfMatch: String? = null,
    val tabOperatingId: Int? = null,
    val isLanguageCatalogTab: Boolean = false,
    val hasHeroBanner: Boolean = true,
    val supportsAnimeSubTab: Boolean = false,
    val languageBadgeLabel: String? = null,
    val categoryQuickChips: List<String> = emptyList(),
    val curatedShelves: List<CuratedShelfSpec> = emptyList()
) {
    ALL(label = "Trending"),

    MOVIES(
        label = "Movie",
        channelId = 1,
        sort = "ForYou",
        tabOperatingId = 2, // Official MovieBox Movies tab (Banner_movie tab_IN + Cinema + Top Movies + Box Office + Action + Horror)
        categoryQuickChips = listOf("All", "Action", "Romance", "Comedy", "Thriller", "Horror", "Sci-Fi", "Drama"),
        curatedShelves = listOf(
            CuratedShelfSpec("Hindi Romance", channelId = 1, country = "India", genre = "Romance", sort = "ForYou"),
            CuratedShelfSpec("Action Blockbusters", channelId = 1, country = "India", genre = "Action", sort = "Hottest"),
            CuratedShelfSpec("Dual Audio Hits", channelId = 1, classify = "Hindi dub", sort = "ForYou")
        )
    ),

    SERIES(
        label = "TV",
        channelId = 2,
        sort = "ForYou",
        tabOperatingId = 5, // Official MovieBox Mobile BFF TV & Indian Web Series tab
        categoryQuickChips = listOf("All", "Romance", "Fantasy", "Crime", "Comedy", "Thriller", "Drama"),
        curatedShelves = listOf(
            CuratedShelfSpec("Latest Episodes", channelId = 2, sort = "Latest", excludeAnimation = true),
            CuratedShelfSpec("Indian Action", channelId = 2, country = "India", genre = "Action", sort = "Hottest", excludeAnimation = true),
            CuratedShelfSpec("Comedy Shows", channelId = 2, country = "India", genre = "Comedy", sort = "ForYou", excludeAnimation = true),
            CuratedShelfSpec("Top Indian Drama", channelId = 2, country = "India", sort = "ForYou", excludeAnimation = true),
            CuratedShelfSpec("Romance Shows", channelId = 2, genre = "Romance", sort = "Hottest", excludeAnimation = true),
            CuratedShelfSpec("Crime Thrillers", channelId = 2, genre = "Thriller", sort = "ForYou", excludeAnimation = true)
        )
    ),

    SHORT_TV(
        label = "ShortTV",
        channelId = 7,
        sort = "ForYou",
        homeShelfMatch = "Trending Reels",
        tabOperatingId = 7, // Official MovieBox Mobile BFF ShortTV tab
        curatedShelves = listOf(
            CuratedShelfSpec("Hot Shorts", channelId = 7, sort = "ForYou"),
            CuratedShelfSpec("Latest Reels", channelId = 7, sort = "Latest"),
            CuratedShelfSpec("Popular Reels", channelId = 7, sort = "Hottest"),
            CuratedShelfSpec("Hindi Mini Series", channelId = 7, classify = "Hindi dub", sort = "ForYou")
        )
    ),

    KIDS(
        label = "Kids",
        channelId = 2,
        country = null,
        classify = "Hindi dub",
        genre = "Animation",
        sort = "ForYou",
        tabOperatingId = 23, // Official MovieBox Mobile BFF Kids & Cartoons tab (Top Kids Picks, Disney, Princess, Classic Cartoons)
        categoryQuickChips = listOf("All", "Cartoons", "Disney", "Princess", "Hindi Dub", "Comedy", "Adventure", "Family"),
        curatedShelves = listOf(
            CuratedShelfSpec("Hindi Cartoons", channelId = 2, genre = "Animation", classify = "Hindi dub", sort = "ForYou"),
            CuratedShelfSpec("Family Animated Movies", channelId = 1, genre = "Animation", classify = "Hindi dub", sort = "ForYou")
        )
    ),

    INDIAN(
        label = "Indian",
        channelId = 2,
        country = "India",
        sort = "ForYou",
        homeShelfMatch = "Indian Series",
        categoryQuickChips = listOf("All", "Crime", "Romance", "Action", "Comedy", "Thriller", "Drama"),
        curatedShelves = listOf(
            CuratedShelfSpec("Trending in India", channelId = 2, country = "India", sort = "ForYou", excludeAnimation = true),
            CuratedShelfSpec("Top Indian Shows", channelId = 2, country = "India", sort = "Hottest", excludeAnimation = true),
            CuratedShelfSpec("Hindi Blockbusters", channelId = 1, country = "India", sort = "ForYou"),
            CuratedShelfSpec("South Dubbed Hits", channelId = 1, classify = "Hindi dub", sort = "Hottest"),
            CuratedShelfSpec("Crime & Thriller", channelId = 2, country = "India", genre = "Thriller", sort = "ForYou", excludeAnimation = true),
            CuratedShelfSpec("Romantic Hits", channelId = 1, country = "India", genre = "Romance", sort = "ForYou")
        )
    ),

    HINDI(
        label = "Hindi",
        channelId = 1,
        classify = "Hindi dub",
        sort = "ForYou",
        isLanguageCatalogTab = true,
        hasHeroBanner = false,
        supportsAnimeSubTab = false,
        languageBadgeLabel = "Hindi"
    ),

    TAMIL(
        label = "Tamil",
        channelId = 1,
        classify = "Tamil dub",
        sort = "ForYou",
        isLanguageCatalogTab = true,
        hasHeroBanner = false,
        supportsAnimeSubTab = false,
        languageBadgeLabel = "Tamil"
    ),

    TELUGU(
        label = "Telugu",
        channelId = 1,
        classify = "Telugu dub",
        sort = "ForYou",
        isLanguageCatalogTab = true,
        hasHeroBanner = false,
        supportsAnimeSubTab = false,
        languageBadgeLabel = "Telugu"
    )
}

/**
 * Unified Anime Hub state key (top filter pill tabs removed per user layout preference;
 * Kids & Cartoons moved into HomeCategoryTab.KIDS).
 */
enum class AnimeFilterTab(
    val label: String,
    val channelId: Int = 1006,
    val country: String? = "Japan",
    val classify: String? = null,
    val genre: String? = null,
    val sort: String = "ForYou",
    val shelfKey: String? = null,
    val tabOperatingId: Int? = null,
    val curatedShelves: List<CuratedShelfSpec> = emptyList()
) {
    ALL(label = "All")
}

/**
 * Per-tab rich hub & paginated feed state cached in ViewModel so switching tabs is instant.
 * Supports Hero Carousel + Curated Horizontal Shelves + Endless 3-Column Grid + Language Filters.
 */
data class CategoryFeedState(
    val heroItems: List<Anime> = emptyList(),
    val shelves: Map<String, List<Anime>> = emptyMap(),
    val items: List<Anime> = emptyList(),
    val currentPage: Int = 0,
    val hasMore: Boolean = true,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val languageFilter: LanguageCatalogFilter = LanguageCatalogFilter(),
    val shortTvSort: String = "All", // "Latest", "Hottest", "All"
    val officialFilterChips: List<MobileCategoryFilterChip> = emptyList(),
    val multiTabRankings: List<Pair<String, Map<String, List<Anime>>>> = emptyList(),
    val customStars: List<MovieBoxCastMember> = emptyList(),
    val collectionShelves: List<MobileFranchiseShelf> = emptyList()
)
