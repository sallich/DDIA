package ru.itmo.ddia.events.sink

import org.apache.kafka.clients.consumer.ConsumerRecord
import ru.itmo.ddia.events.UserEvent
import java.time.Instant
import java.util.UUID

data class ProcessedEvent(
    val eventId: UUID,
    val userId: String,
    val seq: Long,
    val consumerId: String,
    val topic: String,
    val partition: Int,
    val offset: Long,
    val processedAt: Instant,
) {
    companion object {
        fun from(record: ConsumerRecord<String, ByteArray>, event: UserEvent, consumerId: String) =
            ProcessedEvent(
                eventId = event.eventId,
                userId = event.userId,
                seq = event.seq,
                consumerId = consumerId,
                topic = record.topic(),
                partition = record.partition(),
                offset = record.offset(),
                processedAt = Instant.now(),
            )
    }
}

enum class StoreResult {
    STORED,
    DUPLICATE,
}