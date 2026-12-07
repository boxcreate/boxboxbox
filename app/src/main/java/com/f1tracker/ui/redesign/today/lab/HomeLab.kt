package com.f1tracker.ui.redesign.today.lab



import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf

/** The data Home shows in the design lab: the real feed, or a recorded moment of a race weekend. */
enum class HomeLabState(val label: String, val key: String) {
    Real("Real data", "real"),
    RaceDay("Race day", "raceday"),
    Live("Live", "live"),
    Flag("Chequered flag", "flag"),
    SeasonOver("Season over", "offseason"),
    RaceCards("2027 race cards", "racecards"),
}

/**
 * The hidden design lab: which data Home shows, the real feed or a recorded moment. A long press on
 * the wordmark opens its switcher; the `lab_state` intent extra sets it directly (a `lab_variant`
 * extra from older scripts is ignored). The choice survives restarts.
 */
object HomeLab {
    val state = mutableStateOf(HomeLabState.Real)

    /** When the state was picked; the clocks of recorded states run on from this moment. */
    val pickedAt = mutableLongStateOf(System.currentTimeMillis())

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val stored = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = stored
        state.value = HomeLabState.entries.firstOrNull { it.key == stored.getString(KEY_STATE, null) } ?: HomeLabState.Real
    }

    fun select(newState: HomeLabState) {
        if (newState != state.value) pickedAt.longValue = System.currentTimeMillis()
        state.value = newState
        prefs?.edit()?.putString(KEY_STATE, newState.key)?.apply()
    }

    /** Applies the `lab_state` extra; returns true when the intent carried a lab extra. */
    fun applyIntent(intent: Intent?): Boolean {
        val stateKey = intent?.getStringExtra(EXTRA_STATE)
        if (stateKey == null && intent?.getStringExtra(EXTRA_VARIANT) == null) return false
        val newState = HomeLabState.entries.firstOrNull { it.key == stateKey } ?: state.value
        // A repeated state restarts its clock, so screenshots of a recorded moment are repeatable.
        pickedAt.longValue = System.currentTimeMillis()
        select(newState)
        return true
    }

    private const val PREFS = "home_lab"
    private const val KEY_STATE = "state"
    const val EXTRA_VARIANT = "lab_variant"
    const val EXTRA_STATE = "lab_state"
}
