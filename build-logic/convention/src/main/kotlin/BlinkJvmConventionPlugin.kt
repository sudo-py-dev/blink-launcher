import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/** Conventions for pure-Kotlin JVM modules (:core:model, :core:prediction): no Android imports allowed. */
class BlinkJvmConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            extensions.configure<KotlinJvmProjectExtension> { jvmToolchain(17) }

            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

            fun lib(alias: String) = libs.findLibrary(alias).get()
            dependencies {
                add("implementation", lib("kotlinx-coroutines-core"))
                add("testImplementation", lib("junit"))
                add("testImplementation", lib("kotlin-test"))
                add("testImplementation", lib("kotlinx-coroutines-test"))
            }
        }
}
