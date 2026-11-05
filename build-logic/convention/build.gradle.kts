plugins {
    `kotlin-dsl`
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
    compileOnly(libs.hilt.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("blinkAndroid") {
            id = "blink.android"
            implementationClass = "BlinkAndroidConventionPlugin"
        }
        register("blinkJvm") {
            id = "blink.jvm"
            implementationClass = "BlinkJvmConventionPlugin"
        }
    }
}
