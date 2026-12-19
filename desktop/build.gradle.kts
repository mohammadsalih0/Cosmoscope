import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Linux/desktop viewer (phase 8). Swing + Java2D only, so there is nothing to download beyond :core.
// Run:   ./gradlew :desktop:run          Package: ./gradlew :desktop:installDist  (needs a Java 17+ runtime on the target)
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

application {
    mainClass.set("app.cosmoscope.desktop.MainKt")
}

testing {
    suites {
        val test by getting(JvmTestSuite::class) { useJUnitJupiter() }
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation(kotlin("test"))
}
