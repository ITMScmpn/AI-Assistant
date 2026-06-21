// assistant-app — chat + RAG (pgvector) + MCP client (countries, weather).

import org.springframework.boot.gradle.tasks.run.BootRun

plugins {
    id("org.springframework.boot") version "4.0.7"
    id("io.spring.dependency-management") version "1.1.6"
    java
}

val springAiVersion: String by project
val testcontainersVersion: String by project
val wiremockVersion: String by project

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:$springAiVersion")
        mavenBom("org.testcontainers:testcontainers-bom:$testcontainersVersion")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    implementation("org.springframework.ai:spring-ai-starter-model-ollama")
    implementation("org.springframework.ai:spring-ai-starter-vector-store-pgvector")
    // RetrievalAugmentationAdvisor lives here in Spring AI 2.0.0
    // (replaces the legacy QuestionAnswerAdvisor; no spring-ai-advisors-vector-store artifact in 2.0.0).
    implementation("org.springframework.ai:spring-ai-rag")
    implementation("org.springframework.ai:spring-ai-starter-mcp-client")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.wiremock:wiremock-standalone:$wiremockVersion")
}

// Test task split — naming convention:
//   *Test.java   → `gradle test`            (unit)
//   *IT.java     → `gradle integrationTest` (Docker required)
//   *E2eIT.java  → `gradle e2eTest`         (requires E2E_OLLAMA=true)

tasks.named<Test>("test") {
    exclude("**/*IT.class")
}

val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Runs *IT integration tests (Testcontainers + WireMock)."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    include("**/*IT.class")
    exclude("**/*E2eIT.class")
    shouldRunAfter("test")
}

val e2eTest = tasks.register<Test>("e2eTest") {
    description = "Runs *E2eIT smoke tests against a real Ollama (requires E2E_OLLAMA=true)."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    include("**/*E2eIT.class")
    environment("E2E_OLLAMA", "true")
    shouldRunAfter("test")
}

tasks.named("check") { dependsOn(integrationTest) }

tasks.withType<BootRun>().configureEach {
    systemProperty("spring.profiles.active", System.getProperty("spring.profiles.active") ?: "")
}
