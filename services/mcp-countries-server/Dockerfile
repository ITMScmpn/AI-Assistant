# syntax=docker/dockerfile:1.7
# Multi-stage build for mcp-countries-server. Build context = repo root (Gradle needs
# the whole multi-project model). Uses the pinned Gradle wrapper from gradle/wrapper/.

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
