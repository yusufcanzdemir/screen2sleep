pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "screen2sleep"

// :core holds plain Kotlin (session rules, model runtimes) with no Android imports,
// so it runs in JVM unit tests and parity tests.
include(":core")
include(":app")
