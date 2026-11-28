package ru.itmo.ddia.events.producer

import ru.itmo.ddia.events.config.Env

data class ProducerSettings(
    val bootstrapServers: String,
    val topic: String,
    val podId: String,
    val keyMode: KeyMode,
    val eventsPerSecond: Int,
    val poisonRate: Double,
) {
    init {
        require(eventsPerSecond in 1..1000) { "EVENTS_PER_SECOND must be in 1..1000" }
        require(poisonRate in 0.0..1.0) { "POISON_RATE must be in 0.0..1.0" }
    }

    companion object {
        fun fromEnv() =
            ProducerSettings(
                bootstrapServers = Env.required("KAFKA_BOOTSTRAP_SERVERS"),
                topic = Env.string("KAFKA_TOPIC", "events"),
                podId = Env.required("POD_ID"),
                keyMode = KeyMode.parse(Env.string("KEY_MODE", "user_id")),
                eventsPerSecond = Env.int("EVENTS_PER_SECOND", 10),
                poisonRate = Env.double("POISON_RATE", 0.02),
            )
    }
}

enum class KeyMode {
    USER_ID,
    NONE,
    ;

    companion object {
        fun parse(value: String): KeyMode =
            when (value.lowercase()) {
                "user_id" -> USER_ID
                "none" -> NONE
                else -> throw IllegalArgumentException("KEY_MODE must be user_id or none, got '$value'")
            }
    }
}