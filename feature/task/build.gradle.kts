plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.task"
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)
}
