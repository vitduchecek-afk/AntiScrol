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

rootProject.name = "AntiScrol"
include(":app", ":core")
// AntiScrol Shorts: limits Shorts in the official YouTube app.
include(":youtube", ":youtube-core", ":youtube-fake")
