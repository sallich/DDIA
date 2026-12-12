package ru.itmo.ddia.hw4.load

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

fun interface LoadOperation {
    fun execute(workerId: Int, sequence: Long)
}

data class LoadResult(
    val requested: Long,
    val succeeded: Long,
    val failed: Long,
    val durationNanos: Long,
    val failures: List<Throwable>,
) {
    val operationsPerSecond: Double
        get() = requested * 1_000_000_000.0 / durationNanos
}

class LoadRunner(
    private val settings: LoadSettings,
) {
    fun run(operation: LoadOperation): LoadResult {
        val startedAt = System.nanoTime()
        val executor = Executors.newFixedThreadPool(settings.concurrency)
        val workersDone = CountDownLatch(settings.concurrency)
        val nextSequence = AtomicLong()
        val succeeded = AtomicLong()
        val failed = AtomicLong()
        val failures = ConcurrentLinkedQueue<Throwable>()

        repeat(settings.concurrency) { workerId ->
            executor.execute {
                try {
                    while (true) {
                        val sequence = nextSequence.getAndIncrement()
                        if (sequence >= settings.operations) break

                        try {
                            operation.execute(workerId, sequence)
                            succeeded.incrementAndGet()
                        } catch (exception: Exception) {
                            failed.incrementAndGet()
                            failures += exception
                        }
                    }
                } finally {
                    workersDone.countDown()
                }
            }
        }

        try {
            workersDone.await()
        } catch (exception: InterruptedException) {
            executor.shutdownNow()
            Thread.currentThread().interrupt()
            throw exception
        }
        executor.shutdown()

        return LoadResult(
            requested = settings.operations,
            succeeded = succeeded.get(),
            failed = failed.get(),
            durationNanos = (System.nanoTime() - startedAt).coerceAtLeast(1),
            failures = failures.toList(),
        )
    }
}