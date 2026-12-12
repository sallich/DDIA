package ru.itmo.ddia.hw4.load

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RedisLoadSettingsTest {
    @Test
    fun `provides bounded rate limiter defaults`() {
        val settings = settings()

        assertEquals(100, settings.rateLimit)
        assertEquals(60, settings.rateWindowSeconds)
        assertEquals(16, settings.rateUsers)
    }

    @Test
    fun `rejects invalid rate limiter settings`() {
        assertFailsWith<IllegalArgumentException> { settings(rateLimit = 0) }
        assertFailsWith<IllegalArgumentException> { settings(rateWindowSeconds = 0) }
        assertFailsWith<IllegalArgumentException> { settings(rateUsers = 0) }
    }

    private fun settings(
        rateLimit: Long = 100,
        rateWindowSeconds: Long = 60,
        rateUsers: Int = 16,
    ): RedisLoadSettings =
        RedisLoadSettings(
            host = "localhost",
            port = 6379,
            scenario = "rate_limiter",
            load = LoadSettings(operations = 1, concurrency = 1),
            rateLimit = rateLimit,
            rateWindowSeconds = rateWindowSeconds,
            rateUsers = rateUsers,
        )
}