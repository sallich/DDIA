package ru.itmo.ddia.hw4.generator

import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class CsvEventGeneratorTest {
    @TempDir
    lateinit var tempDir: Path

    private val clock = Clock.fixed(Instant.parse("2026-03-31T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `generator reaches target size and counts malformed rows`() {
        val output = tempDir.resolve("events.csv")
        val settings = GeneratorSettings(output, targetBytes = 16_384, seed = 42, brokenRate = 0.1)

        val result = CsvEventGenerator(clock).generate(settings)
        val lines = Files.readAllLines(output)

        assertTrue(Files.size(output) >= settings.targetBytes)
        assertEquals(Files.size(output), result.bytes)
        assertEquals(lines.size.toLong(), result.records + result.brokenRecords)
        assertEquals(lines.count { it.startsWith("broken,") }.toLong(), result.brokenRecords)
        assertTrue(result.records > 0)
        assertTrue(result.brokenRecords > 0)
        assertFalse(Files.exists(tempDir.resolve("events.csv.tmp")))
    }

    @Test
    fun `same seed and settings reproduce the same file`() {
        val first = tempDir.resolve("first.csv")
        val second = tempDir.resolve("second.csv")
        val generator = CsvEventGenerator(clock)

        generator.generate(GeneratorSettings(first, targetBytes = 8_192, seed = 7, brokenRate = 0.01))
        generator.generate(GeneratorSettings(second, targetBytes = 8_192, seed = 7, brokenRate = 0.01))

        assertTrue(Files.mismatch(first, second) == -1L)
    }

    @Test
    fun `zero broken rate produces only five-column records`() {
        val output = tempDir.resolve("events.csv")

        CsvEventGenerator(clock).generate(
            GeneratorSettings(output, targetBytes = 4_096, seed = 9, brokenRate = 0.0),
        )

        val lines = Files.readAllLines(output)
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.all { it.split(',').size == 5 })
    }
}