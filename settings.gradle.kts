pluginManagement {
    repositories {
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

plugins {
    id("com.anatero") version "2.5.0-2"
}

rootProject.name = "anatero-kmp-analytics"

include(":analytics")
include(":analytics-google")
include(":analytics-mixpanel")
include(":analytics-testing")

val releaseVersion = providers.fileContents(layout.rootDirectory.file("version.properties")).asText.get()
    .lines().single { it.startsWith("version=") }.substringAfter('=').trim()
gradle.beforeProject { version = releaseVersion }
