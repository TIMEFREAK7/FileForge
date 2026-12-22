pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal {
            // The portal's copies of the Kotlin plugin descriptors differ from Maven Central's, which are the ones pinned.
            content { excludeGroupByRegex("org\\.jetbrains\\.kotlin.*") }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "FileForge"

include(":app")
include(":core")
include(":engine-image")
include(":engine-media")
include(":engine-pdf")
include(":jobs")
// Deliberately requests INTERNET so CI can prove the S1 check fails on it.
include(":tools:permission-canary")
