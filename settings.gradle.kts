pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "FitTrack"
include(":app")
// Wear OS companion (separate APK; installed on the watch, not bundled into the phone app).
include(":wear")
