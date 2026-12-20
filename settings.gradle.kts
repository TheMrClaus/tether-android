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
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Tether"
include(":app")

// ta-gmyi: Baseline Profile generator + startup macrobenchmark (com.android.test, targets :app).
include(":baselineprofile")

// PLAN D7 modules. Package names stay `com.tether.app.*` everywhere; each
// Android module has its own `namespace` (and therefore its own R class).
include(":core:protocol")
include(":core:reducer")
include(":core:net")
include(":core:data")
include(":core:designsystem")
include(":feature:auth")
include(":feature:chat")
include(":feature:files")
include(":feature:office")
include(":feature:overview")
include(":feature:scheduled")
include(":feature:settings")
include(":feature:setup")
include(":feature:sidebar")
include(":feature:shell")

// PLAN D9 / T3.1: design-token generator (pure JVM; drives :core:designsystem's
// generateDesignTokens / verifyDesignTokens tasks).
include(":tools:design-tokens")
include(":editorbench")
