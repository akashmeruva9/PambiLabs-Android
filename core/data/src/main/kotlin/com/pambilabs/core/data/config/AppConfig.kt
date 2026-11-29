package com.pambilabs.core.data.config

/** Environment values supplied by the app module from per-flavor build config. Never hardcode these. */
data class AppConfig(
    /** e.g. https://api.pambilabs.com, no trailing slash. */
    val apiBaseUrl: String,
    /** e.g. https://pambilabs.com; legal pages live under it. */
    val webBaseUrl: String,
    val supportEmail: String,
    val versionName: String,
    /**
     * Debug builds only: the in-app secure page may load over plain http from localhost or 127.0.0.1 (a backend on
     * the developer's computer, reached through `adb reverse`). Always false in a release build.
     */
    val allowLocalHttp: Boolean = false,
) {
    val privacyUrl: String get() = "$webBaseUrl/privacy"
    val termsUrl: String get() = "$webBaseUrl/terms"
}
