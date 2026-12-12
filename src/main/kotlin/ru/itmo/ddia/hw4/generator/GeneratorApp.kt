package ru.itmo.ddia.hw4.generator

object GeneratorApp {
    fun run() {
        val result = CsvEventGenerator().generate(GeneratorSettings.fromEnv())
        println(
            "Generated events: path=${result.output}, records=${result.records}, " +
                "broken=${result.brokenRecords}, bytes=${result.bytes}",
        )
    }
}