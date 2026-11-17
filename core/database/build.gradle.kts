plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.hilt)
    alias(libs.plugins.androidx.room)
}

android {
    namespace = "com.pambilabs.core.database"
}

room {
    // Schemas are committed so migrations can be tested and reviewed.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
}
