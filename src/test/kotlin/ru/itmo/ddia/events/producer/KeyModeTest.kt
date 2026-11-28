package ru.itmo.ddia.events.producer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeyModeTest {
    @Test
    fun `parses both experiment modes`() {
        assertEquals(KeyMode.USER_ID, KeyMode.parse("user_id"))
        assertEquals(KeyMode.NONE, KeyMode.parse("none"))
    }

    @Test
    fun `rejects an unknown key mode`() {
        assertFailsWith<IllegalArgumentException> { KeyMode.parse("random") }
    }
}