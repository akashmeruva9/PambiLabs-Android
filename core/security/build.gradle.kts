plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.hilt)
}

android {
    namespace = "com.pambilabs.core.security"
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    api(libs.androidx.biometric)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
