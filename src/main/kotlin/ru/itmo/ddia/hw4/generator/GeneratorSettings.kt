package ru.itmo.ddia.hw4.generator

import ru.itmo.ddia.hw4.config.Env
import java.nio.file.Path

private const val DEFAULT_TARGET_BYTES = 250L * 1024 * 1024

data class GeneratorSettings(
    val output: Path,
    val targetBytes: Long,
    val seed: Long,
    val brokenRate: Double,
) {
    init {
        require(targetBytes > 0) { "targetBytes must be positive" }
        require(brokenRate in 0.0..1.0) { "brokenRate must be in 0.0..1.0" }
    }

    companion object {
        fun fromEnv(): GeneratorSettings =
            GeneratorSettings(
                output = Path.of(Env.string("GENERATOR_OUTPUT", "data/events.csv")),
                targetBytes = Env.long("GENERATOR_TARGET_BYTES", DEFAULT_TARGET_BYTES),
                seed = Env.long("GENERATOR_SEED", 42),
                brokenRate = Env.double("GENERATOR_BROKEN_RATE", 0.001),
            )
    }
}