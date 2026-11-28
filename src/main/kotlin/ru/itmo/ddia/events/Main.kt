package ru.itmo.ddia.events

import ru.itmo.ddia.events.consumer.ConsumerApp
import ru.itmo.ddia.events.producer.ProducerApp
import ru.itmo.ddia.events.verify.VerifyApp

fun main(args: Array<String>) {
    val command = args.singleOrNull() ?: error("Expected exactly one command: producer, consumer or verify")
    when (command) {
        "producer" -> ProducerApp.run()
        "consumer" -> ConsumerApp.run()
        "verify" -> VerifyApp.run()
        else -> error("Unknown command '$command', expected producer, consumer or verify")
    }
}