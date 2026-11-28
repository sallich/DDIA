package ru.itmo.ddia.events.producer

import ru.itmo.ddia.events.EventJson
import ru.itmo.ddia.events.EventType
import ru.itmo.ddia.events.UserEvent
import java.time.Clock
import java.util.Random
import java.util.UUID

class EventFactory(
    private val podId: String,
    private val poisonRate: Double,
    private val usersPerProducer: Int = 100,
    private val random: Random = Random(),
    private val clock: Clock = Clock.systemUTC(),
) {
    private val sequences = mutableMapOf<String, Long>()
    private var generatedEvents = 0L

    init {
        require(poisonRate in 0.0..1.0) { "poisonRate must be in 0.0..1.0" }
        require(usersPerProducer > 0) { "usersPerProducer must be positive" }
    }

    fun next(): UserEvent {
        // The pod id is part of the user id, so no other producer can generate this user's events
        val userId = "user-$podId-${generatedEvents % usersPerProducer}"
        generatedEvents++
        val seq = (sequences[userId] ?: 0L) + 1
        sequences[userId] = seq

        val poison = random.nextDouble() < poisonRate
        val payload =
            EventJson.mapper.createObjectNode()
                .put("poison", poison)

        return UserEvent(
            eventId = UUID.randomUUID(),
            userId = userId,
            type = randomEventType(),
            seq = seq,
            producedAt = clock.instant(),
            payload = payload,
        )
    }

    private fun randomEventType(): EventType =
        when (random.nextInt(100)) {
            in 0..69 -> EventType.PAGE_VIEW
            in 70..89 -> EventType.ADD_TO_CART
            else -> EventType.PURCHASE
        }
}