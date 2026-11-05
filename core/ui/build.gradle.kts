plugins {
    alias(libs.plugins.android.library)
    id("blink.android")
}

android.namespace = "com.blink.launcher.core.ui"

dependencies {
    api(projects.core.model)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
}
