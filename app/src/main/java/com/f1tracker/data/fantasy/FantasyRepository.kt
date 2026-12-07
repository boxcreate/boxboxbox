package com.f1tracker.data.fantasy

import android.content.Context
import android.util.Log
import com.f1tracker.data.cache.JsonDiskCache
import com.f1tracker.data.net.HttpOutcome
import com.f1tracker.data.net.executeWithRetry
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A fantasy game asset: a driver or a constructor. */
data class FantasyPlayer(
    val id: String,
    val displayName: String,
    val fullName: String,
    /** Team of a driver; for a constructor, the constructor's own name. */
    val teamName: String,
    /** Three-letter code (driver TLA or constructor abbreviation). */
    val code: String?,
    /** Price in millions. */
    val price: Double,
    /** Price before the latest price change, in millions. */
    val previousPrice: Double?,
    /** Points scored in the latest game day. */
    val gamedayPoints: Double,
    /** Points scored across the season. */
    val overallPoints: Double,
    /** Share of fantasy teams that picked this asset, in percent. */
    val selectedPercentage: Double,
    val isConstructor: Boolean,
    val isActive: Boolean
)

/** Public F1 Fantasy prices, points and pick rates, cached for [TTL_MS] with an offline disk copy. */
@Singleton
class FantasyRepository @Inject constructor(
    private val api: FantasyApi,
    private val gson: Gson,
    @ApplicationContext context: Context
) {
    private val diskCache = JsonDiskCache(File(context.cacheDir, "fantasy"))
    private val mutex = Mutex()
    private var cached: Pair<Long, List<FantasyPlayer>>? = null

    /** Returns all drivers and constructors, sorted by overall points (highest first). */
    suspend fun players(forceRefresh: Boolean = false): Result<List<FantasyPlayer>> = mutex.withLock {
        val now = System.currentTimeMillis()
        cached?.let { (storedAt, list) ->
            if (!forceRefresh && now - storedAt < TTL_MS) return@withLock Result.success(list)
        }

        when (val outcome = executeWithRetry(maxAttempts = 3) { api.players() }) {
            is HttpOutcome.Success -> {
                val players = outcome.body?.data?.value.orEmpty().mapNotNull(::toPlayer)
                    .sortedByDescending { it.overallPoints }
                if (players.isNotEmpty()) {
                    cached = now to players
                    diskCache.write(DISK_KEY, gson.toJson(players))
                    return@withLock Result.success(players)
                }
                fallback() ?: Result.success(emptyList())
            }
            HttpOutcome.NotFound -> fallback() ?: Result.success(emptyList())
            is HttpOutcome.Failure -> {
                Log.w(TAG, "Fantasy feed failed: ${outcome.error.message}")
                fallback() ?: Result.failure(outcome.error)
            }
        }
    }

    private suspend fun fallback(): Result<List<FantasyPlayer>>? {
        cached?.let { return Result.success(it.second) }
        val raw = diskCache.read(DISK_KEY) ?: return null
        val list = runCatching {
            gson.fromJson<List<FantasyPlayer>>(raw, object : TypeToken<List<FantasyPlayer>>() {}.type)
        }.getOrNull() ?: return null
        return Result.success(list)
    }

    private fun toPlayer(dto: FantasyPlayerDto): FantasyPlayer? {
        val id = dto.playerId ?: return null
        val isConstructor = dto.positionName.equals("CONSTRUCTOR", ignoreCase = true)
        val name = dto.displayName ?: dto.fullName ?: return null
        return FantasyPlayer(
            id = id,
            displayName = name,
            fullName = dto.fullName ?: name,
            teamName = if (isConstructor) dto.fullName ?: name else dto.teamName.orEmpty(),
            code = dto.driverTla?.takeIf { it.isNotBlank() },
            price = dto.value ?: 0.0,
            previousPrice = dto.oldPlayerValue,
            gamedayPoints = dto.gamedayPoints?.toDoubleOrNull() ?: 0.0,
            overallPoints = dto.overallPoints?.toDoubleOrNull() ?: 0.0,
            selectedPercentage = dto.selectedPercentage?.toDoubleOrNull() ?: 0.0,
            isConstructor = isConstructor,
            isActive = dto.isActive != "0"
        )
    }

    private companion object {
        const val TAG = "FantasyRepository"
        const val TTL_MS = 10L * 60 * 1000
        const val DISK_KEY = "players"
    }
}
