plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.compose)
}

android {
    namespace = "com.pambilabs.core.designsystem"
    // Screenshot tests render the components on the JVM with the module's real resources (fonts, icons).
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(libs.compose.material3)
    implementation(libs.androidx.activity.compose)

    // Screenshot tests (Roborazzi): `./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to core/designsystem/screenshots.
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
