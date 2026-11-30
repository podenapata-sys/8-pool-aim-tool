pluginManagement {
    repositories {
        google()
        // Google-hosted mirror of Maven Central: avoids Maven Central rate limits (HTTP 429)
        // on large artifacts such as Robolectric's runtime jars.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google-hosted mirror of Maven Central: avoids Maven Central rate limits (HTTP 429)
        // on large artifacts such as Robolectric's runtime jars.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "PoolAimAssistant"
include(":app")
