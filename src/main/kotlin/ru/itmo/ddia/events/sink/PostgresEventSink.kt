package ru.itmo.ddia.events.sink

import java.sql.DriverManager
import java.sql.Timestamp

class PostgresEventSink(
    jdbcUrl: String,
    user: String,
    password: String,
) : EventSink {
    private val connection = DriverManager.getConnection(jdbcUrl, user, password)

    init {
        connection.autoCommit = false
    }

    override fun initialize() {
        connection.createStatement().use { statement ->
            // All consumer pods start together; the advisory lock serializes their schema setup
            statement.execute("SELECT pg_advisory_lock($SCHEMA_LOCK_ID)")
            try {
                statement.execute(
                    """
                    CREATE TABLE IF NOT EXISTS processed_events (
                        event_id UUID PRIMARY KEY,
                        user_id TEXT NOT NULL,
                        seq BIGINT NOT NULL,
                        consumer_id TEXT NOT NULL,
                        kafka_topic TEXT NOT NULL,
                        kafka_partition INTEGER NOT NULL,
                        kafka_offset BIGINT NOT NULL,
                        processed_at TIMESTAMPTZ NOT NULL
                    )
                    """.trimIndent(),
                )
                statement.execute(
                    "CREATE INDEX IF NOT EXISTS processed_events_user_seq ON processed_events (user_id, seq)",
                )
                statement.execute(
                    """
                    CREATE TABLE IF NOT EXISTS processing_counters (
                        name TEXT PRIMARY KEY,
                        value BIGINT NOT NULL
                    )
                    """.trimIndent(),
                )
                statement.execute(
                    "INSERT INTO processing_counters (name, value) VALUES ('duplicates', 0) ON CONFLICT DO NOTHING",
                )
                connection.commit()
            } catch (exception: Exception) {
                connection.rollback()
                throw exception
            } finally {
                statement.execute("SELECT pg_advisory_unlock($SCHEMA_LOCK_ID)")
            }
        }
    }

    override fun store(event: ProcessedEvent): StoreResult {
        try {
            val inserted =
                connection.prepareStatement(INSERT_EVENT).use { statement ->
                    statement.setObject(1, event.eventId)
                    statement.setString(2, event.userId)
                    statement.setLong(3, event.seq)
                    statement.setString(4, event.consumerId)
                    statement.setString(5, event.topic)
                    statement.setInt(6, event.partition)
                    statement.setLong(7, event.offset)
                    statement.setTimestamp(8, Timestamp.from(event.processedAt))
                    statement.executeUpdate()
                }

            val result =
                if (inserted == 1) {
                    StoreResult.STORED
                } else {
                    connection.createStatement().use { statement ->
                        statement.executeUpdate(
                            "UPDATE processing_counters SET value = value + 1 WHERE name = 'duplicates'",
                        )
                    }
                    StoreResult.DUPLICATE
                }
            // The event and, for a redelivery, its duplicate counter share one transaction
            connection.commit()
            return result
        } catch (exception: Exception) {
            connection.rollback()
            throw exception
        }
    }

    override fun close() {
        connection.close()
    }

    companion object {
        private const val SCHEMA_LOCK_ID = 731_902_741L
        private const val INSERT_EVENT =
            """
            INSERT INTO processed_events (
                event_id, user_id, seq, consumer_id,
                kafka_topic, kafka_partition, kafka_offset, processed_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (event_id) DO NOTHING
            """
    }
}