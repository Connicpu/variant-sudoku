import java.security.SecureRandom
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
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
    exec {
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
    }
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

android {
    namespace = "dev.connie.sudoku"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.connie.sudoku"
        minSdk = 26
        targetSdk = 35
        versionCode = 54
        versionName = "0.11.10"
    }

    signingConfigs {
        create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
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
