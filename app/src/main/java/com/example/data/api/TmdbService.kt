package com.example.data.api

import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class TmdbResponse(
    val results: List<TmdbItem>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbItem(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val original_title: String? = null,
    val original_name: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val overview: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
    val vote_average: Double? = null,
    val media_type: String? = null, // "movie" or "tv"
    val genre_ids: List<Int>? = null,
    val original_language: String? = null,
    val origin_country: List<String>? = null,
    val adult: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class TmdbCredits(
    val cast: List<TmdbCast>? = null,
    val crew: List<TmdbCrew>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbCast(
    val id: Int,
    val name: String,
    val character: String? = null,
    val profile_path: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbCrew(
    val id: Int,
    val name: String,
    val job: String? = null,
    val profile_path: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbVideos(
    val results: List<TmdbVideoItem>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbVideoItem(
    val id: String,
    val key: String,
    val name: String,
    val site: String? = null,
    val type: String? = null,
    val official: Boolean? = null,
    val published_at: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbNetwork(
    val id: Int,
    val name: String?,
    val logo_path: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbProductionCompany(
    val id: Int,
    val name: String?,
    val logo_path: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbCreatedBy(
    val id: Int,
    val name: String,
    val profile_path: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbLogoItem(
    val file_path: String?,
    val iso_639_1: String? = null,
    val aspect_ratio: Double? = null,
    val width: Int? = null,
    val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class TmdbImages(
    val logos: List<TmdbLogoItem>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbExternalIds(
    val imdb_id: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbMovieDetails(
    val id: Int,
    val title: String?,
    val overview: String?,
    val poster_path: String?,
    val backdrop_path: String?,
    val release_date: String?,
    val vote_average: Double?,
    val runtime: Int?,
    val genres: List<TmdbGenre>?,
    val original_language: String? = null,
    val origin_country: List<String>? = null,
    val imdb_id: String? = null,
    val external_ids: TmdbExternalIds? = null,
    val credits: TmdbCredits? = null,
    val production_companies: List<TmdbProductionCompany>? = null,
    val videos: TmdbVideos? = null,
    val images: TmdbImages? = null
)

@JsonClass(generateAdapter = true)
data class TmdbTvDetails(
    val id: Int,
    val name: String?,
    val overview: String?,
    val poster_path: String?,
    val backdrop_path: String?,
    val first_air_date: String?,
    val vote_average: Double?,
    val status: String? = null,
    val episode_run_time: List<Int>? = null,
    val genres: List<TmdbGenre>?,
    val seasons: List<TmdbSeason>?,
    val original_language: String? = null,
    val origin_country: List<String>? = null,
    val external_ids: TmdbExternalIds? = null,
    val credits: TmdbCredits? = null,
    val created_by: List<TmdbCreatedBy>? = null,
    val networks: List<TmdbNetwork>? = null,
    val production_companies: List<TmdbProductionCompany>? = null,
    val videos: TmdbVideos? = null,
    val images: TmdbImages? = null
)

@JsonClass(generateAdapter = true)
data class TmdbGenre(
    val id: Int,
    val name: String
)

@JsonClass(generateAdapter = true)
data class TmdbSeason(
    val id: Int,
    val name: String?,
    val season_number: Int,
    val episode_count: Int,
    val poster_path: String?
)

@JsonClass(generateAdapter = true)
data class TmdbSeasonDetails(
    val id: Int,
    val name: String?,
    val episodes: List<TmdbEpisode>?
)

@JsonClass(generateAdapter = true)
data class TmdbEpisode(
    val id: Int,
    val name: String?,
    val episode_number: Int,
    val overview: String?,
    val still_path: String?
)

/**
 * Clean Backend API service contract for media catalogues, details, and search.
 * Backend keys and provider routing are handled exclusively on the backend.
 */
interface TmdbService {
    @GET("trending/all/day")
    suspend fun getTrendingAllDay(
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET("trending/all/week")
    suspend fun getTrending(
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("language") language: String? = null
    ): TmdbResponse

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("page") page: Int = 1,
        @Query("with_genres") withGenres: String? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("language") language: String? = null,
        @Query("region") region: String? = null,
        @Query("with_origin_country") withOriginCountry: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("primary_release_date.gte") primaryReleaseDateGte: String? = null,
        @Query("with_watch_providers") withWatchProviders: String? = null,
        @Query("watch_region") watchRegion: String? = null
    ): TmdbResponse

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("page") page: Int = 1,
        @Query("with_genres") withGenres: String? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("language") language: String? = null,
        @Query("region") region: String? = null,
        @Query("air_date.gte") airDateGte: String? = null,
        @Query("with_origin_country") withOriginCountry: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("status") status: String? = null,
        @Query("with_status") withStatus: String? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("first_air_date.year") firstAirDateYear: Int? = null,
        @Query("with_spoken_languages") withSpokenLanguages: String? = null,
        @Query("with_watch_providers") withWatchProviders: String? = null,
        @Query("watch_region") watchRegion: String? = null
    ): TmdbResponse

    @GET("tv/on_the_air")
    suspend fun getOnTheAirTv(
        @Query("language") language: String? = "en-US",
        @Query("region") region: String? = "IN",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("tv/top_rated")
    suspend fun getTopRatedTv(
        @Query("language") language: String? = "en-US",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("movie/top_rated")
    suspend fun getTopRatedMovies(
        @Query("language") language: String? = "en-US",
        @Query("region") region: String? = "IN",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("trending/tv/week")
    suspend fun getTrendingTv(
        @Query("page") page: Int = 1,
        @Query("with_genres") withGenres: String? = "16",
        @Query("with_origin_country") withOriginCountry: String? = "JP"
    ): TmdbResponse

    @GET("trending/movie/week")
    suspend fun getTrendingMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("movie/now_playing")
    suspend fun getNowPlayingMovies(
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("movie/popular")
    suspend fun getPopularMovies(
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET("tv/popular")
    suspend fun getPopularTv(
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET
    suspend fun getDynamicEndpoint(
        @retrofit2.http.Url url: String
    ): TmdbResponse

    @GET("movie/{id}")
    suspend fun getMovieDetails(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("append_to_response") appendToResponse: String? = "credits,videos,images,external_ids",
        @Query("include_video_language") includeVideoLanguage: String? = "en,hi,ta,te,ml,kn,ja,ko,es,fr,null",
        @Query("include_image_language") includeImageLanguage: String? = "en,hi,ta,te,ml,kn,ja,ko,null"
    ): TmdbMovieDetails

    @GET("tv/{id}")
    suspend fun getTvDetails(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("append_to_response") appendToResponse: String? = "credits,videos,images,external_ids",
        @Query("include_video_language") includeVideoLanguage: String? = "en,hi,ta,te,ml,kn,ja,ko,es,fr,null",
        @Query("include_image_language") includeImageLanguage: String? = "en,hi,ta,te,ml,kn,ja,ko,null"
    ): TmdbTvDetails

    @GET("tv/{id}/season/{season_number}")
    suspend fun getSeasonDetails(
        @Path("id") id: Int,
        @Path("season_number") seasonNumber: Int
    ): TmdbSeasonDetails

    @GET("movie/{id}/recommendations")
    suspend fun getMovieRecommendations(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("tv/{id}/recommendations")
    suspend fun getTvRecommendations(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("movie/{id}/similar")
    suspend fun getMovieSimilar(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("tv/{id}/similar")
    suspend fun getTvSimilar(
        @Path("id") id: Int,
        @Query("language") language: String? = "en-US",
        @Query("page") page: Int = 1
    ): TmdbResponse
}
