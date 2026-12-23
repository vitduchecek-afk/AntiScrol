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
// AntiScrol Plus: limits Reels and Shorts in the official Instagram and YouTube apps.
include(":youtube", ":youtube-core", ":youtube-fake", ":instagram-fake")
