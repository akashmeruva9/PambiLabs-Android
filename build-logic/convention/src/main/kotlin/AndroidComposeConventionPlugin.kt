import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

            dependencies {
                add("implementation", platform(lib("compose-bom").get()))
                add("androidTestImplementation", platform(lib("compose-bom").get()))
                add("implementation", lib("compose-ui"))
                add("implementation", lib("compose-material3"))
                add("implementation", lib("compose-ui-tooling-preview"))
                add("debugImplementation", lib("compose-ui-tooling"))
                add("debugImplementation", lib("compose-ui-test-manifest"))
                add("androidTestImplementation", lib("compose-ui-test-junit4"))
            }
        }
}
