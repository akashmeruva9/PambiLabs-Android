plugins {
    alias(libs.plugins.pambi.android.application)
    alias(libs.plugins.pambi.android.compose)
    alias(libs.plugins.pambi.android.hilt)
    alias(libs.plugins.kotlin.serialization)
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
    flavorDimensions += "env"
    productFlavors {
        create("staging") {
            dimension = "env"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            buildConfigField("String", "API_BASE_URL", "\"https://api.staging.pambilabs.com\"")
            buildConfigField("String", "WEB_BASE_URL", "\"https://pambilabs.com\"")
            buildConfigField("String", "SUPPORT_EMAIL", "\"support@pambilabs.com\"")
        }
        create("prod") {
            dimension = "env"
            buildConfigField("String", "API_BASE_URL", "\"https://api.pambilabs.com\"")
            buildConfigField("String", "WEB_BASE_URL", "\"https://pambilabs.com\"")
            buildConfigField("String", "SUPPORT_EMAIL", "\"support@pambilabs.com\"")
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
    implementation(project(":feature:vault"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
