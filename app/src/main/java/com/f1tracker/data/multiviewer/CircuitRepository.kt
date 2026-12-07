package com.f1tracker.data.multiviewer

import android.content.Context
import android.util.Log
import com.f1tracker.data.cache.JsonDiskCache
import com.f1tracker.data.net.HttpOutcome
import com.f1tracker.data.net.executeWithRetry
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Circuit maps from MultiViewer. Layouts are static per season, so each built geometry is cached
 * on disk without expiry. Circuit keys are the OpenF1 `circuit_key` values (Yas Marina 70, Lusail 150).
 */
@Singleton
class CircuitRepository @Inject constructor(
    private val api: MultiViewerApi,
    private val gson: Gson,
    @ApplicationContext context: Context
) {
    private val diskCache = JsonDiskCache(File(context.cacheDir, "circuits"))
    private val memory = ConcurrentHashMap<String, CircuitGeometry>()

    /**
     * Returns the map for [circuitKey] in [year]; when that season is not published, the most
     * recent layout from the previous [MAX_YEARS_BACK] seasons is used. Null when none exists.
     */
    suspend fun geometry(circuitKey: Int, year: Int): Result<CircuitGeometry?> {
        var firstError: Throwable? = null
        for (candidate in year downTo year - MAX_YEARS_BACK) {
            val key = "circuit_${circuitKey}_$candidate"
            memory[key]?.let { return Result.success(it) }

            diskCache.read(key)?.let { raw ->
                val cached = runCatching { gson.fromJson(raw, CircuitGeometry::class.java) }.getOrNull()
                if (cached != null && cached.outline.isNotEmpty()) {
                    memory[key] = cached
                    return Result.success(cached)
                }
            }

            // After a network failure only cached earlier seasons are considered.
            if (firstError != null) continue

            when (val outcome = executeWithRetry(maxAttempts = 2) { api.circuit(circuitKey, candidate) }) {
                is HttpOutcome.Success -> {
                    val geometry = outcome.body?.let { CircuitGeometryBuilder.build(it, circuitKey, candidate) }
                    if (geometry != null) {
                        memory[key] = geometry
                        diskCache.write(key, gson.toJson(geometry))
                        return Result.success(geometry)
                    }
                }
                HttpOutcome.NotFound -> Unit
                is HttpOutcome.Failure -> {
                    Log.w(TAG, "Circuit $circuitKey/$candidate failed: ${outcome.error.message}")
                    if (firstError == null) firstError = outcome.error
                }
            }
        }
        return firstError?.let { Result.failure(it) } ?: Result.success(null)
    }

    private companion object {
        const val TAG = "CircuitRepository"
        const val MAX_YEARS_BACK = 5
    }
}
