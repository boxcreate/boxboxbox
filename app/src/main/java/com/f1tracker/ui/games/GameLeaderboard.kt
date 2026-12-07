package com.f1tracker.ui.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.time.LocalDate
import java.time.ZoneOffset

/** One player's best on a leaderboard. Lower scores are better. */
data class LeaderboardEntry(
    val uid: String,
    val name: String,
    val score: Long,
    val timestamp: Long,
    /** Extra whole-number details a game stores with the score, such as a finishing position. */
    val extras: Map<String, Long> = emptyMap(),
)

/** What a leaderboard shows: still loading, the entries best first, or a failure. */
sealed interface LeaderboardState {
    object Loading : LeaderboardState
    data class Ready(val entries: List<LeaderboardEntry>) : LeaderboardState
    data class Failed(val message: String) : LeaderboardState
}

/**
 * An online leaderboard in the app's Realtime Database at [path], one entry per player keyed by
 * their id, ordered by `score` with the lowest first. The database rules accept a new score only
 * when it beats the player's stored one.
 */
class GameLeaderboard(val path: String) {

    private val ref = FirebaseDatabase.getInstance().getReference(path)

    /**
     * Listens to the best [limit] entries. [onUpdate] runs on the main thread with every change;
     * the returned function stops listening.
     */
    fun observeTop(limit: Int = 100, onUpdate: (LeaderboardState) -> Unit): () -> Unit {
        val query = ref.orderByChild(SCORE).limitToFirst(limit)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val entries = snapshot.children.mapNotNull { it.toEntry() }.sortedBy { it.score }
                onUpdate(LeaderboardState.Ready(entries))
            }

            override fun onCancelled(error: DatabaseError) {
                onUpdate(LeaderboardState.Failed(error.message))
            }
        }
        query.addValueEventListener(listener)
        return { query.removeEventListener(listener) }
    }

    /**
     * Saves [score] for [player] when it beats their stored best; [extras] are saved with it.
     * [onResult] reports whether the score was stored. A player without a name is not stored.
     */
    fun submit(
        player: GamePlayer.Profile,
        score: Long,
        extras: Map<String, Long> = emptyMap(),
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!player.hasName) {
            onResult(false)
            return
        }
        val entryRef = ref.child(player.uid)
        entryRef.get()
            .addOnSuccessListener { current ->
                val best = current.child(SCORE).getValue(Long::class.java)
                if (best != null && best <= score) {
                    onResult(false)
                    return@addOnSuccessListener
                }
                val value = buildMap<String, Any> {
                    put("name", player.name)
                    put(SCORE, score)
                    put("timestamp", System.currentTimeMillis())
                    put("uid", player.uid)
                    putAll(extras)
                }
                entryRef.setValue(value)
                    .addOnSuccessListener { onResult(true) }
                    .addOnFailureListener { onResult(false) }
            }
            .addOnFailureListener { onResult(false) }
    }

    /** Updates the player's name on their stored entry, if they have one. */
    fun rename(player: GamePlayer.Profile) {
        if (!player.hasName) return
        ref.child(player.uid).child("name").get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) ref.child(player.uid).child("name").setValue(player.name)
        }
    }

    private fun DataSnapshot.toEntry(): LeaderboardEntry? {
        val score = child(SCORE).getValue(Long::class.java) ?: return null
        val extras = children
            .filter { it.key !in BaseFields }
            .mapNotNull { child -> child.getValue(Long::class.java)?.let { child.key!! to it } }
            .toMap()
        return LeaderboardEntry(
            uid = child("uid").getValue(String::class.java) ?: key.orEmpty(),
            name = child("name").getValue(String::class.java).orEmpty(),
            score = score,
            timestamp = child("timestamp").getValue(Long::class.java) ?: 0L,
            extras = extras,
        )
    }

    companion object {
        private const val SCORE = "score"
        private val BaseFields = setOf("name", SCORE, "timestamp", "uid")

        /** Pit stop: every stop ever, by stationary time in milliseconds. */
        val PitStop = GameLeaderboard("pitstop/leaderboard")

        /** Strategy: one board per race day (UTC), by total race time in milliseconds. */
        fun strategyDay(day: LocalDate = LocalDate.now(ZoneOffset.UTC)) = GameLeaderboard("strategy/daily/$day")
    }
}

/** The live top of [leaderboard] while the caller is in composition. */
@Composable
fun rememberLeaderboard(leaderboard: GameLeaderboard, limit: Int = 100): State<LeaderboardState> {
    val state = remember(leaderboard.path) { mutableStateOf<LeaderboardState>(LeaderboardState.Loading) }
    DisposableEffect(leaderboard.path, limit) {
        val stop = leaderboard.observeTop(limit) { state.value = it }
        onDispose { stop() }
    }
    return state
}
