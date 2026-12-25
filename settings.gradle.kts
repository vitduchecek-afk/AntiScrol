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
// The present AntiScrol: limits endless scrolling in the official apps. Named after its first version.
include(":youtube", ":youtube-core", ":youtube-fake", ":instagram-fake", ":social-fake")
