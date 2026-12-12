package ru.itmo.ddia.hw4.load

import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import redis.clients.jedis.JedisPooled

object RedisLoadApp {
    fun run() {
        val settings = RedisLoadSettings.fromEnv()
        JedisPooled(settings.host, settings.port).use { redis ->
            when (settings.scenario) {
                "rate_limiter" -> runRateLimiter(settings, redis)
                else -> throw IllegalArgumentException("Redis scenario '${settings.scenario}' is not implemented")
            }
        }
    }

    private fun runRateLimiter(settings: RedisLoadSettings, redis: JedisPooled) {
        val runId = UUID.randomUUID().toString()
        val limiter = RedisRateLimiter(
            limit = settings.rateLimit,
            windowSeconds = settings.rateWindowSeconds,
            keyPrefix = "ddia:hw4:rate-limiter:$runId",
        ) { script, keys, arguments ->
            (redis.eval(script, keys, arguments) as Number).toLong()
        }
        val allowed = AtomicLong()
        val rejected = AtomicLong()
        val result = LoadRunner(settings.load).run { _, sequence ->
            val decision = limiter.tryAcquire("user-${sequence % settings.rateUsers}")
            if (decision.allowed) {
                allowed.incrementAndGet()
            } else {
                rejected.incrementAndGet()
            }
        }

        println(
            "Redis load: scenario=${settings.scenario}, run_id=$runId, requested=${result.requested}, " +
                "succeeded=${result.succeeded}, failed=${result.failed}, " +
                "duration_ms=${result.durationNanos / 1_000_000}, ops_per_second=${result.operationsPerSecond}",
        )
        println(
            "Rate limiter: limit=${settings.rateLimit}, window_seconds=${settings.rateWindowSeconds}, " +
                "users=${settings.rateUsers}, allowed=${allowed.get()}, rejected=${rejected.get()}",
        )
        result.failures.take(10).forEach { println("Failure: ${it.message}") }
    }
}