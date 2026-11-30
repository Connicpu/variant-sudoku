plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("importCatalog") {
    group = "catalog"
    description = "Add one SudokuPad, f-puzzles, or JSON puzzle to a static catalog. Pass flags with --args."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("dev.connie.sudoku.catalog.CatalogToolKt")
    workingDir = rootProject.projectDir
}

tasks.register<JavaExec>("checkUnique") {
    group = "catalog"
    description = "Count solutions of a catalog puzzle JSON file, stopping at 2. Pass the path with --args."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("dev.connie.sudoku.solver.CheckUniqueKt")
    workingDir = rootProject.projectDir
}

tasks.register<JavaExec>("exportSampleCatalog") {
    group = "catalog"
    description = "Write the bundled sample puzzles into catalog/ as a hostable static catalog."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("dev.connie.sudoku.catalog.CatalogToolKt")
    workingDir = rootProject.projectDir
    args("--samples", "--out", "catalog")
}
