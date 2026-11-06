import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("blink.android")
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.blink.launcher"
    defaultConfig {
        applicationId = "com.blink.launcher"
        versionCode = 3
        versionName = "0.1.2"
    }
    androidResources.generateLocaleConfig = true

    // Local: keystore.properties (gitignored). CI: BLINK_KEYSTORE_* environment variables.
    val keystoreProps =
        Properties().apply {
            rootProject
                .file("keystore.properties")
                .takeIf { it.exists() }
                ?.inputStream()
                ?.use(::load)
        }

    fun secret(
        key: String,
        env: String,
    ): String? = keystoreProps.getProperty(key) ?: System.getenv(env)
    val storePath = secret("storeFile", "BLINK_KEYSTORE_FILE")
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = secret("storePassword", "BLINK_KEYSTORE_PASSWORD")
                keyAlias = secret("keyAlias", "BLINK_KEY_ALIAS")
                keyPassword = secret("keyPassword", "BLINK_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            // en-XA / ar-XB pseudolocales catch truncation and RTL bugs before translators do.
            isPseudoLocalesEnabled = true
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(projects.feature.launcher)
    implementation(projects.core.ui)
    implementation(projects.core.data)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.profileinstaller)
    debugImplementation("com.google.ai.edge.litert:litert:2.3.0")
    debugImplementation(libs.timber)
    debugImplementation(libs.leakcanary)
    baselineProfile(projects.benchmark)
}
