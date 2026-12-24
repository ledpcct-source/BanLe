rootProject.name = "BanLe"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")
val iosDeviceOnly = providers.gradleProperty("iosDeviceOnly")
    .map { it.toBoolean() }
    .getOrElse(false)
if (!iosDeviceOnly && file("licenseAdminTool").exists()) {
    include(":licenseAdminTool")
}
if (!iosDeviceOnly && file("licenseAdminMobile").exists()) {
    include(":licenseAdminMobile")
}
