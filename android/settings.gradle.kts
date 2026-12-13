pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Mirror of Maven Central (Google-hosted). Listed first because repo.maven.apache.org
        // may rate-limit (HTTP 429) shared CI/VM IPs. Keep Central last as fallback for unmirrored plugins.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        gradlePluginPortal()
        mavenCentral()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Mirror of Maven Central (Google-hosted). Listed first because repo.maven.apache.org
        // may rate-limit (HTTP 429) shared CI/VM IPs. Central stays as a fallback below.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "android"
include(":app")
