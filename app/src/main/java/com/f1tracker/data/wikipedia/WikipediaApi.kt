package com.f1tracker.data.wikipedia

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/** Retrofit service for the Wikipedia REST page summary endpoint (base URL [BASE_URL]). */
interface WikipediaApi {

    @GET("api/rest_v1/page/summary/{title}")
    suspend fun summary(@Path("title") title: String): Response<WikipediaSummaryDto>

    companion object {
        const val BASE_URL = "https://en.wikipedia.org/"
    }
}

/** Page summary as returned by the REST API. */
data class WikipediaSummaryDto(
    @SerializedName("type") val type: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("displaytitle") val displayTitle: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("extract") val extract: String? = null,
    @SerializedName("thumbnail") val thumbnail: WikipediaImage? = null,
    @SerializedName("originalimage") val originalImage: WikipediaImage? = null,
    @SerializedName("content_urls") val contentUrls: WikipediaContentUrls? = null,
    @SerializedName("coordinates") val coordinates: WikipediaCoordinates? = null
)

data class WikipediaImage(
    @SerializedName("source") val source: String? = null,
    @SerializedName("width") val width: Int? = null,
    @SerializedName("height") val height: Int? = null
)

data class WikipediaContentUrls(
    @SerializedName("desktop") val desktop: WikipediaPageUrls? = null,
    @SerializedName("mobile") val mobile: WikipediaPageUrls? = null
)

data class WikipediaPageUrls(
    @SerializedName("page") val page: String? = null
)

data class WikipediaCoordinates(
    @SerializedName("lat") val lat: Double? = null,
    @SerializedName("lon") val lon: Double? = null
)
