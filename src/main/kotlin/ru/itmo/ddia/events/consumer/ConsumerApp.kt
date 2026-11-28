package ru.itmo.ddia.events.consumer

import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.errors.WakeupException
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import org.slf4j.LoggerFactory
import ru.itmo.ddia.events.sink.PostgresEventSink
import java.time.Duration
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean

object ConsumerApp {
    private val logger = LoggerFactory.getLogger(ConsumerApp::class.java)

    fun run(settings: ConsumerSettings = ConsumerSettings.fromEnv()) {
        val consumerProperties =
            Properties().apply {
                put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.bootstrapServers)
                put(ConsumerConfig.GROUP_ID_CONFIG, settings.groupId)
                put(ConsumerConfig.CLIENT_ID_CONFIG, settings.podId)
                put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java)
                put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer::class.java)
                put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false)
                put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, settings.autoOffsetReset)
            }
        val dltProducerProperties =
            Properties().apply {
                put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.bootstrapServers)
                put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java)
                put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer::class.java)
                put(ProducerConfig.ACKS_CONFIG, "all")
                put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                put(ProducerConfig.CLIENT_ID_CONFIG, "${settings.podId}-dlt")
            }
        val running = AtomicBoolean(true)

        PostgresEventSink(settings.jdbcUrl, settings.databaseUser, settings.databasePassword).use { sink ->
            sink.initialize()
            KafkaConsumer<String, ByteArray>(consumerProperties).use { consumer ->
                KafkaProducer<String, ByteArray>(dltProducerProperties).use { dltProducer ->
                    Runtime.getRuntime().addShutdownHook(
                        Thread(
                            {
                                running.set(false)
                                consumer.wakeup()
                            },
                            "${settings.podId}-shutdown",
                        ),
                    )
                    val deadLetters = DeadLetterPublisher(dltProducer, settings.dltTopic)
                    val processor = EventProcessor(consumer, sink, deadLetters, settings)
                    consumer.subscribe(listOf(settings.topic), processor.rebalanceListener)
                    logger.info(
                        "Consumer started: pod={}, group={}, topic={}, dlt={}",
                        settings.podId,
                        settings.groupId,
                        settings.topic,
                        settings.dltTopic,
                    )

                    try {
                        while (running.get()) {
                            val records = consumer.poll(Duration.ofMillis(500))
                            records.forEach(processor::process)
                            processor.commitPending()
                        }
                    } catch (exception: WakeupException) {
                        if (running.get()) throw exception
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    } finally {
                        // Also covers a batch where an earlier record succeeded before a later one failed
                        processor.commitPending()
                    }
                }
            }
        }
        logger.info("Consumer stopped: pod={}", settings.podId)
    }
}