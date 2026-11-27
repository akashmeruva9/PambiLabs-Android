plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.family"
    // Screenshot tests render the screens on the JVM with the app's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:security"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.serialization.json)

    // The owner scans the helper's QR in the app; the helper's phone draws it. Decoding and drawing are ZXing core.
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    // Screenshot tests (Roborazzi): `./gradlew :feature:family:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to feature/family/screenshots.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testRuntimeOnly(libs.junit.vintage.engine)
}

tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", providers.gradleProperty("roborazzi.record").getOrElse("false"))
}
