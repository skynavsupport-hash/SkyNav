pluginManagement {
    repositories {
        google()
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
rootProject.name = "SkyNav"
include(":app")
// Platform-independent flight logic (vario, IGC, tasks, airspace, wind, thermals…), shared by Android and iOS
include(":shared")
