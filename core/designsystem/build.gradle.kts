plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.compose)
}

android {
    namespace = "com.pambilabs.core.designsystem"
}

dependencies {
    api(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
}
