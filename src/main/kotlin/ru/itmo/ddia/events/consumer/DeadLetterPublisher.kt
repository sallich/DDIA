package ru.itmo.ddia.events.consumer

import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.header.internals.RecordHeaders
import org.slf4j.LoggerFactory
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class DeadLetterPublisher(
    private val producer: Producer<String, ByteArray>,
    private val dltTopic: String,
) {
    private val logger = LoggerFactory.getLogger(DeadLetterPublisher::class.java)

    fun publish(record: ConsumerRecord<String, ByteArray>, cause: PoisonEventException) {
        val headers = RecordHeaders(record.headers())
        headers.add("dlt_error", header(cause.message ?: cause.javaClass.name))
        headers.add("dlt_original_topic", header(record.topic()))
        headers.add("dlt_original_partition", header(record.partition().toString()))
        headers.add("dlt_original_offset", header(record.offset().toString()))

        // Preserve the user key and original JSON value so the DLT remains inspectable and replayable
        val deadLetter = ProducerRecord(dltTopic, null, record.key(), record.value(), headers)
        // Waiting for the ack is essential: the source offset must not be committed before this is durable
        val metadata = producer.send(deadLetter).get(30, TimeUnit.SECONDS)
        logger.warn(
            "Sent poison event to DLT: source={}-{}@{}, dlt={}-{}@{}",
            record.topic(),
            record.partition(),
            record.offset(),
            metadata.topic(),
            metadata.partition(),
            metadata.offset(),
        )
    }

    private fun header(value: String): ByteArray = value.toByteArray(StandardCharsets.UTF_8)
}