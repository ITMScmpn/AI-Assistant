// Multi-project Gradle build for AI Assistant.
//
// - Forces all subprojects to resolve from Maven Central + Spring repos,
//   bypassing any corporate ~/.gradle/init.gradle that points elsewhere.
// - Uses Spring Boot 4.0.7 + Spring AI 2.0.0 BOM (see subproject build files).

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://repo.spring.io/milestone")
        maven("https://repo.spring.io/snapshot")
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenCentral()
        maven("https://repo.spring.io/milestone")
        maven("https://repo.spring.io/snapshot")
    }
}

rootProject.name = "ai-assistant"

// Modules live under services/<name> to keep the repo root focused on
// project-level files (gradlew, docker-compose, docs/). Gradle resolves the
// nested project paths via projectDir overrides below — the canonical Gradle
// path stays simple (`:assistant-app`, `:mcp-countries-server`) so commands
// like `gradlew :assistant-app:bootRun` keep working unchanged.

include("assistant-app", "mcp-countries-server")
project(":assistant-app").projectDir = file("services/assistant-app")
project(":mcp-countries-server").projectDir = file("services/mcp-countries-server")

