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
        manifestPlaceholders["blinkAppLabel"] = "@string/app_name"
        versionCode = 6
        versionName = "0.3.1-beta"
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
            manifestPlaceholders["blinkDebugComponentsEnabled"] = "true"
            if (providers.gradleProperty("blinkPreview").orNull == "true") {
                manifestPlaceholders["blinkDebugComponentsEnabled"] = "false"
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview"
                manifestPlaceholders["blinkAppLabel"] = "Blink AI Preview"
            }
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
    debugImplementation(libs.timber)
    debugImplementation(libs.leakcanary)
    baselineProfile(projects.benchmark)
}
