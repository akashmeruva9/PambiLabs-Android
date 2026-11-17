import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("com.android.library")
            pluginManager.apply("de.mannodermaus.android-junit")

            extensions.configure<LibraryExtension> {
                compileSdk = COMPILE_SDK
                defaultConfig {
                    minSdk = MIN_SDK
                    consumerProguardFiles("consumer-rules.pro")
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                lint {
                    warningsAsErrors = true
                    // Upstream AndroidX lint jars may reference lint APIs newer/older than this AGP; not our code.
                    disable += "ObsoleteLintCustomCheck"
                    abortOnError = true
                }
                testOptions {
                    unitTests.isReturnDefaultValues = true
                }
            }
            extensions.configure<KotlinBaseExtension> { jvmToolchain(JVM_TOOLCHAIN) }

            dependencies {
                add("testImplementation", lib("junit-jupiter"))
                add("testRuntimeOnly", lib("junit-platform-launcher"))
                add("testImplementation", lib("mockk"))
                add("testImplementation", lib("turbine"))
                add("testImplementation", lib("kotlinx-coroutines-test"))
            }
        }
}
