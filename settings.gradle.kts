pluginManagement {
    repositories {
        google()
        mavenCentral()
        // Last resort for Kotlin plugin resolution, never for app dependencies.
        gradlePluginPortal {
            content { includeGroupByRegex("org[.]jetbrains[.]kotlin([.].*)?") }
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
rootProject.name = "PolarisBrowser"
include(":app")
