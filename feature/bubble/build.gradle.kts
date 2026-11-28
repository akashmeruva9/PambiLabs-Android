plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.bubble"
    // Screenshot tests render the screens on the JVM with the app's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.kotlinx.serialization.json)
    // AppCompatActivity, so the per-app language also applies to the capture panel below API 33.
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    // On-device text recognition (Devanagari, which also reads Latin), through Play services: the model is not
    // in the APK and nothing is sent anywhere. It lets Pambi point at the words really on the screen.
    implementation(libs.mlkit.text.devanagari)

    // Screenshot tests (Roborazzi): `./gradlew :feature:bubble:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to feature/bubble/screenshots.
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
