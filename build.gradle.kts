// Збірка застосунку Orchestrate: Java 25, Spring Boot 4.1.1, Spring Modulith, JPA, Flyway.
// Єдина СУБД у всіх середовищах — PostgreSQL 17 (локально docker-compose.dev.yml, у тестах Testcontainers).
// Задачі: test (без браузерних *E2EIT), e2eTest (Playwright + Testcontainers), check (обидві).
plugins {
    java
    id("org.springframework.boot") version "4.1.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "genius.project"
version = "0.0.1-SNAPSHOT"
description = "orchestrate"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

extra["springModulithVersion"] = "2.1.1"
extra["springAiVersion"] = "2.0.1"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.thymeleaf.extras:thymeleaf-extras-springsecurity6")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("org.springframework.boot:spring-boot-starter-batch-jdbc")
    implementation("org.springframework.modulith:spring-modulith-starter-core")
    implementation("org.springframework.modulith:spring-modulith-events-api")

    implementation("org.springframework.ai:spring-ai-starter-model-google-genai")

    implementation("net.javacrumbs.shedlock:shedlock-spring:7.12.0")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:7.12.0")

    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.1")

    implementation(project(":orchestrate-notification-starter"))

    implementation("org.mapstruct:mapstruct:1.6.3")
    annotationProcessor("org.mapstruct:mapstruct-processor:1.6.3")

    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    implementation("io.jsonwebtoken:jjwt-api:0.13.0")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.13.0")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.13.0")

    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-thymeleaf-test")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-resttestclient")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")

    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.modulith:spring-modulith-bom:${property("springModulithVersion")}")
        mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
    }
}

// Кожен Spring-контекст у тестах закривається разом із планувальником. Graceful shutdown із
// application.properties (await-termination=true, 30s) змушував КОЖЕН контекст чекати 30 секунд на
// завершення задач, чого в тестах не потрібно: без цього повний прогін швидший на десятки хвилин.
springBoot {
    buildInfo()
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("spring.task.scheduling.shutdown.await-termination", "false")
    systemProperty("spring.task.execution.shutdown.await-termination", "false")
}

dependencies {
    testImplementation("com.microsoft.playwright:playwright:1.64.0")
}

val e2eTest = tasks.register<Test>("e2eTest") {
    description = "Наскрізні браузерні тести (*E2EIT) з Testcontainers і Playwright."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    include("**/*E2EIT*")
    systemProperty("e2e.artifacts.dir", layout.buildDirectory.dir("e2e-artifacts").get().asFile.path)
    shouldRunAfter(tasks.named("test"))
}

tasks.named<Test>("test") {
    exclude("**/*E2EIT*")
}

tasks.named("check") {
    dependsOn(e2eTest)
}

tasks.register<JavaExec>("installPlaywright") {
    description = "Завантажує Chromium для Playwright разом із системними залежностями."
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.microsoft.playwright.CLI"
    args("install", "--with-deps", "chromium")
}