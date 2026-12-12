# syntax=docker/dockerfile:1

# Build the distribution first: ./gradlew installDist
FROM eclipse-temurin:21-jre AS runtime
RUN useradd --system --create-home --uid 10001 app && mkdir -p /data && chown app:app /data
WORKDIR /app
COPY build/install/ddia-hw4/lib /app/lib
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-cp", "/app/lib/*", "ru.itmo.ddia.hw4.MainKt"]
CMD ["generate"]