package com.f1tracker.data.live

import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Live timing for the current session.
 *
 * Connects to F1's official hub and keeps a merged JSON state per topic, published as
 * [LiveTimingState] at most every [PUBLISH_INTERVAL_MS]. Dropped connections are re-established
 * with exponential backoff and a watchdog reconnects when a running session stops producing
 * updates. After [MAX_OFFICIAL_FAILURES] consecutive failed attempts the PlanetF1 leaderboard
 * ([SignalRLiveTimingClient]) is used instead, and the official hub is retried every
 * [OFFICIAL_RETRY_INTERVAL_MS].
 */
@Singleton
class LiveTimingRepository @Inject constructor(
    private val httpClient: OkHttpClient,
    private val fallbackClient: SignalRLiveTimingClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val storeLock = Any()
    private val store = LiveTopicStore()
    private val pendingUpdates = ArrayList<Pair<String, JsonElement>>()
    private var snapshotApplied = false

    private val _state = MutableStateFlow(LiveTimingState())

    /** Latest session state from the active source. */
    val state: StateFlow<LiveTimingState> = _state.asStateFlow()

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)

    /** Connection status of the active source. */
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _source = MutableStateFlow(LiveTimingSource.OFFICIAL)

    /** Source currently feeding [state]. */
    val source: StateFlow<LiveTimingSource> = _source.asStateFlow()

    private val _clockRemainingMs = MutableStateFlow<Long?>(null)

    /** Remaining session time in milliseconds, refreshed every second while connected. */
    val clockRemainingMs: StateFlow<Long?> = _clockRemainingMs.asStateFlow()

    private val publishRequests = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var wanted = false
    @Volatile private var generation = 0
    @Volatile private var lastMessageAtMs = 0L
    @Volatile private var serverOffsetMs = 0L

    private var connectionJob: Job? = null
    private var publisherJob: Job? = null
    private var tickerJob: Job? = null
    private var fallbackJobs: List<Job> = emptyList()
    private var fallbackStartedHere = false

    /** Screens currently holding the connection through [connect]. */
    private var clients = 0

    /**
     * Starts streaming for one more screen. Every call must be balanced by [disconnect]; the
     * connection stays open while any screen holds it.
     */
    @Synchronized
    fun connect() {
        clients++
        startStreaming()
    }

    /** Releases one screen's hold; streaming stops when no screen holds the connection. */
    @Synchronized
    fun disconnect() {
        clients = (clients - 1).coerceAtLeast(0)
        if (clients == 0) stopStreaming()
    }

    /** Drops the current connection and opens a new one, keeping every screen's hold. */
    @Synchronized
    fun reconnect() {
        stopStreaming()
        if (clients > 0) startStreaming()
    }

    @Synchronized
    private fun startStreaming() {
        if (wanted && connectionJob?.isActive == true) return
        wanted = true
        if (publisherJob?.isActive != true) publisherJob = scope.launch { publishLoop() }
        if (tickerJob?.isActive != true) tickerJob = scope.launch { clockLoop() }
        connectionJob = scope.launch { officialLoop() }
    }

    /** Stops streaming and releases every connection. The last state is kept. */
    @Synchronized
    private fun stopStreaming() {
        wanted = false
        synchronized(storeLock) { generation++ }
        connectionJob?.cancel()
        connectionJob = null
        tickerJob?.cancel()
        tickerJob = null
        stopFallback()
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
    }

    // Official hub.

    private suspend fun officialLoop() {
        // Each loop owns its client so that a loop being cancelled cannot close a newer connection.
        val official = OfficialLiveTimingClient(httpClient)
        try {
            runOfficialLoop(official)
        } finally {
            official.disconnect()
        }
    }

    private suspend fun runOfficialLoop(official: OfficialLiveTimingClient) {
        var failures = 0
        while (coroutineContext.isActive && wanted) {
            val attempt = synchronized(storeLock) {
                generation++
                snapshotApplied = false
                pendingUpdates.clear()
                generation
            }
            val closed = CompletableDeferred<Throwable?>()
            if (_source.value == LiveTimingSource.OFFICIAL) {
                _connectionStatus.value =
                    if (_state.value.isEmpty && failures == 0) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING
            }

            val snapshot = try {
                official.connect(listenerFor(attempt, closed))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Official hub connection failed: ${e.message}")
                null
            }

            if (snapshot == null) {
                failures++
                if (failures >= MAX_OFFICIAL_FAILURES) {
                    startFallback()
                    delay(OFFICIAL_RETRY_INTERVAL_MS)
                } else {
                    delay(backoffMs(failures))
                }
                continue
            }

            failures = 0
            if (!wanted) return
            stopFallback()
            _source.value = LiveTimingSource.OFFICIAL
            applySnapshot(attempt, snapshot)
            _connectionStatus.value = ConnectionStatus.CONNECTED
            Log.d(TAG, "Official hub connected with ${snapshot.size()} topics")

            awaitDisconnect(closed)
            official.disconnect()
            if (!wanted) return
            // Once the session has ended and F1 has written its archive, nothing more will come
            // over the live hub, so the connection is not reopened.
            val last = _state.value
            if (last.archiveComplete &&
                (last.sessionStatus == LiveSessionStatus.FINALISED || last.sessionStatus == LiveSessionStatus.ENDS)
            ) {
                Log.d(TAG, "Session archived; not reconnecting")
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                return
            }
            _connectionStatus.value = ConnectionStatus.RECONNECTING
            delay(RECONNECT_AFTER_DROP_MS)
        }
    }

    private fun listenerFor(attempt: Int, closed: CompletableDeferred<Throwable?>) =
        object : OfficialLiveTimingClient.Listener {
            override fun onFeed(topic: String, data: JsonElement, timestamp: String?) {
                val now = System.currentTimeMillis()
                lastMessageAtMs = now
                LiveTimingMapper.parseFeedInstant(timestamp)?.let { serverOffsetMs = it.toEpochMilli() - now }
                synchronized(storeLock) {
                    if (attempt != generation) return
                    if (snapshotApplied) {
                        store.applyUpdate(topic, data)
                    } else {
                        pendingUpdates += topic to data
                    }
                }
                publishRequests.trySend(Unit)
            }

            override fun onClosed(error: Throwable?) {
                if (error != null) Log.w(TAG, "Official hub closed: ${error.message}")
                closed.complete(error)
            }
        }

    private fun applySnapshot(attempt: Int, snapshot: JsonObject) {
        synchronized(storeLock) {
            if (attempt != generation) return
            store.applySnapshot(snapshot)
            pendingUpdates.forEach { (topic, data) -> store.applyUpdate(topic, data) }
            pendingUpdates.clear()
            snapshotApplied = true
        }
        lastMessageAtMs = System.currentTimeMillis()
        publishRequests.trySend(Unit)
    }

    /** Suspends until the connection closes or a running session stalls. */
    private suspend fun awaitDisconnect(closed: CompletableDeferred<Throwable?>) {
        while (wanted) {
            withTimeoutOrNull(WATCHDOG_INTERVAL_MS) { closed.await() }
            if (closed.isCompleted) return
            val live = _state.value.sessionStatus.isLive
            val silentFor = System.currentTimeMillis() - lastMessageAtMs
            if (live && silentFor > STALL_TIMEOUT_MS) {
                Log.w(TAG, "No live timing updates for ${silentFor / 1000}s; reconnecting")
                return
            }
        }
    }

    private suspend fun publishLoop() {
        for (request in publishRequests) {
            if (_source.value == LiveTimingSource.OFFICIAL) {
                val next = synchronized(storeLock) {
                    if (!snapshotApplied) null else LiveTimingMapper.map(store, serverOffsetMs)
                }
                if (next != null) _state.value = withDriverEvents(withPitLaneHistory(next))
            }
            delay(PUBLISH_INTERVAL_MS)
        }
    }

    /** Pit lane times seen this session, keyed by car and lap, in the order they arrived. */
    private val pitLaneHistory = LinkedHashMap<String, PitLaneTime>()
    private var pitLaneSessionKey: Int? = null

    /**
     * The feed deletes each pit lane time about 15 seconds after the car leaves the pit lane, so
     * the times are kept here for the rest of the session.
     */
    private fun withPitLaneHistory(state: LiveTimingState): LiveTimingState {
        val sessionKey = state.session?.sessionKey
        if (sessionKey != pitLaneSessionKey) {
            pitLaneHistory.clear()
            pitLaneSessionKey = sessionKey
        }
        state.pitLaneTimes.forEach { time ->
            pitLaneHistory["${time.racingNumber}|${time.lap ?: time.duration}"] = time
        }
        return if (pitLaneHistory.size == state.pitLaneTimes.size) state else state.copy(pitLaneTimes = pitLaneHistory.values.toList())
    }

    private val driverEvents = ArrayList<DriverEvent>()
    private var previousState: LiveTimingState? = null

    /**
     * Compares each published state with the previous one and records what happened to each car:
     * single-place passes between two cars on track, pit entries and exits, and a new fastest lap.
     * Times are server times, so they line up with team radio captures.
     */
    private fun withDriverEvents(state: LiveTimingState): LiveTimingState {
        val previous = previousState
        previousState = state
        if (previous == null || previous.session?.sessionKey != state.session?.sessionKey) {
            driverEvents.clear()
            return state.copy(driverEvents = emptyList())
        }
        val now = System.currentTimeMillis() + serverOffsetMs
        val before = previous.drivers.associateBy { it.racingNumber }
        val after = state.drivers.associateBy { it.racingNumber }
        val onTrack = { d: LiveTimingDriver -> !d.inPit && !d.pitOut && !d.retired && !d.stopped }
        val added = ArrayList<DriverEvent>()
        state.drivers.forEach { driver ->
            val old = before[driver.racingNumber] ?: return@forEach
            val oldPosition = old.position
            val newPosition = driver.position
            if (oldPosition != null && newPosition != null && newPosition == oldPosition - 1 && onTrack(driver) && onTrack(old)) {
                val passed = state.drivers.firstOrNull { other ->
                    other.position == oldPosition && before[other.racingNumber]?.position == newPosition && onTrack(other)
                }
                if (passed != null) {
                    val lap = (driver.numberOfLaps ?: 0) + 1
                    added += DriverEvent(driver.racingNumber, now, DriverEventKind.PASSED, passed.code, lap, newPosition)
                    added += DriverEvent(passed.racingNumber, now, DriverEventKind.PASSED_BY, driver.code, lap, oldPosition)
                }
            }
            if (driver.inPit && !old.inPit) added += DriverEvent(driver.racingNumber, now, DriverEventKind.PIT_IN)
            if (driver.pitOut && !old.pitOut) added += DriverEvent(driver.racingNumber, now, DriverEventKind.PIT_OUT)
            if (driver.bestLapRank == 1 && old.bestLapRank != 1 && after.size > 1) {
                added += DriverEvent(driver.racingNumber, now, DriverEventKind.FASTEST_LAP)
            }
        }
        if (added.isEmpty() && driverEvents.isEmpty()) return state
        driverEvents += added
        if (driverEvents.size > MAX_DRIVER_EVENTS) driverEvents.subList(0, driverEvents.size - MAX_DRIVER_EVENTS).clear()
        return state.copy(driverEvents = driverEvents.toList())
    }

    private suspend fun clockLoop() {
        while (coroutineContext.isActive) {
            _clockRemainingMs.value = _state.value.clock?.remainingMs()
            delay(CLOCK_TICK_MS)
        }
    }

    // PlanetF1 fallback.

    @Synchronized
    private fun startFallback() {
        if (fallbackJobs.any { it.isActive } || !wanted) return
        Log.w(TAG, "Switching to the PlanetF1 fallback feed")
        _source.value = LiveTimingSource.PLANETF1
        if (fallbackClient.connectionStatus.value == ConnectionStatus.DISCONNECTED) {
            fallbackStartedHere = true
            fallbackClient.connect()
        }
        val rows = scope.launch {
            combine(
                fallbackClient.liveDrivers,
                fallbackClient.sessionName,
                fallbackClient.currentLap,
                fallbackClient.totalLaps
            ) { drivers, name, lap, total -> LiveTimingMapper.fromPlanetF1(drivers, name, lap, total) }
                .collect { mapped -> if (_source.value == LiveTimingSource.PLANETF1) _state.value = mapped }
        }
        val status = scope.launch {
            fallbackClient.connectionStatus.collect { value ->
                if (_source.value == LiveTimingSource.PLANETF1) _connectionStatus.value = value
            }
        }
        fallbackJobs = listOf(rows, status)
    }

    @Synchronized
    private fun stopFallback() {
        if (fallbackJobs.isEmpty()) return
        fallbackJobs.forEach { it.cancel() }
        fallbackJobs = emptyList()
        if (fallbackStartedHere) fallbackClient.disconnect()
        fallbackStartedHere = false
    }

    private fun backoffMs(failures: Int): Long =
        (INITIAL_BACKOFF_MS shl (failures - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)

    private companion object {
        const val TAG = "LiveTimingRepository"
        private const val MAX_DRIVER_EVENTS = 600
        const val MAX_OFFICIAL_FAILURES = 3
        const val INITIAL_BACKOFF_MS = 2_000L
        const val MAX_BACKOFF_MS = 30_000L
        const val RECONNECT_AFTER_DROP_MS = 1_000L
        const val OFFICIAL_RETRY_INTERVAL_MS = 3L * 60 * 1000
        const val WATCHDOG_INTERVAL_MS = 15_000L
        const val STALL_TIMEOUT_MS = 60_000L
        const val PUBLISH_INTERVAL_MS = 400L
        const val CLOCK_TICK_MS = 1_000L
    }
}
