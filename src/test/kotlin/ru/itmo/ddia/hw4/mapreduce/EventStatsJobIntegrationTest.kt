package ru.itmo.ddia.hw4.mapreduce

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.mapreduce.TaskCounter
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledOnOs(OS.LINUX)
class EventStatsJobIntegrationTest {
    @TempDir
    lateinit var tempDir: java.nio.file.Path

    @Test
    @Timeout(60)
    fun `local job aggregates valid rows and counts malformed input`() {
        val input = tempDir.resolve("input")
        val output = tempDir.resolve("output")
        Files.createDirectories(input)
        Files.writeString(
            input.resolve("events.csv"),
            listOf(
                "00000000-0000-0000-0000-000000000001,1,click,2026-12-01T00:00:00Z,0.00",
                "00000000-0000-0000-0000-000000000002,2,purchase,2026-12-01T00:00:01Z,12.34",
                "broken,row",
                "00000000-0000-0000-0000-000000000003,3,click,2026-12-01T00:00:02Z,0.00",
                "00000000-0000-0000-0000-000000000004,4,refund,2026-12-01T00:00:03Z,1.20",
            ).joinToString("\n", postfix = "\n"),
        )

        val configuration = Configuration().apply {
            set("fs.defaultFS", "file:///")
            set("mapreduce.framework.name", "local")
            set("mapreduce.jobtracker.address", "local")
            set("mapreduce.local.dir", tempDir.resolve("mapreduce-local").toString())
        }
        val job = EventStatsJob.createJob(
            configuration,
            input.toUri().toString(),
            output.toUri().toString(),
            true,
        )

        assertTrue(job.waitForCompletion(false))
        assertEquals(1, job.counters.findCounter(EventCounters.BROKEN_RECORDS).value)
        assertEquals(4, job.counters.findCounter(TaskCounter.MAP_OUTPUT_RECORDS).value)

        val result = Files.readString(output.resolve("part-r-00000")).replace("\r\n", "\n")
        assertEquals(
            """
            click	2	0.00
            purchase	1	12.34
            refund	1	1.20

            """.trimIndent(),
            result,
        )
    }
}