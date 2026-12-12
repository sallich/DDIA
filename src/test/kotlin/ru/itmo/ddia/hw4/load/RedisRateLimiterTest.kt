package ru.itmo.ddia.hw4.load

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RedisRateLimiterTest {
    @Test
    fun `allows up to the limit and rejects later requests in the same window`() {
        val redis = FakeRedis()
        val limiter = RedisRateLimiter(
            limit = 2,
            windowSeconds = 60,
            keyPrefix = "test:rate-limiter",
            evaluator = redis,
        )

        assertEquals(RateLimitDecision(allowed = true, current = 1), limiter.tryAcquire("alice"))
        assertEquals(RateLimitDecision(allowed = true, current = 2), limiter.tryAcquire("alice"))
        assertEquals(RateLimitDecision(allowed = false, current = 3), limiter.tryAcquire("alice"))

        val key = "test:rate-limiter:alice"
        assertEquals(3, redis.counts[key])
        assertEquals(mapOf(key to 60L), redis.expirations)
    }

    @Test
    fun `keeps counters independent for different subjects`() {
        val redis = FakeRedis()
        val limiter = RedisRateLimiter(1, 30, "test:rate-limiter", redis)

        assertTrue(limiter.tryAcquire("alice").allowed)
        assertTrue(limiter.tryAcquire("bob").allowed)
        assertFalse(limiter.tryAcquire("alice").allowed)
        assertFalse(limiter.tryAcquire("bob").allowed)

        assertEquals(
            mapOf(
                "test:rate-limiter:alice" to 2L,
                "test:rate-limiter:bob" to 2L,
            ),
            redis.counts,
        )
    }

    @Test
    fun `script combines increment with expiration of a new counter`() {
        assertTrue(RedisRateLimiter.SCRIPT.contains("redis.call('INCR', KEYS[1])"))
        assertTrue(RedisRateLimiter.SCRIPT.contains("if current == 1 then"))
        assertTrue(RedisRateLimiter.SCRIPT.contains("redis.call('EXPIRE', KEYS[1], ARGV[1])"))
    }

    @Test
    fun `rejects invalid settings and blank subjects`() {
        val evaluator = RedisScriptEvaluator { _, _, _ -> 1 }

        assertFailsWith<IllegalArgumentException> { RedisRateLimiter(0, 60, "test", evaluator) }
        assertFailsWith<IllegalArgumentException> { RedisRateLimiter(1, 0, "test", evaluator) }
        assertFailsWith<IllegalArgumentException> { RedisRateLimiter(1, 60, " ", evaluator) }
        assertFailsWith<IllegalArgumentException> {
            RedisRateLimiter(1, 60, "test", evaluator).tryAcquire(" ")
        }
    }

    private class FakeRedis : RedisScriptEvaluator {
        val counts = mutableMapOf<String, Long>()
        val expirations = mutableMapOf<String, Long>()

        override fun evaluate(script: String, keys: List<String>, arguments: List<String>): Long {
            assertEquals(RedisRateLimiter.SCRIPT, script)
            val key = keys.single()
            val windowSeconds = arguments.single().toLong()
            val current = (counts[key] ?: 0) + 1
            counts[key] = current
            if (current == 1L) {
                expirations[key] = windowSeconds
            }
            return current
        }
    }
}