package ru.itmo.ddia.events.verify

import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import org.apache.kafka.common.serialization.StringDeserializer
import ru.itmo.ddia.events.EventJson
import ru.itmo.ddia.events.config.Env
import java.sql.DriverManager
import java.time.Duration
import java.time.OffsetDateTime
import java.util.Properties
import java.util.UUID

object VerifyApp {
    fun run() {
        // Login and timestamp must stay on the first line
        println("${Env.required("GITHUB_LOGIN")} ${OffsetDateTime.now()}")

        val jdbcUrl = Env.required("POSTGRES_JDBC_URL")
        val databaseUser = Env.required("POSTGRES_USER")
        val databasePassword = Env.required("POSTGRES_PASSWORD")
        val bootstrapServers = Env.required("KAFKA_BOOTSTRAP_SERVERS")
        val dltTopic = Env.string("KAFKA_DLT_TOPIC", "events.dlt")

        // Sink first, DLT second: a later sink row cannot reference a poison event missing from our DLT snapshot
        val sink = readSink(jdbcUrl, databaseUser, databasePassword)
        val deadLetters = readDeadLetters(bootstrapServers, dltTopic)
        val report = EventChecks.analyze(sink.events, deadLetters)

        println(
            "summary: users=${report.users.size}, users_with_seq_gaps=${report.usersWithGaps}, " +
                "missing_seq=${report.missingSequences}, dlt_events=${deadLetters.size}, " +
                "duplicates_discarded=${sink.duplicatesDiscarded}, order_violations=${report.orderViolations}",
        )
        report.users.forEach { user ->
            val gaps =
                user.missingSequences.joinToString(",") { range ->
                    if (range.first == range.last) "${range.first}" else "${range.first}..${range.last}"
                }.ifEmpty { "none" }
            val status = if (user.missingSequences.isEmpty()) "ok" else "seq_gaps"
            println(
                "user=${user.userId} status=$status sink=${user.sinkEvents} dlt=${user.dltEvents} " +
                    "missing_seq=$gaps order_violations=${user.orderViolations}",
            )
        }
    }

    private fun readSink(jdbcUrl: String, user: String, password: String): SinkSnapshot {
        DriverManager.getConnection(jdbcUrl, user, password).use { connection ->
            connection.isReadOnly = true
            val events = mutableListOf<StoredEvent>()
            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT event_id, user_id, seq, processed_at FROM processed_events",
                ).use { rows ->
                    while (rows.next()) {
                        events +=
                            StoredEvent(
                                eventId = UUID.fromString(rows.getString("event_id")),
                                userId = rows.getString("user_id"),
                                seq = rows.getLong("seq"),
                                processedAt = rows.getTimestamp("processed_at").toInstant(),
                            )
                    }
                }

                val duplicates =
                    statement.executeQuery(
                        "SELECT value FROM processing_counters WHERE name = 'duplicates'",
                    ).use { rows ->
                        check(rows.next()) { "The duplicates counter is missing from PostgreSQL" }
                        rows.getLong("value")
                    }
                return SinkSnapshot(events, duplicates)
            }
        }
    }

    private fun readDeadLetters(bootstrapServers: String, topic: String): List<VerifiedEvent> {
        val properties =
            Properties().apply {
                put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
                put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java)
                put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer::class.java)
                put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false)
                put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
                put(ConsumerConfig.CLIENT_ID_CONFIG, "events-verify")
            }

        KafkaConsumer<String, ByteArray>(properties).use { consumer ->
            val partitions =
                consumer.partitionsFor(topic).map { TopicPartition(it.topic(), it.partition()) }
            require(partitions.isNotEmpty()) { "DLT topic $topic has no partitions" }
            consumer.assign(partitions)
            consumer.seekToBeginning(partitions)
            val endOffsets = consumer.endOffsets(partitions)
            val deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos()
            val events = linkedMapOf<UUID, VerifiedEvent>()

            fun snapshotConsumed(): Boolean = partitions.all { consumer.position(it) >= endOffsets.getValue(it) }

            while (!snapshotConsumed() && System.nanoTime() < deadline) {
                val records = consumer.poll(Duration.ofMillis(500))
                for (record in records) {
                    val sourcePartition = TopicPartition(record.topic(), record.partition())
                    // Ignore records appended after the end-offset snapshot
                    if (record.offset() >= endOffsets.getValue(sourcePartition)) continue
                    val event = EventJson.read(record.value())
                    events[event.eventId] = VerifiedEvent(event.eventId, event.userId, event.seq)
                }
            }
            check(snapshotConsumed()) { "Timed out while reading $topic up to $endOffsets" }
            return events.values.toList()
        }
    }

    private data class SinkSnapshot(
        val events: List<StoredEvent>,
        val duplicatesDiscarded: Long,
    )
}