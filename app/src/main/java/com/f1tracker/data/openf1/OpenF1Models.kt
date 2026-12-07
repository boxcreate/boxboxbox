package com.f1tracker.data.openf1

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

// Wire models for https://api.openf1.org/v1/. Every field is nullable because the API omits
// or nulls fields depending on the season, the session type and data availability.

/** A Grand Prix weekend or testing event (`/meetings`). */
data class OpenF1Meeting(
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("meeting_name") val meetingName: String? = null,
    @SerializedName("meeting_official_name") val meetingOfficialName: String? = null,
    @SerializedName("location") val location: String? = null,
    @SerializedName("country_key") val countryKey: Int? = null,
    @SerializedName("country_code") val countryCode: String? = null,
    @SerializedName("country_name") val countryName: String? = null,
    @SerializedName("country_flag") val countryFlag: String? = null,
    @SerializedName("circuit_key") val circuitKey: Int? = null,
    @SerializedName("circuit_short_name") val circuitShortName: String? = null,
    @SerializedName("circuit_type") val circuitType: String? = null,
    @SerializedName("circuit_image") val circuitImage: String? = null,
    @SerializedName("gmt_offset") val gmtOffset: String? = null,
    @SerializedName("date_start") val dateStart: String? = null,
    @SerializedName("date_end") val dateEnd: String? = null,
    @SerializedName("year") val year: Int? = null,
    @SerializedName("is_cancelled") val isCancelled: Boolean? = null
)

/** A single session within a meeting (`/sessions`). */
data class OpenF1Session(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("session_type") val sessionType: String? = null,
    @SerializedName("session_name") val sessionName: String? = null,
    @SerializedName("date_start") val dateStart: String? = null,
    @SerializedName("date_end") val dateEnd: String? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("circuit_key") val circuitKey: Int? = null,
    @SerializedName("circuit_short_name") val circuitShortName: String? = null,
    @SerializedName("country_code") val countryCode: String? = null,
    @SerializedName("country_name") val countryName: String? = null,
    @SerializedName("location") val location: String? = null,
    @SerializedName("gmt_offset") val gmtOffset: String? = null,
    @SerializedName("year") val year: Int? = null,
    @SerializedName("is_cancelled") val isCancelled: Boolean? = null
)

/** Driver entry for a session (`/drivers`). */
data class OpenF1Driver(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("broadcast_name") val broadcastName: String? = null,
    @SerializedName("full_name") val fullName: String? = null,
    @SerializedName("name_acronym") val nameAcronym: String? = null,
    @SerializedName("team_name") val teamName: String? = null,
    @SerializedName("team_colour") val teamColour: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("headshot_url") val headshotUrl: String? = null,
    @SerializedName("country_code") val countryCode: String? = null
)

/**
 * Classified result (`/session_result`). For qualifying, [duration] and [gapToLeader] are arrays
 * with one entry per qualifying part; for other sessions they are numbers, and [gapToLeader]
 * can be text such as "+1 LAP".
 */
data class OpenF1SessionResult(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("position") val position: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("number_of_laps") val numberOfLaps: Int? = null,
    @SerializedName("points") val points: Double? = null,
    @SerializedName("dnf") val dnf: Boolean? = null,
    @SerializedName("dns") val dns: Boolean? = null,
    @SerializedName("dsq") val dsq: Boolean? = null,
    @SerializedName("duration") val duration: JsonElement? = null,
    @SerializedName("gap_to_leader") val gapToLeader: JsonElement? = null
)

/** Starting grid slot (`/starting_grid`). */
data class OpenF1StartingGrid(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("position") val position: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("lap_duration") val lapDuration: Double? = null
)

/** Tyre stint (`/stints`). */
data class OpenF1Stint(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("stint_number") val stintNumber: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("lap_start") val lapStart: Int? = null,
    @SerializedName("lap_end") val lapEnd: Int? = null,
    @SerializedName("compound") val compound: String? = null,
    @SerializedName("tyre_age_at_start") val tyreAgeAtStart: Int? = null
)

/**
 * Pit lane visit (`/pit`). [stopDuration] is the stationary time; [laneDuration] the time from
 * pit entry to pit exit. Older seasons only provide [pitDuration], which equals the lane time.
 */
data class OpenF1Pit(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("lap_number") val lapNumber: Int? = null,
    @SerializedName("pit_duration") val pitDuration: Double? = null,
    @SerializedName("lane_duration") val laneDuration: Double? = null,
    @SerializedName("stop_duration") val stopDuration: Double? = null
)

/** Race control message (`/race_control`). */
data class OpenF1RaceControl(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("lap_number") val lapNumber: Int? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("flag") val flag: String? = null,
    @SerializedName("scope") val scope: String? = null,
    @SerializedName("sector") val sector: Int? = null,
    @SerializedName("qualifying_phase") val qualifyingPhase: Int? = null,
    @SerializedName("message") val message: String? = null
)

/** Team radio recording (`/team_radio`). */
data class OpenF1TeamRadio(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("recording_url") val recordingUrl: String? = null
)

/** On-track overtake (`/overtakes`); [position] is the position gained by the overtaking driver. */
data class OpenF1Overtake(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("overtaking_driver_number") val overtakingDriverNumber: Int? = null,
    @SerializedName("overtaken_driver_number") val overtakenDriverNumber: Int? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("position") val position: Int? = null
)

/** Lap timing (`/laps`). Segment lists use the same status codes as the live timing feed. */
data class OpenF1Lap(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("driver_number") val driverNumber: Int? = null,
    @SerializedName("lap_number") val lapNumber: Int? = null,
    @SerializedName("date_start") val dateStart: String? = null,
    @SerializedName("lap_duration") val lapDuration: Double? = null,
    @SerializedName("duration_sector_1") val durationSector1: Double? = null,
    @SerializedName("duration_sector_2") val durationSector2: Double? = null,
    @SerializedName("duration_sector_3") val durationSector3: Double? = null,
    @SerializedName("i1_speed") val i1Speed: Int? = null,
    @SerializedName("i2_speed") val i2Speed: Int? = null,
    @SerializedName("st_speed") val stSpeed: Int? = null,
    @SerializedName("is_pit_out_lap") val isPitOutLap: Boolean? = null,
    @SerializedName("segments_sector_1") val segmentsSector1: List<Int?>? = null,
    @SerializedName("segments_sector_2") val segmentsSector2: List<Int?>? = null,
    @SerializedName("segments_sector_3") val segmentsSector3: List<Int?>? = null
)

/** Weather sample (`/weather`), roughly one per minute. */
data class OpenF1Weather(
    @SerializedName("session_key") val sessionKey: Int? = null,
    @SerializedName("meeting_key") val meetingKey: Int? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("air_temperature") val airTemperature: Double? = null,
    @SerializedName("track_temperature") val trackTemperature: Double? = null,
    @SerializedName("humidity") val humidity: Double? = null,
    @SerializedName("pressure") val pressure: Double? = null,
    @SerializedName("rainfall") val rainfall: Double? = null,
    @SerializedName("wind_direction") val windDirection: Int? = null,
    @SerializedName("wind_speed") val windSpeed: Double? = null
)
