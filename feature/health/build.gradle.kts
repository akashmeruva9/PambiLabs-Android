plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.health"
    // Screenshot tests render the screens on the JVM with the app's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:emergency"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    // Screenshot tests (Roborazzi): `./gradlew :feature:health:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to feature/health/screenshots.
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
    // MockK attaches its agent to the test JVM, which can time out while the same JVM is busy rendering
    // Robolectric screenshots. A fresh JVM per test class, with room to work, avoids that.
    forkEvery = 1
    maxHeapSize = "2g"
    jvmArgs("-XX:+EnableDynamicAgentLoading")
}
