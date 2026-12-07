package com.f1tracker.ui.redesign.live

import com.f1tracker.data.live.LiveRaceHistory
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import com.f1tracker.data.live.RadioSpeech
import com.f1tracker.data.live.TeamRadioAnalyzer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.live.LiveTimingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State holder of the Live screen.
 *
 * The screen reports its visibility through [onVisible] and [onHidden]: the repository connects
 * when the screen starts, stays connected while the user switches tabs inside Live, and
 * disconnects [DISCONNECT_GRACE_MS] after the screen stops (app in background or another
 * destination selected). The grace period absorbs configuration changes and quick returns without
 * a fresh negotiation and snapshot.
 */
@HiltViewModel
class LiveViewModel @Inject constructor(
    private val repository: LiveTimingRepository,
    private val radioAnalyzer: TeamRadioAnalyzer,
    raceHistory: LiveRaceHistory,
) : ViewModel() {

    /** Speech analysis of each team radio clip by URL; filled in the background as clips arrive. */
    private val radioSpeech = MutableStateFlow<Map<String, RadioSpeech>>(emptyMap())

    init {
        // Lap history for the Analysis and Tyres pages is recorded from the moment Live opens.
        raceHistory.start()
        // Analyses each new clip once: clips without speech are hidden and playback is trimmed
        // to the spoken part.
        viewModelScope.launch {
            repository.state
                .map { state -> state.teamRadio.map { it.url } }
                .distinctUntilChanged()
                .collect { urls ->
                    urls.filter { it !in radioSpeech.value }.forEach { url ->
                        launch {
                            radioAnalyzer.analyze(url)?.let { speech -> radioSpeech.update { it + (url to speech) } }
                        }
                    }
                }
        }
    }

    private var connected = false
    private var disconnectJob: Job? = null

    /** UI state derived from the live timing state; mapping runs on a background dispatcher. */
    val uiState: StateFlow<LiveUiState> = combine(
        repository.state,
        repository.connectionStatus,
        repository.source,
        radioSpeech,
    ) { state, connection, source, speech -> withRadioSpeech(LiveUiMapper.map(state, connection, source), speech) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LiveUiState())

    /** Remaining session time, refreshed every second while connected. */
    val clockRemainingMs: StateFlow<Long?> = repository.clockRemainingMs

    private val selectedDriver = MutableStateFlow<String?>(null)

    /** Racing number of the driver whose detail sheet is open, or null. */
    val selectedDriverNumber: StateFlow<String?> = selectedDriver

    /** Detail of the selected driver, updated with every live update while the sheet is open. */
    val driverDetail: StateFlow<DriverDetailUi?> = combine(repository.state, selectedDriver) { state, number ->
        number?.let { LiveUiMapper.detail(state, it) }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Called when the Live screen becomes visible. */
    fun onVisible() {
        disconnectJob?.cancel()
        disconnectJob = null
        if (!connected) {
            connected = true
            repository.connect()
        }
    }

    /** Called when the Live screen stops being visible. */
    fun onHidden() {
        if (!connected || disconnectJob?.isActive == true) return
        disconnectJob = viewModelScope.launch {
            delay(DISCONNECT_GRACE_MS)
            connected = false
            repository.disconnect()
        }
    }

    /** Drops the current connection and starts a new one. */
    fun retry() {
        disconnectJob?.cancel()
        disconnectJob = null
        if (connected) {
            repository.reconnect()
        } else {
            connected = true
            repository.connect()
        }
    }

    /** Opens the detail sheet for [racingNumber], or closes it when null. */
    fun selectDriver(racingNumber: String?) {
        selectedDriver.value = racingNumber
    }

    override fun onCleared() {
        disconnectJob?.cancel()
        if (connected) {
            connected = false
            repository.disconnect()
        }
    }

    /** Keeps only clips known to contain speech and attaches their spoken range. */
    private fun withRadioSpeech(ui: LiveUiState, speech: Map<String, RadioSpeech>): LiveUiState {
        val radio = ui.messages.radio.mapNotNull { clip ->
            val result = speech[clip.url] ?: return@mapNotNull null
            if (!result.hasSpeech) return@mapNotNull null
            clip.copy(speechStartMs = result.speechStartMs, speechEndMs = result.speechEndMs)
        }
        return ui.copy(messages = ui.messages.copy(radio = radio))
    }

    private companion object {
        const val DISCONNECT_GRACE_MS = 5_000L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
