package ru.itmo.ddia.events.producer

import ru.itmo.ddia.events.isPoison
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventFactoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC)

    @Test
    fun `sequences each user from one without gaps`() {
        val factory = EventFactory("producer-1", poisonRate = 0.0, usersPerProducer = 2, Random(7), clock)

        val events = List(6) { factory.next() }

        assertEquals(listOf(1L, 1L, 2L, 2L, 3L, 3L), events.map { it.seq })
        assertEquals("user-producer-1-0", events.first().userId)
        assertEquals("user-producer-1-1", events[1].userId)
        assertTrue(events.all { it.producedAt == clock.instant() })
    }

    @Test
    fun `user ids from different producers cannot overlap`() {
        val first = EventFactory("producer-1", poisonRate = 0.0, usersPerProducer = 1, Random(7), clock)
        val second = EventFactory("producer-2", poisonRate = 0.0, usersPerProducer = 1, Random(7), clock)

        val firstUsers = List(20) { first.next().userId }.toSet()
        val secondUsers = List(20) { second.next().userId }.toSet()

        assertTrue(firstUsers.intersect(secondUsers).isEmpty())
    }

    @Test
    fun `poison rate controls the payload marker`() {
        val neverPoison = EventFactory("producer-1", poisonRate = 0.0, random = Random(7), clock = clock)
        val alwaysPoison = EventFactory("producer-1", poisonRate = 1.0, random = Random(7), clock = clock)

        assertFalse(neverPoison.next().isPoison())
        assertTrue(alwaysPoison.next().isPoison())
    }
}