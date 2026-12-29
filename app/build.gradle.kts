import java.security.SecureRandom
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val signingDir = rootProject.layout.projectDirectory.dir(".signing").asFile
val keystoreFile = signingDir.resolve("release.keystore")
val signingPropsFile = signingDir.resolve("keystore.properties")

fun keytoolExecutable(): String {
    val home = File(System.getProperty("java.home"))
    val candidates = listOf(File(home, "bin/keytool"), File(home, "../bin/keytool"))
    return candidates.firstOrNull { it.exists() }?.absolutePath ?: "keytool"
}

fun ensureLocalReleaseKeystore() {
    if (keystoreFile.exists() && signingPropsFile.exists()) return
    if (keystoreFile.exists() && !signingPropsFile.exists()) {
        throw GradleException(
            "Found ${keystoreFile.name} but keystore.properties is missing. " +
                "Restore the .signing directory from your backup. A new key cannot update an already installed app.",
        )
    }
    signingDir.mkdirs()
    val alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val password = buildString {
        val random = SecureRandom()
        repeat(24) { append(alphabet[random.nextInt(alphabet.length)]) }
    }
    val alias = "variant-sudoku"
    providers.exec {
        commandLine(
            keytoolExecutable(),
            "-genkeypair", "-v",
            "-keystore", keystoreFile.absolutePath,
            "-alias", alias,
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "10000",
            "-storepass", password,
            "-keypass", password,
            "-dname", "CN=Variant Sudoku, OU=Sideload, O=Local, C=US",
        )
    }.result.get()
    signingPropsFile.writeText(
        """
        storeFile=${keystoreFile.absolutePath}
        storePassword=$password
        keyAlias=$alias
        keyPassword=$password
        """.trimIndent() + "\n",
    )
    logger.lifecycle("Created a local release keystore at ${keystoreFile.absolutePath}. Back up .signing/ — it is not in git.")
}

ensureLocalReleaseKeystore()
val signingProps = Properties().apply {
    signingPropsFile.inputStream().use { load(it) }
}

val solveLogTokenFile = rootProject.layout.projectDirectory.file(".signing/solve-log-token").asFile
val solveLogToken = if (solveLogTokenFile.isFile) solveLogTokenFile.readText().trim() else ""

fun buildConfigString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "dev.connie.sudoku"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.connie.sudoku"
        minSdk = 26
        targetSdk = 36
        versionCode = 69
        versionName = "0.12.12"
        buildConfigField("String", "SOLVE_LOG_TOKEN", buildConfigString(solveLogToken))
    }

    signingConfigs {
        create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("personal") {
            dimension = "edition"
            buildConfigField("Boolean", "DAILY_EDITION", "false")
            buildConfigField("String", "CATALOG_BASE_URL", "\"https://sudoku.cczhome.net\"")
            buildConfigField("String", "SOLVE_LOG_URL", "\"https://sudoku.cczhome.net/api/solve-logs\"")
        }
        create("daily") {
            dimension = "edition"
            applicationId = "com.connieh.sudoku.daily"
            buildConfigField("Boolean", "DAILY_EDITION", "true")
            buildConfigField("String", "CATALOG_BASE_URL", "\"https://sudoku.connieh.com\"")
            buildConfigField("String", "SOLVE_LOG_URL", "\"https://sudoku.connieh.com/api/solve-logs\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            // Lets Play Console symbolicate native crashes (warning on upload).
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    debugImplementation("org.jetbrains.compose.ui:ui-tooling:1.13.0")
    testImplementation(project(":engine"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:1.13.0")
}

tasks.register<Copy>("packageApks") {
    group = "distribution"
    description = "Build a debug APK and a signed release APK and copy them to dist/."
    dependsOn("assembleDebug", "assembleRelease")
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    into(rootProject.layout.projectDirectory.dir("dist"))
    rename { name ->
        when (name) {
            "app-debug.apk" -> "variant-sudoku-debug.apk"
            "app-release.apk" -> "variant-sudoku-release.apk"
            else -> name
        }
    }
}
