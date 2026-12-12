package ru.itmo.ddia.hw4

import ru.itmo.ddia.hw4.generator.GeneratorApp
import ru.itmo.ddia.hw4.load.RedisLoadApp

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "generate" -> GeneratorApp.run()
        "redis-load" -> RedisLoadApp.run()
        else -> throw IllegalArgumentException("Usage: <generate|redis-load>")
    }
}