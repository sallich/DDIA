package ru.itmo.ddia.events.verify

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EventChecksTest {
    private val start = Instant.parse("2026-01-02T03:04:05Z")

    @Test
    fun `a poison event in dlt fills its seq gap`() {
        val report =
            EventChecks.analyze(
                stored = listOf(stored(seq = 1, second = 1), stored(seq = 3, second = 2)),
                deadLetters = listOf(verified(seq = 2)),
            )

        assertTrue(report.users.single().missingSequences.isEmpty())
        assertEquals(1, report.users.single().dltEvents)
        assertEquals(0, report.missingSequences)
    }

    @Test
    fun `reports every range absent from both sink and dlt`() {
        val report =
            EventChecks.analyze(
                stored = listOf(stored(seq = 1, second = 1), stored(seq = 4, second = 2), stored(seq = 7, second = 3)),
                deadLetters = listOf(verified(seq = 2)),
            )

        assertEquals(listOf(3L..3L, 5L..6L), report.users.single().missingSequences)
        assertEquals(3, report.missingSequences)
        assertEquals(1, report.usersWithGaps)
    }

    @Test
    fun `counts every later lower seq against earlier higher seq`() {
        val report =
            EventChecks.analyze(
                stored = listOf(stored(seq = 3, second = 1), stored(seq = 1, second = 2), stored(seq = 2, second = 3)),
                deadLetters = emptyList(),
            )

        assertEquals(2, report.orderViolations)
    }

    @Test
    fun `equal processing timestamps are not later than each other`() {
        val report =
            EventChecks.analyze(
                stored = listOf(stored(seq = 2, second = 1), stored(seq = 1, second = 1)),
                deadLetters = emptyList(),
            )

        assertEquals(0, report.orderViolations)
    }

    @Test
    fun `deduplicates repeated dlt copies by event id`() {
        val poison = verified(seq = 2)
        val report =
            EventChecks.analyze(
                stored = listOf(stored(seq = 1, second = 1), stored(seq = 3, second = 2)),
                deadLetters = listOf(poison, poison),
            )

        assertEquals(1, report.users.single().dltEvents)
        assertTrue(report.users.single().missingSequences.isEmpty())
    }

    private fun stored(seq: Long, second: Long) =
        StoredEvent(
            eventId = UUID.randomUUID(),
            userId = "user-producer-1-0",
            seq = seq,
            processedAt = start.plusSeconds(second),
        )

    private fun verified(seq: Long) =
        VerifiedEvent(
            eventId = UUID.randomUUID(),
            userId = "user-producer-1-0",
            seq = seq,
        )
}