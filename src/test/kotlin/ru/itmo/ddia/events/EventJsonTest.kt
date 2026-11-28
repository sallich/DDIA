package ru.itmo.ddia.events

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventJsonTest {
    private val event =
        UserEvent(
            eventId = UUID.fromString("018f2d9c-0d10-7b8e-9f1c-3e5c8c64f20a"),
            userId = "user-producer-1-0",
            type = EventType.ADD_TO_CART,
            seq = 7,
            producedAt = Instant.parse("2026-01-02T03:04:05Z"),
            payload = EventJson.mapper.createObjectNode().put("poison", true).put("sku", "A-17"),
        )

    @Test
    fun `writes the required snake case model`() {
        val json = EventJson.mapper.readTree(EventJson.write(event))

        assertEquals(event.eventId.toString(), json["event_id"].asText())
        assertEquals(event.userId, json["user_id"].asText())
        assertEquals("add_to_cart", json["type"].asText())
        assertEquals(7, json["seq"].asLong())
        assertEquals("2026-01-02T03:04:05Z", json["produced_at"].asText())
        assertEquals("A-17", json["payload"]["sku"].asText())
        assertEquals(6, json.size())
    }

    @Test
    fun `round trips the event and reads the poison marker`() {
        val decoded = EventJson.read(EventJson.write(event))

        assertEquals(event, decoded)
        assertTrue(decoded.isPoison())
        assertFalse(event.copy(payload = EventJson.mapper.createObjectNode()).isPoison())
    }
}