pluginManagement {
    repositories {
        google()
        // Maven Central rate-limits GitHub runner IPs (429/403 on plugins & jars); try Google's official mirror first.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "SmartAgroAndroid"
include(":app", ":baselineprofile")
