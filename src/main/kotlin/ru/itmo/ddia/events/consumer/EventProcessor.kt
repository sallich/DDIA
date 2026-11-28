package ru.itmo.ddia.events.consumer

import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.TopicPartition
import org.slf4j.LoggerFactory
import ru.itmo.ddia.events.EventJson
import ru.itmo.ddia.events.UserEvent
import ru.itmo.ddia.events.isPoison
import ru.itmo.ddia.events.sink.EventSink
import ru.itmo.ddia.events.sink.ProcessedEvent
import ru.itmo.ddia.events.sink.StoreResult

class EventProcessor(
    private val consumer: Consumer<String, ByteArray>,
    private val sink: EventSink,
    private val deadLetters: DeadLetterPublisher,
    private val settings: ConsumerSettings,
) {
    private val logger = LoggerFactory.getLogger(EventProcessor::class.java)
    private val pendingOffsets = mutableMapOf<TopicPartition, OffsetAndMetadata>()

    val rebalanceListener =
        object : ConsumerRebalanceListener {
            override fun onPartitionsRevoked(partitions: Collection<TopicPartition>) {
                logger.info("Partitions revoked: pod={}, partitions={}", settings.podId, partitions)
                // Nothing successfully processed may leave this pod without a committed offset
                commitPending()
            }

            override fun onPartitionsAssigned(partitions: Collection<TopicPartition>) {
                logger.info("Partitions assigned: pod={}, partitions={}", settings.podId, partitions)
            }

            override fun onPartitionsLost(partitions: Collection<TopicPartition>) {
                // Another consumer may already own a lost partition, so committing here is unsafe
                pendingOffsets.keys.removeAll { it in partitions }
                logger.warn("Partitions lost without commit: pod={}, partitions={}", settings.podId, partitions)
            }
        }

    fun process(record: ConsumerRecord<String, ByteArray>) {
        val event = EventJson.read(record.value())

        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                emulateProcessing(event)
                when (sink.store(ProcessedEvent.from(record, event, settings.podId))) {
                    StoreResult.STORED -> Unit
                    StoreResult.DUPLICATE ->
                        logger.info(
                            "Duplicate discarded: eventId={}, source={}-{}@{}",
                            event.eventId,
                            record.topic(),
                            record.partition(),
                            record.offset(),
                        )
                }
                markProcessed(record)
                return
            } catch (exception: PoisonEventException) {
                logger.warn(
                    "Poison attempt {}/{}: eventId={}, source={}-{}@{}",
                    attempt,
                    MAX_ATTEMPTS,
                    event.eventId,
                    record.topic(),
                    record.partition(),
                    record.offset(),
                )
                if (attempt == MAX_ATTEMPTS) {
                    deadLetters.publish(record, exception)
                    markProcessed(record)
                    return
                }
            }
        }
    }

    fun commitPending() {
        if (pendingOffsets.isEmpty()) return
        // Kafka commits the next offset to read, not the offset of the record just processed
        consumer.commitSync(pendingOffsets.toMap())
        pendingOffsets.clear()
    }

    private fun markProcessed(record: ConsumerRecord<String, ByteArray>) {
        val partition = TopicPartition(record.topic(), record.partition())
        pendingOffsets[partition] = OffsetAndMetadata(record.offset() + 1)
    }

    internal fun emulateProcessing(event: UserEvent) {
        Thread.sleep(settings.processingDelayMillis)
        if (event.isPoison()) {
            throw PoisonEventException(event.eventId.toString())
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 3
    }
}

class PoisonEventException(eventId: String) : RuntimeException("Poison event $eventId")