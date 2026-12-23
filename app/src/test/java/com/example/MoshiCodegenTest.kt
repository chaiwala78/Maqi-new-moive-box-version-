package com.example

import com.example.data.api.AniListResponse
import com.example.data.api.StreamingServerConfig
import com.example.data.api.TmdbMovieDetails
import com.example.data.api.TmdbResponse
import com.example.data.api.TmdbSeasonDetails
import com.example.data.api.TmdbTvDetails
import com.example.data.api.WorkerConfigResponse
import com.example.data.local.AnimeCachedData
import com.example.data.local.CategoryHubCachedEntry
import com.example.data.local.CategoryHubsCachedMap
import com.example.data.local.ChartEntryCache
import com.example.data.local.HomeCachedData
import com.example.data.local.RankedShelfCacheEntry
import com.example.data.model.Anime
import com.example.data.model.AnimeTitle
import com.example.data.model.CoverImage
import com.example.data.model.anime.AnimeRawEpisode
import com.example.data.model.anime.AnimeRawItem
import com.example.data.moviebox.MobileCategoryFilterChip
import com.example.data.moviebox.MobileFranchiseCollection
import com.example.data.moviebox.MobileFranchiseShelf
import com.example.data.moviebox.MovieBoxCastMember
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Verifies every Moshi DTO round-trips cleanly using generated adapters ONLY (zero kotlin-reflect).
 */
class MoshiCodegenTest {

    private val moshi = Moshi.Builder().build()

    private fun sampleAnime() = Anime(
        id = 123,
        title = AnimeTitle(romaji = "Test Title", english = "Test Title", native = "Test"),
        coverImage = CoverImage(extraLarge = "https://example.com/p.jpg", large = "https://example.com/p.jpg"),
        bannerImage = "https://example.com/b.jpg",
        description = "desc",
        episodes = 12,
        averageScore = 88,
        genres = listOf("Action"),
        seasonYear = 2026,
        duration = 24,
        status = "RELEASING"
    )

    @Test
    fun homeAndHubsCacheModelsRoundTripWithoutReflection() {
        val shelf = MobileFranchiseShelf(
            title = "Series",
            isPortraitPopOut = true,
            items = listOf(MobileFranchiseCollection(id = "c1", title = "Col", imageUrl = "https://example.com/c.jpg"))
        )
        val star = MovieBoxCastMember(name = "Actor", character = "Lead", avatarUrl = "https://example.com/a.jpg")
        val chip = MobileCategoryFilterChip(title = "Action", imageUrl = "https://example.com/f.jpg", filterUrl = "/f")

        val home = HomeCachedData(
            trendingHome = listOf(sampleAnime()),
            collectionShelves = listOf(shelf),
            rankingCharts = listOf(ChartEntryCache(id = "r1", name = "Top 10")),
            stars = listOf(star),
            everyoneSearchTerms = listOf("solo")
        )
        val homeAdapter = moshi.adapter(HomeCachedData::class.java)
        val homeDecoded = homeAdapter.fromJson(homeAdapter.toJson(home))
        assertNotNull(homeDecoded)
        assertEquals("Series", homeDecoded!!.collectionShelves.first().title)
        assertEquals("Actor", homeDecoded.stars.first().name)

        val animeCache = AnimeCachedData(heroItems = listOf(sampleAnime()), collectionShelves = listOf(shelf))
        val animeAdapter = moshi.adapter(AnimeCachedData::class.java)
        assertEquals(1, animeAdapter.fromJson(animeAdapter.toJson(animeCache))!!.collectionShelves.size)

        val hubs = CategoryHubsCachedMap(
            entries = mapOf(
                "movies" to CategoryHubCachedEntry(
                    heroItems = listOf(sampleAnime()),
                    officialFilterChips = listOf(chip),
                    multiTabRankings = listOf(RankedShelfCacheEntry(title = "Top", tabs = mapOf("All" to listOf(sampleAnime())))),
                    customStars = listOf(star),
                    collectionShelves = listOf(shelf)
                )
            )
        )
        val hubsAdapter = moshi.adapter(CategoryHubsCachedMap::class.java)
        val hubsDecoded = hubsAdapter.fromJson(hubsAdapter.toJson(hubs))
        assertEquals("Action", hubsDecoded!!.entries["movies"]!!.officialFilterChips.first().title)
    }

    @Test
    fun workerAndCatalogAdaptersWorkWithoutReflection() {
        val workerAdapter = moshi.adapter(WorkerConfigResponse::class.java)
        assertNotNull(workerAdapter.fromJson("{}"))

        val serversType = Types.newParameterizedType(Map::class.java, String::class.java, StreamingServerConfig::class.java)
        assertNotNull(moshi.adapter<Map<String, StreamingServerConfig>>(serversType).fromJson("{}"))

        val mapAnyType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val decodedMap = moshi.adapter<Map<String, Any?>>(mapAnyType).fromJson("""{"ok":true,"url":"https://x.test"}""")
        assertEquals(true, decodedMap?.get("ok"))

        val rawListType = Types.newParameterizedType(List::class.java, AnimeRawItem::class.java)
        val rawAdapter = moshi.adapter<List<AnimeRawItem>>(rawListType)
        val rawItem = AnimeRawItem(
            id = "a1",
            title = "Test",
            seasonsData = mapOf("1" to listOf(AnimeRawEpisode(epNum = 1, server1 = "https://x.test/1")))
        )
        assertEquals(
            "https://x.test/1",
            rawAdapter.fromJson(rawAdapter.toJson(listOf(rawItem)))!!.first().seasonsData?.get("1")?.first()?.server1
        )

        assertNotNull(moshi.adapter(TmdbResponse::class.java).fromJson("""{"page":1,"results":[]}"""))
        assertNotNull(moshi.adapter(TmdbMovieDetails::class.java).fromJson("""{"id":1,"title":"M"}"""))
        assertNotNull(moshi.adapter(TmdbTvDetails::class.java).fromJson("""{"id":2,"name":"T"}"""))
        assertNotNull(moshi.adapter(TmdbSeasonDetails::class.java).fromJson("""{"id":1,"name":"S1","episodes":[]}"""))
        assertNotNull(moshi.adapter(AniListResponse::class.java).fromJson("""{"data":{"Page":{"media":[]}}}"""))
    }
}
