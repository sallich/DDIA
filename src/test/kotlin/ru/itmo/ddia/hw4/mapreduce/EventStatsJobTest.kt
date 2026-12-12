package ru.itmo.ddia.hw4.mapreduce

import org.apache.hadoop.conf.Configuration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EventStatsJobTest {
    @Test
    fun `enables the reducer as a combiner by default`() {
        val job = EventStatsJob.createJob(Configuration(), "input", "output", true)

        assertEquals(EventStatsReducer::class.java, job.combinerClass)
        assertEquals(EventStatsMapper::class.java, job.mapperClass)
        assertEquals(EventStatsReducer::class.java, job.reducerClass)
        assertEquals(EventStatsWritable::class.java, job.mapOutputValueClass)
        assertEquals(1, job.numReduceTasks)
    }

    @Test
    fun `can disable the combiner for the comparison run`() {
        val job = EventStatsJob.createJob(Configuration(), "input", "output", false)
        assertNull(job.combinerClass)
    }
}