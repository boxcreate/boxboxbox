package com.f1tracker.data.wikipedia

import android.content.Context
import android.util.Log
import com.f1tracker.data.cache.JsonDiskCache
import com.f1tracker.data.models.Circuit
import com.f1tracker.data.net.HttpOutcome
import com.f1tracker.data.net.executeWithRetry
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Short encyclopaedia summary of a page. */
data class WikiSummary(
    val title: String,
    val description: String?,
    /** Plain-text introduction. */
    val extract: String,
    val thumbnailUrl: String?,
    val imageUrl: String?,
    val pageUrl: String?,
    val latitude: Double?,
    val longitude: Double?
)

/** Wikipedia page summaries, cached on disk for [FRESH_MS] and reused offline when stale. */
@Singleton
class WikipediaRepository @Inject constructor(
    private val api: WikipediaApi,
    private val gson: Gson,
    @ApplicationContext context: Context
) {
    private val diskCache = JsonDiskCache(File(context.cacheDir, "wikipedia"))
    private val memory = ConcurrentHashMap<String, WikiSummary>()

    /** Returns the summary of the article for a Jolpica circuit, or null when none is found. */
    suspend fun circuitSummary(circuit: Circuit): Result<WikiSummary?> {
        val title = articleTitleForCircuit(circuit.circuitId, circuit.url) ?: return Result.success(null)
        return summary(title)
    }

    /** Returns the summary of the article with [title] (spaces or underscores), or null when missing. */
    suspend fun summary(title: String): Result<WikiSummary?> {
        val normalized = title.trim().replace(' ', '_')
        if (normalized.isEmpty()) return Result.success(null)
        memory[normalized]?.let { return Result.success(it) }

        val key = "summary_$normalized"
        diskCache.read(key, maxAgeMs = FRESH_MS)?.let(::decode)?.let {
            memory[normalized] = it
            return Result.success(it)
        }

        return when (val outcome = executeWithRetry(maxAttempts = 3) { api.summary(normalized) }) {
            is HttpOutcome.Success -> {
                val summary = outcome.body?.let(::toSummary)
                if (summary != null) {
                    memory[normalized] = summary
                    diskCache.write(key, gson.toJson(summary))
                }
                Result.success(summary)
            }
            HttpOutcome.NotFound -> Result.success(null)
            is HttpOutcome.Failure -> {
                Log.w(TAG, "Summary for $normalized failed: ${outcome.error.message}")
                diskCache.read(key)?.let(::decode)?.let { Result.success(it) } ?: Result.failure(outcome.error)
            }
        }
    }

    private fun decode(raw: String): WikiSummary? =
        runCatching { gson.fromJson(raw, WikiSummary::class.java) }.getOrNull()?.takeIf { it.extract.isNotBlank() }

    private fun toSummary(dto: WikipediaSummaryDto): WikiSummary? {
        if (dto.type == "disambiguation") return null
        val extract = dto.extract?.takeIf { it.isNotBlank() } ?: return null
        return WikiSummary(
            title = dto.title.orEmpty(),
            description = dto.description,
            extract = extract,
            thumbnailUrl = dto.thumbnail?.source,
            imageUrl = dto.originalImage?.source,
            pageUrl = dto.contentUrls?.mobile?.page ?: dto.contentUrls?.desktop?.page,
            latitude = dto.coordinates?.lat,
            longitude = dto.coordinates?.lon
        )
    }

    companion object {
        private const val TAG = "WikipediaRepository"
        private const val FRESH_MS = 7L * 24 * 60 * 60 * 1000

        /**
         * Article titles for circuits whose Jolpica URL points to a race article or section
         * rather than the circuit article. Keys are Jolpica circuit ids.
         */
        private val CIRCUIT_TITLE_OVERRIDES = mapOf(
            "vegas" to "Las_Vegas_Strip_Circuit"
        )

        /** Returns the article title for a circuit from the override table or its Wikipedia URL. */
        fun articleTitleForCircuit(circuitId: String?, url: String?): String? =
            circuitId?.let { CIRCUIT_TITLE_OVERRIDES[it] } ?: url?.let(::titleFromUrl)

        /** Extracts the decoded article title from a URL such as https://en.wikipedia.org/wiki/Monza_Circuit. */
        fun titleFromUrl(url: String): String? {
            val marker = "/wiki/"
            val index = url.indexOf(marker)
            if (index < 0) return null
            val raw = url.substring(index + marker.length).substringBefore('#').substringBefore('?')
            if (raw.isBlank()) return null
            return try {
                URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
            } catch (_: Exception) {
                raw
            }
        }
    }
}
