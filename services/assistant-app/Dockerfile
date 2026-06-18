# syntax=docker/dockerfile:1.7
# Multi-stage build for assistant-app.
#
# Build context = repo root (see docker-compose.yml). Same approach as
# mcp-countries-server: Gradle resolves the whole multi-project model, so we
# need root + both modules' build scripts.
#
# We deliberately use the **Gradle wrapper** (./gradlew) instead of a `gradle:*`
# base image. The wrapper version is pinned in gradle/wrapper/gradle-wrapper.properties
# (single source of truth) — this prevents the image from drifting against
# Spring Boot 4.x's Gradle floor (8.14+ / 9.x).

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 1) Wrapper + build scripts — copied first so the dependency resolution layer
#    can be cached across source-only edits.
COPY gradlew ./gradlew
COPY gradle ./gradle
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY services/assistant-app/build.gradle.kts        ./services/assistant-app/build.gradle.kts
COPY services/mcp-countries-server/build.gradle.kts ./services/mcp-countries-server/build.gradle.kts
RUN chmod +x ./gradlew

# 2) Warm the dependency cache (best-effort — failure here is non-fatal so the
#    next layer can still produce a useful error).
RUN ./gradlew :assistant-app:dependencies --no-daemon || true

# 3) Sources + actual build.
COPY services/assistant-app/src ./services/assistant-app/src
RUN ./gradlew :assistant-app:bootJar --no-daemon -x test

# --- runtime ---------------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/services/assistant-app/build/libs/*.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]