package ru.itmo.ddia.hw4.config

object Env {
    fun required(name: String): String =
        System.getenv(name)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Environment variable $name is required")

    fun string(name: String, default: String): String =
        System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

    fun long(name: String, default: Long): Long = parse(name, default, String::toLongOrNull)

    fun int(name: String, default: Int): Int = parse(name, default, String::toIntOrNull)

    fun double(name: String, default: Double): Double = parse(name, default, String::toDoubleOrNull)

    private fun <T> parse(name: String, default: T, parser: (String) -> T?): T {
        val raw = System.getenv(name)?.takeIf { it.isNotBlank() } ?: return default
        return parser(raw) ?: throw IllegalArgumentException("Environment variable $name has invalid value '$raw'")
    }
}