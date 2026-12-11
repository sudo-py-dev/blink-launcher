import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.Lint
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType

/**
 * Conventions for every Android module (app and libraries): SDK levels, Kotlin (built into AGP 9),
 * Compose, Hilt via KSP, strict lint and the shared test stack.
 *
 * Apply `com.android.application` or `com.android.library` first, then `blink.android`.
 */
class BlinkAndroidConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            pluginManager.apply("com.google.devtools.ksp")
            pluginManager.apply("com.google.dagger.hilt.android")

            val isApp = pluginManager.hasPlugin("com.android.application")
            check(isApp || pluginManager.hasPlugin("com.android.library")) {
                "blink.android needs com.android.application or com.android.library applied first"
            }

            if (isApp) {
                extensions.configure<ApplicationExtension> {
                    compileSdk { version = release(COMPILE_SDK) { minorApiLevel = COMPILE_SDK_MINOR } }
                    defaultConfig {
                        minSdk = MIN_SDK
                        targetSdk = TARGET_SDK
                    }
                    compileOptions {
                        sourceCompatibility = JavaVersion.VERSION_17
                        targetCompatibility = JavaVersion.VERSION_17
                    }
                    buildFeatures.compose = true
                    lint(::strictLint)
                }
            } else {
                extensions.configure<LibraryExtension> {
                    compileSdk { version = release(COMPILE_SDK) { minorApiLevel = COMPILE_SDK_MINOR } }
                    defaultConfig.minSdk = MIN_SDK
                    compileOptions {
                        sourceCompatibility = JavaVersion.VERSION_17
                        targetCompatibility = JavaVersion.VERSION_17
                    }
                    buildFeatures.compose = true
                    lint(::strictLint)
                }
            }

            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

            fun lib(alias: String) = libs.findLibrary(alias).get()
            dependencies {
                add("implementation", platform(lib("compose-bom")))
                add("implementation", lib("compose-ui-tooling-preview"))
                if (providers.gradleProperty("blinkPreview").orNull != "true") {
                    add("debugImplementation", lib("compose-ui-tooling"))
                }
                add("implementation", lib("hilt-android"))
                add("ksp", lib("hilt-compiler"))
                add("implementation", lib("kotlinx-coroutines-android"))
                add("testImplementation", lib("junit"))
                add("testImplementation", lib("kotlin-test"))
                add("testImplementation", lib("kotlinx-coroutines-test"))
                add("testImplementation", lib("turbine"))
            }
        }

    private fun strictLint(lint: Lint) {
        lint.warningsAsErrors = true
        lint.abortOnError = true
        lint.error += "MissingTranslation"
        // Dependency freshness is Renovate's job, not lint's.
        lint.disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable", "OldTargetApi")
        // Raised by stale lint jars inside third-party AARs, not by Blink code.
        lint.disable += "ObsoleteLintCustomCheck"
    }

    private companion object {
        // Latest AndroidX releases require compiling against 37; behavior stays pinned by targetSdk.
        const val COMPILE_SDK = 37
        const val COMPILE_SDK_MINOR = 2
        const val TARGET_SDK = 36
        const val MIN_SDK = 31
    }
}
