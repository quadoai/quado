pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}

rootProject.name = "Quadrant"

// The app is three pieces: everything that is just Kotlin (models, storage shape, Quado)
// lives in `shared`, and each platform brings its own shell around it.
include(":shared")
// The screens every system draws (Compose Multiplatform), Phase B.
include(":ui")
// The desktop CI machines have no Android SDK, and do not need one. QUADRANT_DESKTOP_ONLY=1
// leaves the phone app out of the build entirely.
if (System.getenv("QUADRANT_DESKTOP_ONLY") != "1") {
    include(":androidApp")
    include(":modelpack")
}
include(":desktopApp")
