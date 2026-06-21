# syntax=docker/dockerfile:1.7
# Multi-stage build for assistant-app. Build context = repo root (Gradle needs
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