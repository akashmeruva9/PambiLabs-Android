plugins {
    alias(libs.plugins.pambi.android.library)
    alias(libs.plugins.pambi.android.compose)
    alias(libs.plugins.pambi.android.hilt)
}

android {
    namespace = "com.pambilabs.core.emergency"
    // Screenshot tests render the card on the JVM with the module's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

// The emergency card and the on-device trigger words. Shared by chat and health, so it is a core module: feature
// modules never depend on each other. It needs no network and no model.
dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    // Screenshot tests (Roborazzi): `./gradlew :core:emergency:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to core/emergency/screenshots.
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
