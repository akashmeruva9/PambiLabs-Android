import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Feature modules: library + Compose + Hilt + shared UI deps. They never depend on other features. */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("pambi.android.library")
            pluginManager.apply("pambi.android.compose")
            pluginManager.apply("pambi.android.hilt")

            dependencies {
                add("implementation", project(":core:designsystem"))
                add("implementation", project(":core:i18n"))
                add("implementation", lib("androidx-lifecycle-runtime-compose"))
                add("implementation", lib("androidx-lifecycle-viewmodel-compose"))
                add("implementation", lib("androidx-hilt-navigation-compose"))
                add("implementation", lib("kotlinx-coroutines-android"))
            }
        }
}
