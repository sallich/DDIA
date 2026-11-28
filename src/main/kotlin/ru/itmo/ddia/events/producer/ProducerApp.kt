package ru.itmo.ddia.events.producer

import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringSerializer
import org.slf4j.LoggerFactory
import ru.itmo.ddia.events.EventJson
import java.time.Duration
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToLong

object ProducerApp {
    private val logger = LoggerFactory.getLogger(ProducerApp::class.java)

    fun run(settings: ProducerSettings = ProducerSettings.fromEnv()) {
        val properties =
            Properties().apply {
                put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.bootstrapServers)
                put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java)
                put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer::class.java)
                put(ProducerConfig.ACKS_CONFIG, "all")
                put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                put(ProducerConfig.CLIENT_ID_CONFIG, settings.podId)
            }
        val factory = EventFactory(settings.podId, settings.poisonRate)
        val running = AtomicBoolean(true)

        KafkaProducer<String, ByteArray>(properties).use { producer ->
            Runtime.getRuntime().addShutdownHook(
                Thread(
                    {
                        running.set(false)
                        // close() also flushes; the explicit flush makes the SIGTERM contract visible here
                        producer.flush()
                        producer.close(Duration.ofSeconds(30))
                    },
                    "${settings.podId}-shutdown",
                ),
            )

            logger.info(
                "Producer started: pod={}, topic={}, rate={}/s, keyMode={}, poisonRate={}",
                settings.podId,
                settings.topic,
                settings.eventsPerSecond,
                settings.keyMode,
                settings.poisonRate,
            )
            val pauseMillis = (1000.0 / settings.eventsPerSecond).roundToLong().coerceAtLeast(1)
            try {
                while (running.get()) {
                    val event = factory.next()
                    val key = if (settings.keyMode == KeyMode.USER_ID) event.userId else null
                    val record = ProducerRecord(settings.topic, key, EventJson.write(event))
                    producer.send(record) { metadata, exception ->
                        if (exception != null) {
                            logger.error(
                                "Send failed: pod={}, eventId={}, userId={}, seq={}",
                                settings.podId,
                                event.eventId,
                                event.userId,
                                event.seq,
                                exception,
                            )
                        } else {
                            logger.debug(
                                "Sent eventId={} to {}-{}@{}",
                                event.eventId,
                                metadata.topic(),
                                metadata.partition(),
                                metadata.offset(),
                            )
                        }
                    }
                    Thread.sleep(pauseMillis)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                producer.close(Duration.ofSeconds(30))
            }
        }
        logger.info("Producer stopped: pod={}", settings.podId)
    }
}