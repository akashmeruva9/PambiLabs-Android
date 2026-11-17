plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.hilt)
}

android {
    namespace = "com.pambilabs.core.i18n"
}

dependencies {
    implementation(libs.androidx.appcompat)
}
