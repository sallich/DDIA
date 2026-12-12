package ru.itmo.ddia.hw4.mapreduce

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EventStatsWritableTest {
    @Test
    fun `sums counts and exact minor units`() {
        val total = EventStatsWritable.sum(
            listOf(
                EventStatsWritable(1, 10_005),
                EventStatsWritable(2, 14_685),
            ),
        )

        assertEquals(3, total.count)
        assertEquals(24_690, total.amountMinor)
        assertEquals("3\t246.90", total.toString())
    }

    @Test
    fun `serializes both fields`() {
        val original = EventStatsWritable(7, 12_345)
        val bytes = ByteArrayOutputStream()

        DataOutputStream(bytes).use(original::write)
        val restored = EventStatsWritable()
        DataInputStream(ByteArrayInputStream(bytes.toByteArray())).use(restored::readFields)

        assertEquals(7, restored.count)
        assertEquals(12_345, restored.amountMinor)
    }

    @Test
    fun `fails on arithmetic overflow instead of corrupting totals`() {
        val total = EventStatsWritable(Long.MAX_VALUE, 0)

        assertFailsWith<ArithmeticException> { total.add(EventStatsWritable(1, 0)) }
    }
}