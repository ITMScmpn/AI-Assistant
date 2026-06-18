# syntax=docker/dockerfile:1.7
# Multi-stage build for mcp-countries-server.
#
# Build context = repo root (see docker-compose.yml). Gradle resolves the whole
# multi-project model, so we need root + both modules' build scripts.
#
# We deliberately use the **Gradle wrapper** (./gradlew) instead of a `gradle:*`
# base image. The wrapper version is pinned in gradle/wrapper/gradle-wrapper.properties
# (single source of truth) — this prevents the image from drifting against
# Spring Boot 4.x's Gradle floor (8.14+ / 9.x).

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 1) Wrapper + build scripts — cacheable layer (independent of source edits).
COPY gradlew ./gradlew
COPY gradle ./gradle
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY services/assistant-app/build.gradle.kts        ./services/assistant-app/build.gradle.kts
COPY services/mcp-countries-server/build.gradle.kts ./services/mcp-countries-server/build.gradle.kts
RUN chmod +x ./gradlew

# 2) Warm the dependency cache (best-effort).
RUN ./gradlew :mcp-countries-server:dependencies --no-daemon || true

# 3) Sources + actual build.
COPY services/mcp-countries-server/src ./services/mcp-countries-server/src
RUN ./gradlew :mcp-countries-server:bootJar --no-daemon -x test

# --- runtime ---------------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/services/mcp-countries-server/build/libs/*.jar /app/app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
