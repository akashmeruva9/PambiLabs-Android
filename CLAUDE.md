# PambiLabs Android — Rules

The project-wide rules in `docs/PROJECT-RULES.md` always apply. Plan: `docs/PLAN.md`.

## Stack
Kotlin 2.x · Jetpack Compose + Material 3 · Hilt · Coroutines/Flow · Navigation Compose (type-safe) · Retrofit/OkHttp with an OpenAPI-generated client · Room · DataStore · WorkManager · FCM · minSdk 26.

## Rules
1. **Architecture:** UDF/MVVM. Each ViewModel exposes one immutable `StateFlow<UiState>` and takes events as function calls. Composables are stateless where possible. No business logic in composables.
2. **Modules:** `feature/*` modules never depend on each other. Shared code lives in `core/*`. Use the convention plugins from `build-logic/` and never duplicate Gradle config.
3. **The API client is generated** from the backend OpenAPI spec. Never hand-write DTOs for backend endpoints. Tolerate unknown fields and enum values.
4. **No hardcoded strings.** Everything goes in `strings.xml` with plurals and formatting args. Format currency and numbers for the Indian locale (₹1,23,456).
5. **Accessibility:** every interactive element has a content description or semantics, touch targets are ≥48dp, layouts work at 200% font scale and in RTL.
6. **Security:**
   - No secrets or API keys in the app.
   - Credentials are never stored or cached on the device.
   - Use `FLAG_SECURE` on the Vault, approval and OTP screens.
   - Approvals and Vault writes need a BiometricPrompt and a signature from the Keystore key.
   - Certificate pinning is on.
7. **Push payloads are opaque IDs.** Fetch details over the API.
8. **No third-party SDK that sends data outside India.** No Firebase Analytics or Crashlytics. Use the Sentry SDK against our self-hosted GlitchTip in Mumbai, and send product events only to our own `/v1/events`. No PostHog or any other analytics SDK.
9. **Permissions are just-in-time, with an explanation.** Never request a permission at launch.
10. **Performance:** test on a low-end reference device and a throttled network. Keep baseline profiles up to date. No main-thread I/O (StrictMode on in debug).
11. **Tests:** ViewModels get unit tests (JUnit 5, MockK, Turbine). Critical flows (onboarding, approval, Vault) get Compose UI tests. Design-system components get Roborazzi screenshot tests, including large-font and RTL variants.
12. **Tooling must pass in CI:** Spotless (ktlint), detekt, Android Lint (warnings as errors), unit and UI tests, assemble.
