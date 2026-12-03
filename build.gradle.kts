import org.jlleitschuh.gradle.ktlint.reporter.ReporterType

buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    application
    jacoco
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(
        libs.versions.java
            .get()
            .toInt(),
    )
}

application {
    mainClass = "readinglist.MainKt"
}

dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    implementation(libs.jackson.core)
    implementation(libs.kotlinx.serialization.json)

    // Declared explicitly because repository metadata differs on where this lands:
    // Maven's module metadata keeps it compile-only, POM resolution puts it on the
    // runtime classpath too. Declaring it keeps the resolved graph identical in both
    // setups, so one dependency lock state covers them all.
    testImplementation(libs.apiguardian)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

ktlint {
    version.set(libs.versions.ktlint.engine)
    ignoreFailures.set(false)

    reporters {
        reporter(ReporterType.PLAIN)
        reporter(ReporterType.CHECKSTYLE)
    }
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)

    reports {
        html.required = true
        xml.required = true
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestReport)
}
