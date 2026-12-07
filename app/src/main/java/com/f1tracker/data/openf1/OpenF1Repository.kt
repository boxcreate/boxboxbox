package com.f1tracker.data.openf1

import android.content.Context
import android.util.Log
import com.f1tracker.data.cache.JsonDiskCache
import com.f1tracker.data.net.HttpOutcome
import com.f1tracker.data.net.RequestRateLimiter
import com.f1tracker.data.net.executeWithRetry
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Response
import java.io.File
import java.lang.reflect.Type
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Access to OpenF1 historical data with caching and rate limiting.
 *
 * Data for sessions that ended more than [IMMUTABLE_AFTER_MS] ago is treated as final and kept
 * on disk indefinitely. Data for other sessions is kept in memory for [VOLATILE_TTL_MS]; a stale
 * disk copy is used only when the network is unavailable. Requests are limited to three per
 * second and retried with backoff on HTTP 429.
 */
@Singleton
class OpenF1Repository internal constructor(
    private val api: OpenF1Api,
    private val gson: Gson,
    private val diskCache: JsonDiskCache,
    private val clock: () -> Long
) {

    @Inject
    constructor(
        api: OpenF1Api,
        gson: Gson,
        @ApplicationContext context: Context
    ) : this(api, gson, JsonDiskCache(File(context.cacheDir, "openf1")), System::currentTimeMillis)

    private val rateLimiter = RequestRateLimiter(maxRequests = 3)
    private val memory = ConcurrentHashMap<String, MemoryEntry>()
    private val sessionLookupMutex = Mutex()

    private class MemoryEntry(val storedAt: Long, val value: Any, val immutable: Boolean)

    /** Returns all meetings of [year], including testing events. */
    suspend fun meetings(year: Int): Result<List<OpenF1Meeting>> {
        val currentYear = LocalDate.now(ZoneOffset.UTC).year
        return loadList(
            key = "meetings_$year",
            type = object : TypeToken<List<OpenF1Meeting>>() {}.type,
            immutable = year < currentYear,
            ttlMs = MEETINGS_TTL_MS
        ) { api.meetings(year = year) }
    }

    /**
     * Finds the meeting of [year] matching [countryName] (OpenF1 or Jolpica spelling) and/or a
     * [date] within the meeting weekend. Testing events are ignored. With several candidates the
     * one closest to [date], or to today, is returned.
     */
    suspend fun findMeeting(year: Int, countryName: String? = null, date: LocalDate? = null): Result<OpenF1Meeting?> {
        return meetings(year).map { meetings -> selectMeeting(meetings, countryName, date) }
    }

    /** Returns the sessions of a meeting ordered by start time. */
    suspend fun sessionsFor(meetingKey: Int): Result<List<OpenF1Session>> {
        return loadList(
            key = "sessions_m$meetingKey",
            type = object : TypeToken<List<OpenF1Session>>() {}.type,
            immutable = false,
            ttlMs = SESSIONS_TTL_MS,
            persistWhen = { list -> allEnded(list) },
            readDiskFirst = true
        ) { api.sessions(meetingKey = meetingKey) }
            .map { list -> list.sortedBy { it.dateStart ?: "" } }
    }

    /** Returns a single session by key, or null when OpenF1 does not know it. */
    suspend fun session(sessionKey: Int): Result<OpenF1Session?> {
        return loadList(
            key = "session_$sessionKey",
            type = object : TypeToken<List<OpenF1Session>>() {}.type,
            immutable = false,
            ttlMs = SESSIONS_TTL_MS,
            persistWhen = { list -> allEnded(list) },
            readDiskFirst = true
        ) { api.sessions(sessionKey = sessionKey) }
            .map { it.firstOrNull() }
    }

    /** Returns the drivers entered in a session. */
    suspend fun drivers(sessionKey: Int): Result<List<OpenF1Driver>> =
        sessionData("drivers", sessionKey, object : TypeToken<List<OpenF1Driver>>() {}.type) {
            api.drivers(sessionKey)
        }

    /** Returns the classification of a session ordered by position (unclassified last). */
    suspend fun sessionResult(sessionKey: Int): Result<List<OpenF1SessionResult>> =
        sessionData("session_result", sessionKey, object : TypeToken<List<OpenF1SessionResult>>() {}.type) {
            api.sessionResult(sessionKey)
        }.map { list -> list.sortedBy { it.position ?: Int.MAX_VALUE } }

    /** Returns the starting grid of a race session ordered by grid slot. */
    suspend fun startingGrid(sessionKey: Int): Result<List<OpenF1StartingGrid>> =
        sessionData("starting_grid", sessionKey, object : TypeToken<List<OpenF1StartingGrid>>() {}.type) {
            api.startingGrid(sessionKey)
        }.map { list -> list.sortedBy { it.position ?: Int.MAX_VALUE } }

    /** Returns all tyre stints of a session. */
    suspend fun stints(sessionKey: Int): Result<List<OpenF1Stint>> =
        sessionData("stints", sessionKey, object : TypeToken<List<OpenF1Stint>>() {}.type) {
            api.stints(sessionKey)
        }

    /** Returns all pit lane visits of a session. */
    suspend fun pitStops(sessionKey: Int): Result<List<OpenF1Pit>> =
        sessionData("pit", sessionKey, object : TypeToken<List<OpenF1Pit>>() {}.type) {
            api.pit(sessionKey)
        }

    /** Returns all race control messages of a session in chronological order. */
    suspend fun raceControl(sessionKey: Int): Result<List<OpenF1RaceControl>> =
        sessionData("race_control", sessionKey, object : TypeToken<List<OpenF1RaceControl>>() {}.type) {
            api.raceControl(sessionKey)
        }

    /** Returns all team radio recordings of a session. */
    suspend fun teamRadio(sessionKey: Int): Result<List<OpenF1TeamRadio>> =
        sessionData("team_radio", sessionKey, object : TypeToken<List<OpenF1TeamRadio>>() {}.type) {
            api.teamRadio(sessionKey)
        }

    /** Returns all overtakes of a session. */
    suspend fun overtakes(sessionKey: Int): Result<List<OpenF1Overtake>> =
        sessionData("overtakes", sessionKey, object : TypeToken<List<OpenF1Overtake>>() {}.type) {
            api.overtakes(sessionKey)
        }

    /** Returns lap timing for a session, optionally for a single driver. */
    suspend fun laps(sessionKey: Int, driverNumber: Int? = null): Result<List<OpenF1Lap>> =
        sessionData(
            "laps" + (driverNumber?.let { "_d$it" } ?: ""),
            sessionKey,
            object : TypeToken<List<OpenF1Lap>>() {}.type
        ) { api.laps(sessionKey, driverNumber) }

    /** Returns the weather samples of a session in chronological order. */
    suspend fun weather(sessionKey: Int): Result<List<OpenF1Weather>> =
        sessionData("weather", sessionKey, object : TypeToken<List<OpenF1Weather>>() {}.type) {
            api.weather(sessionKey)
        }

    /** Builds the race story (stints, pit stops, key moments, radio, overtakes) for a session. */
    suspend fun raceStory(sessionKey: Int): Result<RaceStory> = coroutineScope {
        val drivers = async { drivers(sessionKey) }
        val results = async { sessionResult(sessionKey) }
        val stints = async { stints(sessionKey) }
        val pits = async { pitStops(sessionKey) }
        val raceControl = async { raceControl(sessionKey) }
        val radio = async { teamRadio(sessionKey) }
        val overtakes = async { overtakes(sessionKey) }

        val all = listOf(drivers, results, stints, pits, raceControl, radio, overtakes).map { it.await() }
        if (all.all { it.isFailure }) {
            return@coroutineScope Result.failure(all.first().exceptionOrNull() ?: IllegalStateException("No data"))
        }

        val topTen = results.await().getOrDefault(emptyList())
            .filter { (it.position ?: 0) in 1..10 }
            .mapNotNull { it.driverNumber }
            .toSet()

        Result.success(
            RaceStoryBuilder.build(
                sessionKey = sessionKey,
                drivers = drivers.await().getOrDefault(emptyList()),
                stints = stints.await().getOrDefault(emptyList()),
                pits = pits.await().getOrDefault(emptyList()),
                raceControl = raceControl.await().getOrDefault(emptyList()),
                radio = radio.await().getOrDefault(emptyList()),
                overtakes = overtakes.await().getOrDefault(emptyList()),
                topTen = topTen
            )
        )
    }

    /** Returns the top three classified drivers of a session with driver details. */
    suspend fun sessionTopThree(sessionKey: Int): Result<List<SessionPodiumEntry>> = coroutineScope {
        val results = async { sessionResult(sessionKey) }
        val drivers = async { drivers(sessionKey) }
        results.await().map { list ->
            RaceStoryBuilder.topThree(list, drivers.await().getOrDefault(emptyList()))
        }
    }

    // Internal loading machinery.

    private suspend fun <T> sessionData(
        endpoint: String,
        sessionKey: Int,
        type: Type,
        fetch: suspend () -> Response<List<T>>
    ): Result<List<T>> {
        val ended = isSessionFinal(sessionKey)
        return loadList(
            key = "${endpoint}_s$sessionKey",
            type = type,
            immutable = ended,
            ttlMs = VOLATILE_TTL_MS,
            fetch = fetch
        )
    }

    private suspend fun isSessionFinal(sessionKey: Int): Boolean {
        // Serialised so that parallel getters for one session trigger a single lookup request.
        val session = sessionLookupMutex.withLock { session(sessionKey).getOrNull() } ?: return false
        return isFinal(session)
    }

    private fun isFinal(session: OpenF1Session): Boolean {
        val end = parseInstant(session.dateEnd) ?: return false
        return clock() - end.toEpochMilli() > IMMUTABLE_AFTER_MS
    }

    private fun allEnded(sessions: List<OpenF1Session>): Boolean =
        sessions.isNotEmpty() && sessions.all(::isFinal)

    /**
     * Loads a list through memory, disk and network. Immutable data is persisted once non-empty;
     * volatile data is persisted as an offline fallback and only when [persistWhen] allows it is
     * it served from disk before the network.
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> loadList(
        key: String,
        type: Type,
        immutable: Boolean,
        ttlMs: Long,
        persistWhen: (List<T>) -> Boolean = { immutable },
        readDiskFirst: Boolean = false,
        fetch: suspend () -> Response<List<T>>
    ): Result<List<T>> {
        val now = clock()
        memory[key]?.let { entry ->
            if (entry.immutable || now - entry.storedAt < ttlMs) return Result.success(entry.value as List<T>)
        }

        if (immutable || readDiskFirst) {
            val fromDisk = readDisk<T>(key, type, finalOnly = !immutable)
            if (fromDisk != null && (immutable || persistWhen(fromDisk))) {
                memory[key] = MemoryEntry(now, fromDisk, immutable = true)
                return Result.success(fromDisk)
            }
        }

        return when (val outcome = executeWithRetry(rateLimiter) { fetch() }) {
            is HttpOutcome.Success -> {
                val list = outcome.body.orEmpty()
                val final = list.isNotEmpty() && persistWhen(list)
                memory[key] = MemoryEntry(now, list, immutable = final)
                if (list.isNotEmpty()) writeDisk(key, list, final)
                Result.success(list)
            }
            HttpOutcome.NotFound -> {
                memory[key] = MemoryEntry(now, emptyList<T>(), immutable = false)
                Result.success(emptyList())
            }
            is HttpOutcome.Failure -> {
                Log.w(TAG, "OpenF1 request failed for $key: ${outcome.error.message}")
                readDisk<T>(key, type, finalOnly = false)?.let { return Result.success(it) }
                Result.failure(outcome.error)
            }
        }
    }

    private suspend fun <T> readDisk(key: String, type: Type, finalOnly: Boolean): List<T>? {
        val raw = diskCache.read(diskKey(key, final = true)) ?: if (finalOnly) null else diskCache.read(diskKey(key, final = false))
        raw ?: return null
        return try {
            gson.fromJson<List<T>>(raw, type)
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun writeDisk(key: String, value: List<*>, final: Boolean) {
        val json = try {
            gson.toJson(value)
        } catch (e: Exception) {
            return
        }
        diskCache.write(diskKey(key, final), json)
    }

    private fun diskKey(key: String, final: Boolean) = if (final) "final_$key" else "stale_$key"

    internal fun selectMeeting(meetings: List<OpenF1Meeting>, countryName: String?, date: LocalDate?): OpenF1Meeting? {
        val candidates = meetings.filter { it.isCancelled != true && it.meetingName?.contains("Testing", ignoreCase = true) != true }
        val wanted = countryName?.let(::normalizeCountry)

        val byCountry = if (wanted == null) {
            candidates
        } else {
            candidates.filter { meeting ->
                listOfNotNull(meeting.countryName, meeting.countryCode, meeting.location, meeting.circuitShortName)
                    .any { normalizeCountry(it) == wanted }
            }
        }

        val byDate = if (date == null) {
            byCountry
        } else {
            byCountry.filter { meeting ->
                val start = parseInstant(meeting.dateStart)?.atOffset(ZoneOffset.UTC)?.toLocalDate()
                val end = parseInstant(meeting.dateEnd)?.atOffset(ZoneOffset.UTC)?.toLocalDate() ?: start?.plusDays(3)
                start != null && end != null && !date.isBefore(start.minusDays(1)) && !date.isAfter(end.plusDays(1))
            }
        }

        val pool = byDate.ifEmpty { if (date != null && wanted != null) byCountry else byDate }
        val reference = (date ?: LocalDate.now(ZoneOffset.UTC)).toEpochDay()
        return pool.minByOrNull { meeting ->
            val start = parseInstant(meeting.dateStart)?.atOffset(ZoneOffset.UTC)?.toLocalDate()?.toEpochDay()
            if (start == null) Long.MAX_VALUE else kotlin.math.abs(start - reference)
        }
    }

    private fun normalizeCountry(name: String): String {
        val key = name.trim().lowercase()
        return COUNTRY_ALIASES[key] ?: key
    }

    companion object {
        private const val TAG = "OpenF1Repository"

        /** Delay after a session's scheduled end after which its data is treated as final. */
        const val IMMUTABLE_AFTER_MS = 2L * 60 * 60 * 1000
        private const val VOLATILE_TTL_MS = 60_000L
        private const val SESSIONS_TTL_MS = 10L * 60 * 1000
        private const val MEETINGS_TTL_MS = 60L * 60 * 1000

        /** Maps Jolpica and common short country names to the names OpenF1 uses (lower case). */
        private val COUNTRY_ALIASES = mapOf(
            "uae" to "united arab emirates",
            "abu dhabi" to "united arab emirates",
            "usa" to "united states",
            "us" to "united states",
            "united states of america" to "united states",
            "uk" to "united kingdom",
            "great britain" to "united kingdom",
            "britain" to "united kingdom",
            "korea" to "korea",
            "south korea" to "korea",
            "holland" to "netherlands",
            "the netherlands" to "netherlands"
        )

        internal fun parseInstant(value: String?): Instant? {
            if (value.isNullOrBlank()) return null
            return try {
                OffsetDateTime.parse(value).toInstant()
            } catch (_: Exception) {
                try {
                    Instant.parse(value)
                } catch (_: Exception) {
                    try {
                        java.time.LocalDateTime.parse(value).toInstant(ZoneOffset.UTC)
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }
    }
}
