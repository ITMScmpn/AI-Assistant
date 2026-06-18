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
    // Web
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    // Spring AI: Ollama (chat + embeddings)
    implementation("org.springframework.ai:spring-ai-starter-model-ollama")

    // Spring AI: pgvector store
    implementation("org.springframework.ai:spring-ai-starter-vector-store-pgvector")

    // Spring AI: RAG advisor (RetrievalAugmentationAdvisor + VectorStoreDocumentRetriever).
    // NOTE: in Spring AI 2.0.0 the legacy QuestionAnswerAdvisor was superseded by
    // RetrievalAugmentationAdvisor, which lives in `spring-ai-rag` (NOT in a separate
    // `spring-ai-advisors-vector-store` artifact — that one does not exist in 2.0.0).
    implementation("org.springframework.ai:spring-ai-rag")

    // Spring AI: MCP client (SSE)
    implementation("org.springframework.ai:spring-ai-starter-mcp-client")

    // Test
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.wiremock:wiremock-standalone:$wiremockVersion")
}

// --- Test task split: unit (fast) vs integration (Testcontainers/WireMock) vs e2e (real Ollama) ---
//
// All tests live under src/test/java. Naming convention:
//   *Test.java   — unit tests, run by `gradle test`
//   *IT.java     — integration tests, run by `gradle integrationTest` (uses Docker)
//   *E2eIT.java  — end-to-end smoke tests, run by `gradle e2eTest` (requires E2E_OLLAMA=true)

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

// `gradle check` covers unit + integration (Docker required); e2e remains opt-in.
tasks.named("check") { dependsOn(integrationTest) }

tasks.withType<BootRun>().configureEach {
    // Helpful for IntelliJ's "Run with arguments" UX.
    systemProperty("spring.profiles.active", System.getProperty("spring.profiles.active") ?: "")
}



