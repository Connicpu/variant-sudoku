pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // The wasmJs browser target adds Node and Yarn distribution repositories.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "variant-sudoku"
include(":engine")
include(":shared")
include(":app")
include(":generator")
