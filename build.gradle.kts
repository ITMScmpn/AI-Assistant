// Root build — shared configuration applied to all subprojects via convention.
//
// We do NOT apply the Spring Boot plugin here; only subprojects with a runnable
// application apply it. The dependency-management plugin is also subproject-scoped.

plugins {
    java
}

allprojects {
    group = "ai.assistant"
    version = "0.1.0-SNAPSHOT"
}

subprojects {
    apply(plugin = "java")

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all", "-Xlint:-processing"))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // Surefire/Failsafe convention preserved: *Test = unit, *IT = integration.
        // Opt in via -PintegrationTests=true (or check.dependsOn(integrationTest) in modules).
        testLogging {
            events("passed", "skipped", "failed")
            showStandardStreams = false
        }
    }
}

