// Збірка застосунку Orchestrate: Java 25, Spring Boot 4.1.1, Spring Modulith, JPA, Flyway.
// Єдина СУБД у всіх середовищах — PostgreSQL 17 (локально docker-compose.dev.yml, у тестах Testcontainers).
// Задачі: test (усі тести), unitTest, integrationTest, e2eTest (категорії за тегами), check (запускає test).
plugins {
    java
    jacoco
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

// Покриття: JaCoCo збирає дані з усіх тестових задач і будує HTML та XML (XML — для SonarQube).
jacoco {
    toolVersion = "0.8.16"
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

// У тестах планувальник не чекає завершення задач: graceful shutdown із application.properties
// додає до 30 секунд на кожен Spring-контекст. Продакшн-конфігурація не змінюється.
springBoot {
    buildInfo()
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("spring.task.scheduling.shutdown.await-termination", "false")
    systemProperty("spring.task.execution.shutdown.await-termination", "false")
    // Каталог артефактів Playwright (використовують лише e2e-тести).
    systemProperty("e2e.artifacts.dir", layout.buildDirectory.dir("e2e-artifacts").get().asFile.path)
}

dependencies {
    testImplementation("com.microsoft.playwright:playwright:1.64.0")
}

// Категорії тестів за тегами анотацій @IntegrationTest (integration) і @E2ETest (e2e).
// Усі три задачі використовують ті самі класи й classpath, що й test.
val testClasses = sourceSets["test"].output.classesDirs
val testClasspath = sourceSets["test"].runtimeClasspath

val unitTest = tasks.register<Test>("unitTest") {
    description = "Юніт-тести без тегів integration і e2e (без Docker)."
    group = "verification"
    testClassesDirs = testClasses
    classpath = testClasspath
    useJUnitPlatform {
        excludeTags("integration", "e2e")
    }
}

val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Інтеграційні тести з тегом integration (Spring-контекст і Testcontainers)."
    group = "verification"
    testClassesDirs = testClasses
    classpath = testClasspath
    useJUnitPlatform {
        includeTags("integration")
    }
}

val e2eTest = tasks.register<Test>("e2eTest") {
    description = "Наскрізні браузерні тести з тегом e2e (Playwright і Testcontainers)."
    group = "verification"
    testClassesDirs = testClasses
    classpath = testClasspath
    useJUnitPlatform {
        includeTags("e2e")
    }
    shouldRunAfter(tasks.named("test"))
}

tasks.register<JavaExec>("installPlaywright") {
    description = "Завантажує Chromium для Playwright без системних залежностей."
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.microsoft.playwright.CLI"
    // --with-deps тягне список пакетів Playwright, у якому є видалені з Ubuntu 24.04 шрифти
    // (fonts-freefont-ttf, fonts-tlwg-loma-otf), тому системні бібліотеки ставить CI-крок.
    args("install", "chromium")
}
// Виключення з покриття: DTO, JPA-сутності, форми веб-шарів, конфігурація, згенеровані MapStruct і
// головний клас застосунку. Логіка домену й сервісів лишається в звіті повністю.
val coverageExclusions = listOf(
    "**/dto/**",
    "**/*Entity*.class",
    "**/web/*Form.class",
    "**/web/*View.class",
    "**/*Configuration*.class",
    "**/*Config*.class",
    "**/*MapperImpl.class",
    "**/*Application.class"
)

// Звіт покриття кореневого модуля. Дані беруться з усіх *.exec у каталозі збірки, тому звіт
// однаково працює після test, unitTest, integrationTest або e2eTest. Тести самі не запускаються:
// задача лише йде після них, тому ./gradlew test jacocoTestReport дає звіт за один виклик.
// У check задача не входить: покриття збирається окремим викликом, CI його не будує.
tasks.named<JacocoReport>("jacocoTestReport") {
    mustRunAfter(tasks.withType<Test>())
    // Каталог звіту чистимо: інакше в ньому лишаються сторінки класів, які вже виключені.
    doFirst { delete(layout.buildDirectory.dir("reports/jacoco/test")) }
    reports {
        xml.required = true
        html.required = true
    }
    classDirectories.setFrom(
        files(classDirectories.files.map { directory ->
            fileTree(directory).matching {
                coverageExclusions.forEach { exclude(it) }
            }
        })
    )
    executionData.setFrom(fileTree(layout.buildDirectory.dir("jacoco")).include("**/*.exec"))
}

// Агрегований звіт обох модулів: корінь і підпроєкт стартера сповіщень.
val starterBuildDirectory = project(":orchestrate-notification-starter").layout.buildDirectory
tasks.register<JacocoReport>("jacocoAggregatedReport") {
    description = "Агрегований звіт покриття обох модулів; спершу виконує тести кореня і стартера."
    group = "verification"
    dependsOn(tasks.named("test"))
    dependsOn(project(":orchestrate-notification-starter").tasks.named("test"))
    doFirst { delete(layout.buildDirectory.dir("reports/jacoco/aggregated")) }
    executionData.setFrom(
        fileTree(layout.buildDirectory.dir("jacoco")).include("**/*.exec"),
        fileTree(starterBuildDirectory.dir("jacoco")).include("**/*.exec")
    )
    classDirectories.setFrom(
        files(
            sourceSets["main"].output.classesDirs.asFileTree.matching {
                coverageExclusions.forEach { exclude(it) }
            },
            project(":orchestrate-notification-starter").sourceSets["main"].output.classesDirs.asFileTree.matching {
                coverageExclusions.forEach { exclude(it) }
            }
        )
    )
    sourceDirectories.setFrom(
        files(
            sourceSets["main"].allSource.sourceDirectories,
            project(":orchestrate-notification-starter").sourceSets["main"].allSource.sourceDirectories
        )
    )
    reports {
        xml.required = true
        html.required = true
        html.outputLocation = layout.buildDirectory.dir("reports/jacoco/aggregated/html")
        xml.outputLocation = layout.buildDirectory.file("reports/jacoco/aggregated/jacocoAggregatedReport.xml")
    }
}
// Пороги покриття: line >= 80%, branch >= 70% на рівні всього проєкту. Задача окрема, у check і CI
// вона не входить: запускається вручну після тестів, на тих самих *.exec, що й звіт.
tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    mustRunAfter(tasks.withType<Test>())
    classDirectories.setFrom(
        files(classDirectories.files.map { directory ->
            fileTree(directory).matching {
                coverageExclusions.forEach { exclude(it) }
            }
        })
    )
    executionData.setFrom(fileTree(layout.buildDirectory.dir("jacoco")).include("**/*.exec"))
    violationRules {
        rule {
            element = "BUNDLE"
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.80".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = "0.70".toBigDecimal()
            }
        }
    }
}