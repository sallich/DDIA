package ru.itmo.ddia.events.sink

interface EventSink : AutoCloseable {
    fun initialize()

    fun store(event: ProcessedEvent): StoreResult
}