pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "wx-lite-for-cfarers"
include(":app")
include(":core")
include(":play")
include(":pictures")
