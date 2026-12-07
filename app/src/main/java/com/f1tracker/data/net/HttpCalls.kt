package com.f1tracker.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** Outcome of a single logical HTTP call after retries. */
sealed class HttpOutcome<out T> {
    /** The server answered 2xx; [body] may be null for empty responses. */
    data class Success<T>(val body: T?) : HttpOutcome<T>()

    /** The server answered 404, which the open data APIs use for "no results". */
    object NotFound : HttpOutcome<Nothing>()

    /** The call failed after all retries. */
    data class Failure(val error: Throwable) : HttpOutcome<Nothing>()
}

/**
 * Executes a Retrofit call with optional rate limiting and retries.
 *
 * Retries happen on HTTP 429, HTTP 5xx and I/O errors, with exponential backoff that honours a
 * numeric `Retry-After` header. Other HTTP errors fail immediately. Cancellation is propagated.
 */
suspend fun <T> executeWithRetry(
    rateLimiter: RequestRateLimiter? = null,
    maxAttempts: Int = 4,
    initialBackoffMs: Long = 1_000L,
    call: suspend () -> Response<T>
): HttpOutcome<T> {
    var lastError: Throwable = IOException("Request was not attempted")
    for (attempt in 0 until maxAttempts) {
        rateLimiter?.acquire()
        val backoff = initialBackoffMs shl attempt
        val response = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            lastError = e
            if (attempt < maxAttempts - 1) delay(backoff)
            continue
        } catch (e: Exception) {
            return HttpOutcome.Failure(e)
        }

        val code = response.code()
        when {
            response.isSuccessful -> return HttpOutcome.Success(response.body())
            code == 404 -> {
                response.errorBody()?.close()
                return HttpOutcome.NotFound
            }
            code == 429 || code >= 500 -> {
                val retryAfterMs = response.headers()["Retry-After"]?.trim()?.toLongOrNull()?.times(1_000L)
                response.errorBody()?.close()
                lastError = HttpException(response)
                if (attempt < maxAttempts - 1) delay(retryAfterMs?.coerceIn(500L, 30_000L) ?: backoff)
            }
            else -> {
                response.errorBody()?.close()
                return HttpOutcome.Failure(HttpException(response))
            }
        }
    }
    return HttpOutcome.Failure(lastError)
}
