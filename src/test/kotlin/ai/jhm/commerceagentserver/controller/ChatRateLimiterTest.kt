package ai.jhm.commerceagentserver.controller

import org.junit.jupiter.api.Test
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ChatRateLimiterTest {
    @Test
    fun countsByMemberInRollingWindowAndRoundsUpRetryDelay() {
        val now = AtomicLong()
        val limiter = ChatRateLimiter(2, now::get)
        limiter.check(1001)
        now.set(1_000_000_000)
        limiter.check(1001)
        limiter.check(1002)
        now.set(59_999_999_999)
        assertEquals(1L, assertFailsWith<ChatRateExceeded> { limiter.check(1001) }.retrySeconds)
        now.incrementAndGet()
        limiter.check(1001)
        assertFailsWith<ChatRateExceeded> { limiter.check(1001) }
        now.set(61_000_000_000)
        limiter.check(1001)
    }

    @Test
    fun concurrentRequestsCannotExceedLimit() {
        val limiter = ChatRateLimiter(3)
        Executors.newFixedThreadPool(8).use { pool ->
            val futures = List(25) {
                pool.submit<Boolean> {
                    try {
                        limiter.check(1001)
                        true
                    } catch (_: ChatRateExceeded) {
                        false
                    }
                }
            }
            assertEquals(3, futures.count { it.get() })
        }
    }
}
