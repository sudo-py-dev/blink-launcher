plugins {
    alias(libs.plugins.android.library)
    id("blink.android")
}

android.namespace = "com.blink.launcher.feature.launcher"

dependencies {
    implementation(projects.core.ui)
    implementation(projects.core.data)
    implementation(projects.core.prediction)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
}
