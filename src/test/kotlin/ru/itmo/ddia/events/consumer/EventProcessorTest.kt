package ru.itmo.ddia.events.consumer

import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.MockConsumer
import org.apache.kafka.clients.consumer.OffsetResetStrategy
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringSerializer
import ru.itmo.ddia.events.EventJson
import ru.itmo.ddia.events.EventType
import ru.itmo.ddia.events.UserEvent
import ru.itmo.ddia.events.sink.EventSink
import ru.itmo.ddia.events.sink.ProcessedEvent
import ru.itmo.ddia.events.sink.StoreResult
import java.nio.charset.StandardCharsets
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
class EventProcessorTest {
    private val partition = TopicPartition("events", 0)
    private val consumer = MockConsumer<String, ByteArray>(OffsetResetStrategy.EARLIEST)
    private val producer = MockProducer(true, StringSerializer(), ByteArraySerializer())
    private val sink = RecordingSink()
    private val processor =
        EventProcessor(
            consumer,
            sink,
            DeadLetterPublisher(producer, "events.dlt"),
            settings(),
        )

    init {
        // MockConsumer reports a synthetic zero for committed offsets of unassigned partitions
        consumer.assign(listOf(partition))
    }

    @Test
    fun `stores a normal event and commits its next offset`() {
        processor.process(record(poison = false, offset = 41))
        processor.commitPending()

        assertEquals(1, sink.events.size)
        assertEquals(StoreResult.STORED, sink.result)
        assertEquals(42, consumer.committed(partition)?.offset())
        assertTrue(producer.history().isEmpty())
    }

    @Test
    fun `accepts a duplicate as a successfully handled redelivery`() {
        sink.result = StoreResult.DUPLICATE

        processor.process(record(poison = false, offset = 9))
        processor.commitPending()

        assertEquals(1, sink.events.size)
        assertEquals(10, consumer.committed(partition)?.offset())
        assertTrue(producer.history().isEmpty())
    }

    @Test
    fun `sends poison to dlt with source metadata before committing`() {
        val event = record(poison = true, offset = 17)

        processor.process(event)
        processor.commitPending()

        assertTrue(sink.events.isEmpty())
        val deadLetter = producer.history().single()
        assertEquals("events.dlt", deadLetter.topic())
        assertEquals(event.key(), deadLetter.key())
        assertTrue(deadLetter.value().contentEquals(event.value()))
        assertEquals("events", deadLetter.header("dlt_original_topic"))
        assertEquals("0", deadLetter.header("dlt_original_partition"))
        assertEquals("17", deadLetter.header("dlt_original_offset"))
        assertTrue(deadLetter.header("dlt_error").startsWith("Poison event "))
        assertEquals(18, consumer.committed(partition)?.offset())
    }

    @Test
    fun `does not commit or publish to dlt when the sink fails`() {
        sink.failure = SQLException("database unavailable")

        assertFailsWith<SQLException> { processor.process(record(poison = false)) }
        processor.commitPending()

        assertNull(consumer.committed(partition))
        assertTrue(producer.history().isEmpty())
    }

    @Test
    fun `commits processed offsets before partitions are revoked`() {
        processor.process(record(poison = false, offset = 4))
        assertNull(consumer.committed(partition))

        processor.rebalanceListener.onPartitionsRevoked(listOf(partition))

        assertEquals(5, consumer.committed(partition)?.offset())
    }

    @Test
    fun `drops pending offsets for lost partitions without committing`() {
        processor.process(record(poison = false, offset = 4))

        processor.rebalanceListener.onPartitionsLost(listOf(partition))
        processor.commitPending()

        assertNull(consumer.committed(partition))
    }

    private fun settings() =
        ConsumerSettings(
            bootstrapServers = "localhost:9092",
            topic = "events",
            dltTopic = "events.dlt",
            groupId = "events-processor-test",
            podId = "consumer-test",
            autoOffsetReset = "earliest",
            processingDelayMillis = 0,
            jdbcUrl = "jdbc:postgresql://unused/events",
            databaseUser = "unused",
            databasePassword = "unused",
        )

    private fun record(poison: Boolean, offset: Long = 0): ConsumerRecord<String, ByteArray> {
        val event =
            UserEvent(
                eventId = UUID.randomUUID(),
                userId = "user-producer-1-0",
                type = EventType.PAGE_VIEW,
                seq = 1,
                producedAt = Instant.parse("2026-01-02T03:04:05Z"),
                payload = EventJson.mapper.createObjectNode().put("poison", poison),
            )
        return ConsumerRecord("events", 0, offset, event.userId, EventJson.write(event))
    }

    private fun ProducerRecord<String, ByteArray>.header(name: String): String =
        String(headers().lastHeader(name).value(), StandardCharsets.UTF_8)

    private class RecordingSink : EventSink {
        val events = mutableListOf<ProcessedEvent>()
        var result: StoreResult = StoreResult.STORED
        var failure: SQLException? = null

        override fun initialize() = Unit

        override fun store(event: ProcessedEvent): StoreResult {
            failure?.let { throw it }
            events += event
            return result
        }

        override fun close() = Unit
    }
}