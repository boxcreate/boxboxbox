package com.f1tracker.data.fantasy

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET

/** Retrofit service for the public F1 Fantasy player feed (base URL [BASE_URL]). */
interface FantasyApi {

    @GET("feeds/drivers/1_en.json")
    suspend fun players(): Response<FantasyFeedResponse>

    companion object {
        const val BASE_URL = "https://fantasy.formula1.com/"
    }
}

/** Envelope of the fantasy player feed. */
data class FantasyFeedResponse(
    @SerializedName("Data") val data: FantasyFeedData? = null
)

/** Player list and the time the feed was generated. */
data class FantasyFeedData(
    @SerializedName("Value") val value: List<FantasyPlayerDto>? = null,
    @SerializedName("FeedTime") val feedTime: FantasyFeedTime? = null
)

/** Feed generation time in several zones, formatted as "M/d/yyyy h:mm:ss a". */
data class FantasyFeedTime(
    @SerializedName("UTCTime") val utcTime: String? = null
)

/**
 * A driver or constructor in the fantasy game. Point fields are numeric strings; the feed spells
 * the season total as `OverallPpints`.
 */
data class FantasyPlayerDto(
    @SerializedName("PlayerId") val playerId: String? = null,
    @SerializedName("PositionName") val positionName: String? = null,
    @SerializedName("Value") val value: Double? = null,
    @SerializedName("TeamId") val teamId: String? = null,
    @SerializedName("FUllName") val fullName: String? = null,
    @SerializedName("DisplayName") val displayName: String? = null,
    @SerializedName("TeamName") val teamName: String? = null,
    @SerializedName("IsActive") val isActive: String? = null,
    @SerializedName("DriverTLA") val driverTla: String? = null,
    @SerializedName("DriverReference") val driverReference: String? = null,
    @SerializedName("OverallPpints") val overallPoints: String? = null,
    @SerializedName("GamedayPoints") val gamedayPoints: String? = null,
    @SerializedName("SelectedPercentage") val selectedPercentage: String? = null,
    @SerializedName("CaptainSelectedPercentage") val captainSelectedPercentage: String? = null,
    @SerializedName("OldPlayerValue") val oldPlayerValue: Double? = null
)
