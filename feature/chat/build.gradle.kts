plugins {
    alias(libs.plugins.pambi.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.pambilabs.feature.chat"
    // Screenshot tests render the screens on the JVM with the app's real resources.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:emergency"))
    // Saving a document to the user's files is confirmed with biometrics, as in Connections (Android rule 6).
    implementation(project(":core:security"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)

    // Screenshot tests (Roborazzi): `./gradlew :feature:chat:testDebugUnitTest -Proborazzi.record=true`
    // writes the images to feature/chat/screenshots.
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
