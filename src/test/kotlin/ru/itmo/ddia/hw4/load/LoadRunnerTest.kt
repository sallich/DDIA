package ru.itmo.ddia.hw4.load

import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoadRunnerTest {
    @Test
    fun `runs exactly the requested number of unique operations`() {
        val sequences = ConcurrentHashMap.newKeySet<Long>()
        val workers = ConcurrentHashMap.newKeySet<Int>()

        val result = LoadRunner(LoadSettings(operations = 5_000, concurrency = 8)).run { workerId, sequence ->
            workers += workerId
            sequences += sequence
        }

        assertEquals(5_000, result.requested)
        assertEquals(5_000, result.succeeded)
        assertEquals(0, result.failed)
        assertEquals(5_000, sequences.size)
        assertEquals((0L until 5_000L).toSet(), sequences)
        assertTrue(workers.isNotEmpty())
        assertTrue(workers.all { it in 0 until 8 })
        assertTrue(result.durationNanos > 0)
        assertTrue(result.operationsPerSecond > 0)
    }

    @Test
    fun `captures failures and continues the remaining work`() {
        val result = LoadRunner(LoadSettings(operations = 1_000, concurrency = 4)).run { _, sequence ->
            if (sequence % 10 == 0L) error("expected failure")
        }

        assertEquals(900, result.succeeded)
        assertEquals(100, result.failed)
        assertEquals(100, result.failures.size)
        assertTrue(result.failures.all { it.message == "expected failure" })
    }

    @Test
    fun `rejects invalid load settings`() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { LoadSettings(0, 1) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { LoadSettings(1, 0) }
    }
}