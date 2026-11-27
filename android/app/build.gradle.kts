import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.screen2sleep"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.screen2sleep"
        minSdk = 28 // lowest level Health Connect supports
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Pilot APKs are signed with the key in android/keystore.properties (kept out of git). Without that file a
    // release build is left unsigned instead of failing, so anyone can still build it.
    val keystore = rootProject.file("keystore.properties")
    val signing =
        if (keystore.exists()) {
            val p = Properties().apply { keystore.inputStream().use { load(it) } }
            signingConfigs.create("release") {
                storeFile = rootProject.file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        } else {
            null
        }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
        debug {
            // `./gradlew :app:installDebug -Pr8check` shrinks the debug build the same way, so R8 can be tried on a
            // device over the existing install (same signing key, data kept).
            if (project.hasProperty("r8check")) {
                isMinifyEnabled = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.DEBUG gates the debug-only sample sleep writer
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

/**
 * Packs params/ *.json and shared/app_categories.json from the repo root into the APK assets,
 * as assets/params/ and assets/shared/, so the app always ships the files Python exported.
 */
abstract class CopyModelAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val params: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val categories: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun copy() {
        fs.sync {
            from(params) { into("params") }
            from(categories) { into("shared") }
            into(outputDir)
        }
    }
}

val copyModelAssets =
    tasks.register<CopyModelAssets>("copyModelAssets") {
        val repoRoot = rootDir.parentFile
        params.from(fileTree(repoRoot.resolve("params")) { include("*.json") })
        categories.set(repoRoot.resolve("shared/app_categories.json"))
    }

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyModelAssets, CopyModelAssets::outputDir)
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.health.connect.client)

    testImplementation(libs.junit)
}
