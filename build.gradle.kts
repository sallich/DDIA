import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.jvm.tasks.Jar

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

group = "ru.itmo.ddia"
version = "0.1.0-SNAPSHOT"

kotlin {
    jvmToolchain(21)
}

application {
    mainClass = "ru.itmo.ddia.hw4.MainKt"
}

val mapreduceSourceSet = sourceSets.create("mapreduce") {
    java.setSrcDirs(listOf("src/main/java"))
    java.include("ru/itmo/ddia/hw4/mapreduce/**")
}

sourceSets.main {
    java.exclude("ru/itmo/ddia/hw4/mapreduce/**")
}

dependencies {
    implementation(libs.jedis)

    "mapreduceImplementation"(libs.hadoop.common)
    "mapreduceImplementation"(libs.hadoop.mapreduce.client.core)

    testImplementation(mapreduceSourceSet.output)
    testImplementation(libs.hadoop.common)
    testImplementation(libs.hadoop.mapreduce.client.core)
    testImplementation(libs.hadoop.mapreduce.client.jobclient)
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The official apache/hadoop:3.4.1 image runs Java 8; the Kotlin app stays on JDK 21
tasks.named<JavaCompile>("compileMapreduceJava") {
    options.release.set(8)
}

val mapreduceJar by tasks.registering(Jar::class) {
    archiveBaseName.set("ddia-hw4-mapreduce")
    archiveVersion.set(project.version.toString())
    from(mapreduceSourceSet.output)
}

tasks.named("installDist") {
    dependsOn(mapreduceJar)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("junit.jupiter.execution.timeout.default", "30s")

    testLogging {
        events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
        exceptionFormat = TestExceptionFormat.FULL
        showStandardStreams = false
    }
}