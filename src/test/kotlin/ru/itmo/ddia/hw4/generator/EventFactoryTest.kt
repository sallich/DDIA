package ru.itmo.ddia.hw4.generator

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EventFactoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-03-31T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `same seed produces the same events`() {
        val first = EventFactory(Random(7), clock)
        val second = EventFactory(Random(7), clock)

        val firstEvents = List(20) { first.next() }
        val secondEvents = List(20) { second.next() }

        assertEquals(firstEvents, secondEvents)
    }

    @Test
    fun `generated fields stay within the required domains`() {
        val factory = EventFactory(Random(11), clock)

        val events = List(1_000) { factory.next() }

        assertTrue(events.all { it.userId in 1..100_000 })
        assertTrue(events.all { !it.producedAt.isBefore(clock.instant().minusSeconds(90L * 24 * 60 * 60)) })
        assertTrue(events.all { !it.producedAt.isAfter(clock.instant()) })
        assertTrue(events.all { it.amount.scale() == 2 })
        assertTrue(events.filter { it.type == EventType.VIEW || it.type == EventType.CLICK }.all {
            it.amount == BigDecimal("0.00")
        })
        assertTrue(events.filter { it.type != EventType.VIEW && it.type != EventType.CLICK }.all {
            it.amount > BigDecimal.ZERO
        })
        assertEquals(EventType.entries.toSet(), events.map { it.type }.toSet())
    }

    @Test
    fun `CSV row has the five expected fields`() {
        val event = EventFactory(Random(13), clock).next()

        val fields = event.toCsvRow().split(',')

        assertEquals(5, fields.size)
        assertEquals(event.eventId.toString(), fields[0])
        assertEquals(event.userId.toString(), fields[1])
        assertEquals(event.type.csvValue, fields[2])
        assertEquals(event.producedAt.toString(), fields[3])
        assertEquals(event.amount.toString(), fields[4])
    }
}