plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("plugin.jpa") version "2.4.21"
    id("org.jlleitschuh.gradle.ktlint") version "12.1.2"
}

group = "ai.jhm"
version = "0.0.1-SNAPSHOT"
description = "commerce-agent-server"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

extra["springAiVersion"] = "2.1.0"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.apache.pdfbox:pdfbox:3.0.8")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("org.springframework.data:spring-data-redis")
    implementation("io.lettuce:lettuce-core")
    implementation("org.springframework.ai:spring-ai-starter-vector-store-pgvector")
    implementation("tools.jackson.module:jackson-module-kotlin")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testRuntimeOnly("com.h2database:h2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.MappedSuperclass")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    inputs.files(fileTree("docs") { include("**/*.pdf") })
}

fun registerPolicyPreview(taskName: String, entryPoint: String, summary: String) = tasks.register<JavaExec>(taskName) {
    group = "verification"
    description = summary
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("ai.jhm.commerceagentserver.policy.reader.$entryPoint")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}

tasks.named<JavaExec>("bootTestRun") {
    mainClass.set("ai.jhm.commerceagentserver.CommerceAgentServerApplicationKt")
    systemProperty("spring.profiles.active", "test")
    systemProperty("server.address", "127.0.0.1")
}

registerPolicyPreview("readPolicies", "PolicyPreviewKt", "Print policy PDF text by page")
registerPolicyPreview("chunkPolicies", "ChunkPreviewKt", "Export policy clauses to build/policies/chunks.json")

// KtLint must use its own Kotlin compiler instead of Spring Boot's managed version.
configurations.matching { it.name.startsWith("ktlint") }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin") {
            requested.version?.let { useVersion(it) }
        }
    }
}

ktlint {
    filter {
        exclude { it.file.invariantSeparatorsPath.contains("/generated/") }
    }
}
