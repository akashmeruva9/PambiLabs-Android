plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.settings"
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.kotlinx.serialization.json)
}
