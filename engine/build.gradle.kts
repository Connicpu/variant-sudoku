import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    android {
        namespace = "dev.connie.sudoku.engine"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.junit.jupiter:junit-jupiter:5.11.4")
            runtimeOnly("org.junit.platform:junit-platform-launcher")
        }
        val jvmAndAndroidMain = create("jvmAndAndroidMain") {
            dependsOn(getByName("commonMain"))
        }
        getByName("jvmMain").dependsOn(jvmAndAndroidMain)
        getByName("androidMain").dependsOn(jvmAndAndroidMain)
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}

tasks.register("test") {
    group = "verification"
    description = "Run the engine tests on the JVM."
    dependsOn("jvmTest")
}

val jvmCompilation = (kotlin.targets.getByName("jvm") as KotlinJvmTarget).compilations.getByName("main")

fun JavaExec.engineMain(main: String) {
    dependsOn(jvmCompilation.compileTaskProvider)
    classpath(jvmCompilation.output.classesDirs, jvmCompilation.runtimeDependencyFiles)
    mainClass.set(main)
    workingDir = rootProject.projectDir
}

tasks.register<JavaExec>("importCatalog") {
    group = "catalog"
    description = "Add one SudokuPad, f-puzzles, or JSON puzzle to a static catalog. Pass flags with --args."
    engineMain("dev.connie.sudoku.catalog.CatalogToolKt")
}

tasks.register<JavaExec>("checkUnique") {
    group = "catalog"
    description = "Count solutions of a catalog puzzle JSON file, stopping at 2. Pass the path with --args."
    engineMain("dev.connie.sudoku.solver.CheckUniqueKt")
}

tasks.register<JavaExec>("exportSampleCatalog") {
    group = "catalog"
    description = "Write the bundled sample puzzles into catalog/ as a hostable static catalog."
    engineMain("dev.connie.sudoku.catalog.CatalogToolKt")
    args("--samples", "--out", "catalog")
}
