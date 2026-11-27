plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.vault"
    // Screenshot tests render the screens on the JVM with the app's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:security"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)

    // Screenshot tests (Roborazzi): `./gradlew :feature:vault:testStagingDebugUnitTest -Proborazzi.record=true`
    // writes the images to feature/vault/screenshots.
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
