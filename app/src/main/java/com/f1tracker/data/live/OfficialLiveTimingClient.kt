package com.f1tracker.data.live

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.microsoft.signalr.Action3
import com.microsoft.signalr.HubConnection
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.TransportEnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.rx3.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/**
 * Client for F1's official live timing SignalR Core hub.
 *
 * The hub accepts anonymous connections from residential networks. Its load balancer sets an
 * `AWSALB` affinity cookie on the negotiate response and requires it on the WebSocket request,
 * so negotiation is performed here with OkHttp and the SignalR client then connects directly
 * (`shouldSkipNegotiate`) to the WebSocket URL with the connection token and that cookie.
 *
 * One instance manages at most one connection at a time; callers must not run [connect]
 * concurrently on the same instance.
 */
class OfficialLiveTimingClient(
    private val httpClient: OkHttpClient,
    private val userAgent: String = DEFAULT_USER_AGENT
) {

    /** Receives feed updates and the end of the connection. Called on a SignalR thread. */
    interface Listener {
        /** A partial update for [topic]; [timestamp] is the server time of the update. */
        fun onFeed(topic: String, data: JsonElement, timestamp: String?)

        /** The connection ended; [error] is null for a normal close. */
        fun onClosed(error: Throwable?)
    }

    /** Result of a successful negotiate request. */
    internal data class Negotiation(val connectionToken: String, val cookieHeader: String)

    private var connection: HubConnection? = null

    /**
     * Negotiates, opens the WebSocket, subscribes to [TOPICS] and returns the Subscribe result,
     * a JSON object mapping each topic to its full state. Throws on any failure.
     */
    suspend fun connect(listener: Listener): JsonObject {
        disconnect()
        val negotiation = negotiate()

        val url = "$HUB_URL?id=" + URLEncoder.encode(negotiation.connectionToken, "UTF-8")
        val builder = HubConnectionBuilder.create(url)
            .withTransport(TransportEnum.WEBSOCKETS)
            .shouldSkipNegotiate(true)
            .withHeader("User-Agent", userAgent)
            .withHandshakeResponseTimeout(HANDSHAKE_TIMEOUT_MS)
            .withServerTimeout(SERVER_TIMEOUT_MS)
            .withKeepAliveInterval(KEEP_ALIVE_MS)
        if (negotiation.cookieHeader.isNotEmpty()) {
            builder.withHeader("Cookie", negotiation.cookieHeader)
        }
        val hub = builder.build()

        // Nullable class tokens: the hub may send JSON null for any argument.
        @Suppress("UNCHECKED_CAST")
        val stringType = String::class.java as Class<String?>
        @Suppress("UNCHECKED_CAST")
        val jsonType = JsonElement::class.java as Class<JsonElement?>
        hub.on(
            "feed",
            Action3<String?, JsonElement?, String?> { topic, data, timestamp ->
                if (topic != null && data != null) listener.onFeed(topic, data, timestamp)
            },
            stringType,
            jsonType,
            stringType
        )
        hub.onClosed { error -> listener.onClosed(error) }
        synchronized(this) { connection = hub }

        return try {
            withTimeout(CONNECT_TIMEOUT_MS) {
                hub.start().await()
                val result = hub.invoke(JsonElement::class.java, "Subscribe", TOPICS).await()
                when {
                    result.isJsonObject -> result.asJsonObject
                    result.isJsonPrimitive -> JsonParser.parseString(result.asString).asJsonObject
                    else -> throw IOException("Unexpected Subscribe result")
                }
            }
        } catch (e: Throwable) {
            disconnect()
            throw e
        }
    }

    /** Closes the current connection, if any, without waiting for the close handshake. */
    @Synchronized
    fun disconnect() {
        val hub = connection ?: return
        connection = null
        try {
            hub.stop().subscribe({}, {})
        } catch (_: Exception) {
            // The connection is being discarded; close errors carry no information.
        }
    }

    /** Performs the SignalR negotiate request and collects the load balancer cookies. */
    internal suspend fun negotiate(): Negotiation = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$HUB_URL/negotiate?negotiateVersion=1")
            .post(ByteArray(0).toRequestBody(null))
            .header("User-Agent", userAgent)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Live timing negotiate failed with HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            val json = JsonParser.parseString(body).asJsonObject
            val token = json.get("connectionToken")?.takeIf { it.isJsonPrimitive }?.asString
                ?: json.get("connectionId")?.takeIf { it.isJsonPrimitive }?.asString
                ?: throw IOException("Live timing negotiate returned no connection token")
            val cookies = response.headers("Set-Cookie")
                .map { it.substringBefore(';').trim() }
                .filter { it.contains('=') }
                .joinToString("; ")
            Negotiation(token, cookies)
        }
    }

    companion object {
        const val HUB_URL = "https://livetiming.formula1.com/signalrcore"
        const val DEFAULT_USER_AGENT = "BOXBOXBOX/2.0 (Android)"

        /** Topics requested with Subscribe. */
        val TOPICS: List<String> = listOf(
            "Heartbeat",
            "ExtrapolatedClock",
            "TopThree",
            "TimingStats",
            "TimingAppData",
            "WeatherData",
            "TrackStatus",
            "SessionStatus",
            "DriverList",
            "RaceControlMessages",
            "SessionInfo",
            "SessionData",
            "LapCount",
            "TimingData",
            "TeamRadio",
            "PitLaneTimeCollection",
            "TyreStintSeries",
            "LapSeries",
            "CurrentTyres",
            "TlaRcm",
            "AudioStreams",
            "WeatherDataSeries",
            "ArchiveStatus",
            "TimingDataF1"
        )

        private const val CONNECT_TIMEOUT_MS = 30_000L
        private const val HANDSHAKE_TIMEOUT_MS = 15_000L
        private const val SERVER_TIMEOUT_MS = 60_000L
        private const val KEEP_ALIVE_MS = 15_000L
    }
}
