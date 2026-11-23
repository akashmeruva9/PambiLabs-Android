plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.chat"
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)
}
