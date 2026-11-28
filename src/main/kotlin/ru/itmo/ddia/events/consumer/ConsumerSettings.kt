package ru.itmo.ddia.events.consumer

import ru.itmo.ddia.events.config.Env

data class ConsumerSettings(
    val bootstrapServers: String,
    val topic: String,
    val dltTopic: String,
    val groupId: String,
    val podId: String,
    val autoOffsetReset: String,
    val processingDelayMillis: Long,
    val jdbcUrl: String,
    val databaseUser: String,
    val databasePassword: String,
) {
    init {
        require(processingDelayMillis >= 0) { "PROCESSING_DELAY_MS must not be negative" }
    }

    companion object {
        fun fromEnv() =
            ConsumerSettings(
                bootstrapServers = Env.required("KAFKA_BOOTSTRAP_SERVERS"),
                topic = Env.string("KAFKA_TOPIC", "events"),
                dltTopic = Env.string("KAFKA_DLT_TOPIC", "events.dlt"),
                groupId = Env.string("CONSUMER_GROUP", "events-processor"),
                podId = Env.required("POD_ID"),
                // Deliberately no default: the reset policy will be chosen and explained together
                autoOffsetReset = Env.required("AUTO_OFFSET_RESET"),
                processingDelayMillis = Env.long("PROCESSING_DELAY_MS", 25),
                jdbcUrl = Env.required("POSTGRES_JDBC_URL"),
                databaseUser = Env.required("POSTGRES_USER"),
                databasePassword = Env.required("POSTGRES_PASSWORD"),
            )
    }
}