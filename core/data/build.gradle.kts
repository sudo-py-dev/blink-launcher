plugins {
    alias(libs.plugins.android.library)
    id("blink.android")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.room)
}

android.namespace = "com.blink.launcher.core.data"
room.schemaDirectory("$projectDir/schemas")

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.collections.immutable)
    api(projects.core.prediction)
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.ui)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore)
    implementation(libs.kotlinx.serialization.json)
    api(libs.androidx.work.runtime)
    api(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
}
