import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure-Kotlin core: no Android imports. Runtime dependencies: Kotlin stdlib + kotlinx-serialization-json (JSON for the gallery clients).
// Keep it that way so it can become a KMP module / be reused for Linux.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

testing {
    suites {
        val test by getting(JvmTestSuite::class) {
            useJUnitJupiter()   // Gradle supplies matching JUnit + launcher versions
        }
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
}
