import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("blink.android")
    alias(libs.plugins.baselineprofile)
}

val useSelectiveLiteRt = providers.gradleProperty("blinkSelectiveLiteRt").isPresent
val isBlinkPreview = providers.gradleProperty("blinkPreview").orNull == "true"

android {
    namespace = "com.blink.launcher"
    defaultConfig {
        applicationId = "com.blink.launcher"
        manifestPlaceholders["blinkAppLabel"] = "@string/app_name"
        versionCode = 1
        versionName = "0.0.1"
    }
    if (useSelectiveLiteRt) {
        packaging.dex.useLegacyPackaging = true
        packaging.jniLibs.useLegacyPackaging = true
        defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testBuildType = "release"
        sourceSets.getByName("androidTest").java.srcDir("src/selectiveLiteRtTest/kotlin")
    }
    // One APK per CPU type keeps each download small: the LiteRT voice runtime is several MB per
    // ABI. The universal APK still fits every phone. The selective LiteRT spike needs one APK.
    splits.abi {
        isEnable = !useSelectiveLiteRt
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64")
        isUniversalApk = true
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
            if (isBlinkPreview) {
                manifestPlaceholders["blinkDebugComponentsEnabled"] = "false"
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview"
                manifestPlaceholders["blinkAppLabel"] = "Blink AI Preview"
            }
            // en-XA / ar-XB pseudolocales catch truncation and RTL bugs before translators do.
            isPseudoLocalesEnabled = true
        }
        release {
            signingConfig = if (useSelectiveLiteRt) signingConfigs.getByName("debug") else signingConfigs.findByName("release")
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
    if (!isBlinkPreview) {
        debugImplementation(libs.leakcanary)
    }
    if (useSelectiveLiteRt) {
        androidTestImplementation(libs.androidx.test.ext.junit)
        androidTestImplementation(libs.androidx.test.runner)
    }
    baselineProfile(projects.benchmark)
}
