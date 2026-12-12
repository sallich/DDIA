package ru.itmo.ddia.hw4.mapreduce

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EventCsvParserTest {
    @Test
    fun `parses a valid event and converts amount to minor units`() {
        val parsed = EventCsvParser.parse(
            "550e8400-e29b-41d4-a716-446655440000,42,purchase,2026-12-01T12:34:56Z,123.45",
        )

        assertTrue(parsed.isPresent)
        assertEquals("purchase", parsed.orElseThrow().type())
        assertEquals(12_345, parsed.orElseThrow().amountMinor())
    }

    @Test
    fun `accepts zero amount for a view`() {
        val parsed = EventCsvParser.parse(
            "550e8400-e29b-41d4-a716-446655440000,1,view,2026-12-01T00:00:00Z,0.00",
        )

        assertTrue(parsed.isPresent)
        assertEquals(0, parsed.orElseThrow().amountMinor())
    }

    @Test
    fun `rejects malformed rows`() {
        val validId = "550e8400-e29b-41d4-a716-446655440000"
        val malformedRows = listOf(
            "",
            "broken,1",
            "$validId,1,view,2026-12-01T00:00:00Z",
            "not-a-uuid,1,view,2026-12-01T00:00:00Z,0.00",
            "$validId,zero,view,2026-12-01T00:00:00Z,0.00",
            "$validId,0,view,2026-12-01T00:00:00Z,0.00",
            "$validId,1,unknown,2026-12-01T00:00:00Z,0.00",
            "$validId,1,view,not-a-date,0.00",
            "$validId,1,purchase,2026-12-01T00:00:00Z,not-a-number",
            "$validId,1,purchase,2026-12-01T00:00:00Z,12.345",
            "$validId,1,purchase,2026-12-01T00:00:00Z,-1.00",
        )

        malformedRows.forEach { row ->
            assertTrue(EventCsvParser.parse(row).isEmpty, "Expected malformed row: $row")
        }
    }
}