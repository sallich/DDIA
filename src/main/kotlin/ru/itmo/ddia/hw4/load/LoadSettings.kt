package ru.itmo.ddia.hw4.load

import ru.itmo.ddia.hw4.config.Env

data class LoadSettings(
    val operations: Long,
    val concurrency: Int,
) {
    init {
        require(operations > 0) { "operations must be positive" }
        require(concurrency > 0) { "concurrency must be positive" }
    }

    companion object {
        fun fromEnv(): LoadSettings =
            LoadSettings(
                operations = Env.long("LOAD_OPERATIONS", 5_000),
                concurrency = Env.int("LOAD_CONCURRENCY", 16),
            )
    }
}

data class RedisLoadSettings(
    val host: String,
    val port: Int,
    val scenario: String,
    val load: LoadSettings,
    val rateLimit: Long = 100,
    val rateWindowSeconds: Long = 60,
    val rateUsers: Int = 16,
) {
    init {
        require(host.isNotBlank()) { "host must not be blank" }
        require(port in 1..65535) { "port must be in 1..65535" }
        require(scenario in setOf("rate_limiter", "leaderboard", "lock")) {
            "scenario must be rate_limiter, leaderboard or lock"
        }
        require(rateLimit > 0) { "rateLimit must be positive" }
        require(rateWindowSeconds > 0) { "rateWindowSeconds must be positive" }
        require(rateUsers > 0) { "rateUsers must be positive" }
    }

    companion object {
        fun fromEnv(): RedisLoadSettings =
            RedisLoadSettings(
                host = Env.string("REDIS_HOST", "localhost"),
                port = Env.int("REDIS_PORT", 6379),
                scenario = Env.required("REDIS_SCENARIO"),
                load = LoadSettings.fromEnv(),
                rateLimit = Env.long("REDIS_RATE_LIMIT", 100),
                rateWindowSeconds = Env.long("REDIS_RATE_WINDOW_SECONDS", 60),
                rateUsers = Env.int("REDIS_RATE_USERS", 16),
            )
    }
}