package ru.itmo.ddia.hw4.generator

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Random
import java.util.UUID
import kotlin.math.exp

enum class EventType(val csvValue: String) {
    VIEW("view"),
    CLICK("click"),
    ADD_TO_CART("add_to_cart"),
    PURCHASE("purchase"),
    REFUND("refund"),
}

data class GeneratedEvent(
    val eventId: UUID,
    val userId: Long,
    val type: EventType,
    val producedAt: Instant,
    val amount: BigDecimal,
) {
    fun toCsvRow(): String = "$eventId,$userId,${type.csvValue},$producedAt,$amount"
}

class EventFactory(
    private val random: Random = Random(),
    private val clock: Clock = Clock.systemUTC(),
) {
    fun next(): GeneratedEvent {
        val type = randomEventType()
        val amount = if (type == EventType.VIEW || type == EventType.CLICK) {
            BigDecimal.ZERO.setScale(2)
        } else {
            val amountMinor = (100.0 * exp(4.0 * random.nextDouble()) * 100.0).toLong()
            BigDecimal.valueOf(amountMinor, 2)
        }

        return GeneratedEvent(
            eventId = UUID(random.nextLong(), random.nextLong()),
            userId = random.nextLong(100_000) + 1,
            type = type,
            producedAt = clock.instant()
                .minus(90, ChronoUnit.DAYS)
                .plusSeconds(random.nextLong(90L * 24 * 60 * 60)),
            amount = amount,
        )
    }

    private fun randomEventType(): EventType =
        when (random.nextInt(100)) {
            in 0..<45 -> EventType.VIEW
            in 45..<70 -> EventType.CLICK
            in 70..<85 -> EventType.ADD_TO_CART
            in 85..<97 -> EventType.PURCHASE
            else -> EventType.REFUND
        }
}