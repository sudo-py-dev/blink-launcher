pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        providers.gradleProperty("blinkSelectiveLiteRt").orNull?.let { path ->
            maven {
                url = uri(path)
                content { includeModule("com.blink.experimental", "litert-voice") }
            }
        }
        google()
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "blink-launcher"

include(":app")
include(":feature:launcher")
include(":core:ui")
include(":core:data")
include(":core:model")
include(":core:prediction")
include(":benchmark")
