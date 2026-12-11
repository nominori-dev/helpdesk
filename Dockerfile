# syntax=docker/dockerfile:1
# Backend image: Spring Boot jar on a JRE, non-root. Public API :8080, internal API :8081 (compose network only),
# health/info :8082 (inside the container, used by the health check).

# Build stages run on the build machine's platform: the jar is the same for every target platform.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /src
# Dependencies first, so code changes reuse the cached layer.
COPY gradlew settings.gradle.kts build.gradle.kts VERSION ./
COPY gradle gradle
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon -q dependencies > /dev/null
COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar \
    && cp "build/libs/helpdesk-$(cat VERSION).jar" /app.jar

FROM eclipse-temurin:21-jre
ARG APP_VERSION=dev
LABEL org.opencontainers.image.title="Helpdesk backend" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.source="https://github.com/nominori-dev/helpdesk"
RUN groupadd --system --gid 10001 helpdesk && useradd --system --uid 10001 --gid helpdesk --no-create-home helpdesk
WORKDIR /app
COPY --from=build /app.jar app.jar
USER helpdesk
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080 8081
HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=5 \
    CMD curl -fsS http://localhost:8082/actuator/health/readiness > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
