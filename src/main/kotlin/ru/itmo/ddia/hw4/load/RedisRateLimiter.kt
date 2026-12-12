package ru.itmo.ddia.hw4.load

fun interface RedisScriptEvaluator {
    fun evaluate(script: String, keys: List<String>, arguments: List<String>): Long
}

data class RateLimitDecision(
    val allowed: Boolean,
    val current: Long,
)

class RedisRateLimiter(
    private val limit: Long,
    private val windowSeconds: Long,
    private val keyPrefix: String,
    private val evaluator: RedisScriptEvaluator,
) {
    init {
        require(limit > 0) { "limit must be positive" }
        require(windowSeconds > 0) { "windowSeconds must be positive" }
        require(keyPrefix.isNotBlank()) { "keyPrefix must not be blank" }
    }

    fun tryAcquire(subject: String): RateLimitDecision {
        require(subject.isNotBlank()) { "subject must not be blank" }

        val current = evaluator.evaluate(
            SCRIPT,
            listOf("$keyPrefix:$subject"),
            listOf(windowSeconds.toString()),
        )
        return RateLimitDecision(allowed = current <= limit, current = current)
    }

    companion object {
        val SCRIPT: String =
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return current
            """.trimIndent()
    }
}