plugins {
    alias(libs.plugins.pambi.android.application)
    alias(libs.plugins.pambi.android.compose)
    alias(libs.plugins.pambi.android.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.junit5)
}

android {
    namespace = "com.pambilabs.app"

    defaultConfig {
        applicationId = "com.pambilabs.app"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    // API base URL comes from build config per flavor, never hardcoded in code.
    // For a backend on your own machine, pass -Ppambi.apiBaseUrl=http://10.0.2.2:8080 (the emulator's address for
    // your computer). Debug builds only: it is refused for any release task.
    val apiOverride = providers.gradleProperty("pambi.apiBaseUrl").orNull
    if (apiOverride != null) {
        check(gradle.startParameter.taskNames.none { it.contains("release", ignoreCase = true) }) {
            "pambi.apiBaseUrl must not be used for a release build"
        }
    }

    flavorDimensions += "env"
    productFlavors {
        create("staging") {
            dimension = "env"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            buildConfigField("String", "API_BASE_URL", "\"${apiOverride ?: "https://api.staging.pambilabs.com"}\"")
            buildConfigField("String", "WEB_BASE_URL", "\"https://pambilabs.com\"")
            buildConfigField("String", "SUPPORT_EMAIL", "\"support@pambilabs.com\"")
            // The App Link host (must match WEB_BASE_URL), used by the manifest's intent filters.
            manifestPlaceholders["webHost"] = "pambilabs.com"
        }
        create("prod") {
            dimension = "env"
            buildConfigField("String", "API_BASE_URL", "\"${apiOverride ?: "https://api.pambilabs.com"}\"")
            buildConfigField("String", "WEB_BASE_URL", "\"https://pambilabs.com\"")
            buildConfigField("String", "SUPPORT_EMAIL", "\"support@pambilabs.com\"")
            // The App Link host (must match WEB_BASE_URL), used by the manifest's intent filters.
            manifestPlaceholders["webHost"] = "pambilabs.com"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:i18n"))
    implementation(project(":core:data"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:task"))
    implementation(project(":feature:approval"))
    implementation(project(":feature:explore"))
    implementation(project(":feature:scam"))
    implementation(project(":feature:vault"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:bubble"))
    implementation(project(":feature:health"))
    implementation(project(":core:emergency"))
    implementation(project(":feature:family"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
}
