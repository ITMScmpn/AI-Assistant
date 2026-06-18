// mcp-countries-server — Spring AI MCP server wrapping restcountries.com.

plugins {
    id("org.springframework.boot") version "4.0.7"
    id("io.spring.dependency-management") version "1.1.6"
    java
}

val springAiVersion: String by project
val wiremockVersion: String by project

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:$springAiVersion")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    // Spring AI: MCP server (WebMVC / SSE)
    implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")

    // Test
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.wiremock:wiremock-standalone:$wiremockVersion")
}

tasks.named<Test>("test") {
    exclude("**/*IT.class")
}

val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Runs *IT integration tests (WireMock-backed)."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    include("**/*IT.class")
    shouldRunAfter("test")
}

tasks.named("check") { dependsOn(integrationTest) }

