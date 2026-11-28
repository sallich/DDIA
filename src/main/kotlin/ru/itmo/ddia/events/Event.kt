package ru.itmo.ddia.events

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonValue
import com.fasterxml.jackson.databind.JsonNode
import java.time.Instant
import java.util.UUID

data class UserEvent(
    @JsonProperty("event_id") val eventId: UUID,
    @JsonProperty("user_id") val userId: String,
    val type: EventType,
    val seq: Long,
    @JsonProperty("produced_at") val producedAt: Instant,
    val payload: JsonNode,
)

enum class EventType(@JsonValue val wireName: String) {
    PAGE_VIEW("page_view"),
    ADD_TO_CART("add_to_cart"),
    PURCHASE("purchase"),
}

fun UserEvent.isPoison(): Boolean = payload.path("poison").asBoolean(false)