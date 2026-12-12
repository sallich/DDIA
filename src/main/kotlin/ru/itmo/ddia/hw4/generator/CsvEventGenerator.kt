package ru.itmo.ddia.hw4.generator

import java.io.BufferedOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.util.Random

data class GenerationResult(
    val output: Path,
    val records: Long,
    val brokenRecords: Long,
    val bytes: Long,
)

class CsvEventGenerator(
    private val clock: Clock = Clock.systemUTC(),
) {
    fun generate(settings: GeneratorSettings): GenerationResult {
        val random = Random(settings.seed)
        val eventFactory = EventFactory(random, clock)
        val output = settings.output.toAbsolutePath()
        output.parent?.let(Files::createDirectories)
        val temporary = output.resolveSibling("${output.fileName}.tmp")
        var records = 0L
        var brokenRecords = 0L
        var bytes: Long

        CountingOutputStream(BufferedOutputStream(Files.newOutputStream(temporary), 1024 * 1024)).use { stream ->
            while (stream.count < settings.targetBytes) {
                val row = if (random.nextDouble() < settings.brokenRate) {
                    brokenRecords++
                    "broken,$brokenRecords"
                } else {
                    records++
                    eventFactory.next().toCsvRow()
                }
                stream.write("$row\n".toByteArray(StandardCharsets.UTF_8))
            }
            bytes = stream.count
        }

        moveIntoPlace(temporary, output)
        return GenerationResult(output, records, brokenRecords, bytes)
    }

    private fun moveIntoPlace(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

private class CountingOutputStream(output: OutputStream) : FilterOutputStream(output) {
    var count: Long = 0
        private set

    override fun write(bytes: ByteArray) {
        out.write(bytes)
        count += bytes.size
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        out.write(bytes, offset, length)
        count += length
    }

    override fun write(value: Int) {
        out.write(value)
        count++
    }
}