package com.example.data.api

import com.example.data.model.Anime
import com.squareup.moshi.JsonClass
import retrofit2.http.Body
import retrofit2.http.POST

@JsonClass(generateAdapter = true)
data class AniListRequest(
    val query: String,
    val variables: Map<String, Any?> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class AniListResponse(
    val data: AniListData? = null
)

@JsonClass(generateAdapter = true)
data class AniListData(
    val Page: AniListPage? = null,
    val Media: Anime? = null
)

@JsonClass(generateAdapter = true)
data class AniListPage(
    val media: List<Anime>? = null
)

interface AniListService {
    @POST("/")
    suspend fun getAnime(@Body request: AniListRequest): AniListResponse
}
