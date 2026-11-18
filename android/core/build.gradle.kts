import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
}

// Parity tests read params/ and parity/ straight from the repo root, the same files Python writes.
tasks.test {
    val repoRoot = rootDir.parentFile
    systemProperty("repoRoot", repoRoot.absolutePath)
    inputs.dir(repoRoot.resolve("params")).withPropertyName("params")
    inputs.dir(repoRoot.resolve("parity")).withPropertyName("parity")
}
