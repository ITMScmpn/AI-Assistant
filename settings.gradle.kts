// Multi-project Gradle build for AI Assistant.
// PREFER_SETTINGS bypasses any corporate ~/.gradle/init.gradle that injects other repos.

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

// Modules live under services/<name>; the canonical Gradle path stays simple
// (`:assistant-app`, `:mcp-countries-server`) via projectDir overrides.
include("assistant-app", "mcp-countries-server")
project(":assistant-app").projectDir = file("services/assistant-app")
project(":mcp-countries-server").projectDir = file("services/mcp-countries-server")
