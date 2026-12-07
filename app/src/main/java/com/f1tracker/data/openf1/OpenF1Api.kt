package com.f1tracker.data.openf1

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Retrofit service for the OpenF1 REST API (base URL [BASE_URL]). Free access covers historical
 * data, which becomes available shortly after each session ends. The API answers 404 when a
 * query has no results.
 */
interface OpenF1Api {

    @GET("meetings")
    suspend fun meetings(
        @Query("year") year: Int? = null,
        @Query("meeting_key") meetingKey: Int? = null
    ): Response<List<OpenF1Meeting>>

    @GET("sessions")
    suspend fun sessions(
        @Query("meeting_key") meetingKey: Int? = null,
        @Query("session_key") sessionKey: Int? = null,
        @Query("year") year: Int? = null
    ): Response<List<OpenF1Session>>

    @GET("drivers")
    suspend fun drivers(@Query("session_key") sessionKey: Int): Response<List<OpenF1Driver>>

    @GET("session_result")
    suspend fun sessionResult(@Query("session_key") sessionKey: Int): Response<List<OpenF1SessionResult>>

    @GET("starting_grid")
    suspend fun startingGrid(@Query("session_key") sessionKey: Int): Response<List<OpenF1StartingGrid>>

    @GET("stints")
    suspend fun stints(@Query("session_key") sessionKey: Int): Response<List<OpenF1Stint>>

    @GET("pit")
    suspend fun pit(@Query("session_key") sessionKey: Int): Response<List<OpenF1Pit>>

    @GET("race_control")
    suspend fun raceControl(@Query("session_key") sessionKey: Int): Response<List<OpenF1RaceControl>>

    @GET("team_radio")
    suspend fun teamRadio(@Query("session_key") sessionKey: Int): Response<List<OpenF1TeamRadio>>

    @GET("overtakes")
    suspend fun overtakes(@Query("session_key") sessionKey: Int): Response<List<OpenF1Overtake>>

    @GET("laps")
    suspend fun laps(
        @Query("session_key") sessionKey: Int,
        @Query("driver_number") driverNumber: Int? = null
    ): Response<List<OpenF1Lap>>

    @GET("weather")
    suspend fun weather(@Query("session_key") sessionKey: Int): Response<List<OpenF1Weather>>

    companion object {
        const val BASE_URL = "https://api.openf1.org/v1/"
    }
}
