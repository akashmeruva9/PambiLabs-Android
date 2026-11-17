package com.pambilabs.core.data.config

/** Environment values supplied by the app module from per-flavor build config. Never hardcode these. */
data class AppConfig(
    /** e.g. https://pambilabs.com; legal pages live under it. */
    val webBaseUrl: String,
    val supportEmail: String,
    val versionName: String,
) {
    val privacyUrl: String get() = "$webBaseUrl/privacy"
    val termsUrl: String get() = "$webBaseUrl/terms"
}
