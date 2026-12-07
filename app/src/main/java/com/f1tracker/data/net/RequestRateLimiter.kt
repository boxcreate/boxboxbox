package com.f1tracker.data.net

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Suspends callers so that no more than [maxRequests] requests start within any rolling
 * window of [windowMs] milliseconds. Waiting callers are served in arrival order.
 */
class RequestRateLimiter(
    private val maxRequests: Int,
    private val windowMs: Long = 1_000L,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    private val starts = ArrayDeque<Long>()

    /** Suspends until a request may start and records that start. */
    suspend fun acquire() {
        mutex.withLock {
            while (true) {
                val now = clock()
                while (starts.isNotEmpty() && now - starts.first() >= windowMs) {
                    starts.removeFirst()
                }
                if (starts.size < maxRequests) {
                    starts.addLast(now)
                    return
                }
                delay((windowMs - (now - starts.first())).coerceAtLeast(1L))
            }
        }
    }
}
