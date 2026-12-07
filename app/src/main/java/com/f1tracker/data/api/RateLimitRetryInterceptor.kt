package com.f1tracker.data.api

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Retries GET requests that a server rejects with HTTP 429 (Too Many Requests).
 *
 * The wait before each retry is the server's `Retry-After` value when it is given in seconds,
 * otherwise 1, 2 and then 4 seconds. Waits are capped at [maxWaitMs]. After [maxRetries] retries the
 * last response is returned to the caller unchanged.
 */
class RateLimitRetryInterceptor(
    private val maxRetries: Int = 3,
    private val maxWaitMs: Long = 8_000L,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        var response = chain.proceed(request)
        if (request.method != "GET") return response
        var attempt = 0
        while (response.code == 429 && attempt < maxRetries) {
            val retryAfterMs = response.header("Retry-After")?.trim()?.toLongOrNull()?.times(1_000L)
            val waitMs = (retryAfterMs ?: (1_000L shl attempt)).coerceIn(250L, maxWaitMs)
            response.close()
            try {
                Thread.sleep(waitMs)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException("Interrupted while waiting to retry ${request.url}")
            }
            attempt++
            response = chain.proceed(request)
        }
        return response
    }
}
