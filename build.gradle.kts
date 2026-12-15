plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("multiplatform") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    kotlin("plugin.compose") version "2.5.0" apply false
    id("com.android.application") version "9.4.1" apply false
    id("com.android.kotlin.multiplatform.library") version "9.4.1" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
}

tasks.register("packageApks") {
    group = "distribution"
    description = "Build dist/variant-sudoku-debug.apk and dist/variant-sudoku-release.apk."
    dependsOn(":app:packageApks")
}
