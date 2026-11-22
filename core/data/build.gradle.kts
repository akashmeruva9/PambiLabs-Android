plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.core.data"
}

dependencies {
    implementation(project(":core:database"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.okhttp.mockwebserver)
}
