plugins {
    alias(libs.plugins.android.library)
    id("blink.android")
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.blink.launcher.feature.launcher"
    testOptions.unitTests.isIncludeAndroidResources = true
}

roborazzi.outputDir.set(file("src/test/screenshots"))

dependencies {
    implementation(projects.core.ui)
    implementation(projects.core.data)
    implementation(projects.core.prediction)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.litert)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    if (providers.gradleProperty("blinkPreview").orNull != "true") {
        debugImplementation(libs.compose.ui.test.manifest)
    }
}
