# syntax=docker/dockerfile:1

# Build the distribution on the host first: ./gradlew installDist
# This keeps Docker builds independent of Maven Central / Gradle Plugin Portal availability.
FROM eclipse-temurin:21-jre AS runtime
RUN useradd --system --create-home --uid 10001 app
WORKDIR /app
COPY build/install/ddia-events/lib /app/lib
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-cp", "/app/lib/*", "ru.itmo.ddia.events.MainKt"]
CMD ["producer"]