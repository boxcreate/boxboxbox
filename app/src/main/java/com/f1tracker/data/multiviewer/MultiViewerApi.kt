package com.f1tracker.data.multiviewer

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/** Retrofit service for MultiViewer circuit geometry (base URL [BASE_URL]). */
interface MultiViewerApi {

    @GET("circuits/{circuitKey}/{year}")
    suspend fun circuit(
        @Path("circuitKey") circuitKey: Int,
        @Path("year") year: Int
    ): Response<MultiViewerCircuit>

    companion object {
        const val BASE_URL = "https://api.multiviewer.app/api/v1/"
    }
}

/**
 * Circuit layout in track coordinates. [x] and [y] trace the racing line starting at the
 * start/finish line; [rotation] is the angle in degrees that orients the map as broadcast.
 */
data class MultiViewerCircuit(
    @SerializedName("circuitKey") val circuitKey: Int? = null,
    @SerializedName("circuitName") val circuitName: String? = null,
    @SerializedName("location") val location: String? = null,
    @SerializedName("countryName") val countryName: String? = null,
    @SerializedName("meetingName") val meetingName: String? = null,
    @SerializedName("year") val year: Int? = null,
    @SerializedName("rotation") val rotation: Double? = null,
    @SerializedName("x") val x: List<Double>? = null,
    @SerializedName("y") val y: List<Double>? = null,
    @SerializedName("corners") val corners: List<MultiViewerTrackMarker>? = null,
    @SerializedName("marshalSectors") val marshalSectors: List<MultiViewerTrackMarker>? = null,
    @SerializedName("pitLoss") val pitLoss: MultiViewerPitLoss? = null
)

/** A numbered marker (corner, marshal sector) with its angle in degrees for label placement. */
data class MultiViewerTrackMarker(
    @SerializedName("number") val number: Int? = null,
    @SerializedName("letter") val letter: String? = null,
    @SerializedName("angle") val angle: Double? = null,
    @SerializedName("length") val length: Double? = null,
    @SerializedName("trackPosition") val trackPosition: MultiViewerPoint? = null
)

/** A point in track coordinates. */
data class MultiViewerPoint(
    @SerializedName("x") val x: Double? = null,
    @SerializedName("y") val y: Double? = null
)

/** Pit stop time loss in seconds under green, safety car and virtual safety car conditions. */
data class MultiViewerPitLoss(
    @SerializedName("normal") val normal: String? = null,
    @SerializedName("sc") val sc: String? = null,
    @SerializedName("vsc") val vsc: String? = null
)
