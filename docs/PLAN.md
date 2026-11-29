# PambiLabs Android — Implementation Plan

_v0.1 · 2026-11-15_

The Android app is the **primary product surface**. Users sign up, connect accounts, store their info, chat or speak tasks, watch progress, approve and pay here. The project-wide rules in `PROJECT-RULES.md` apply. Backend contract: `PambiLabs-Backend/api/openapi.yaml`.

> **Status: A0 scaffold in progress (2026-11-17: build-logic, design system, i18n, language screen, CI).** Originally a proposal. The OpenAPI contract mentioned here is planned; `PambiLabs-Backend` `main` has no code yet. On 2026-11-17 the team chose Python and Temporal for the backend (see `PambiLabs-Backend/docs/plan/DECISIONS.md`).

---

## 1. Product principles for this app

- **Language first, voice first.** The first screen is language selection, with voice prompts. The mic button is always one tap away.
- **Built for real Indian phones.**
  - minSdk 26 (Android 8.0), with targetSdk set to the latest stable.
  - Smooth on 2–3 GB RAM devices.
  - Download size below 15 MB.
  - Usable on 3G and on flaky connections.
- **One-tap trust.** Approvals are one tap plus fingerprint or face, and always show exactly what will happen: items, ₹ amount, address and recipient.
- **Zero-typing OTPs:**
  - For our own login, the SMS Retriever API reads the OTP with zero taps.
  - For third-party OTPs during tasks, the SMS User Consent API needs one tap.

## 2. Tech stack

| Concern | Choice |
|---|---|
| Language | Kotlin 2.x (K2), coroutines and Flow |
| UI | Jetpack Compose + Material 3, with a custom design system module that applies the website's theme (see [THEME.md](./THEME.md)) |
| Architecture | UDF / MVVM: `UiState` (immutable) → `ViewModel` → use cases → repositories |
| DI | Hilt |
| Navigation | Navigation Compose (type-safe routes), single Activity |
| Networking | OkHttp + Retrofit (or Ktor client) using the **client generated from OpenAPI**, kotlinx.serialization |
| Realtime | **SSE** (`GET /v1/stream`) over OkHttp with backoff and resume from `Last-Event-ID`, held only while the app is in the foreground. Background updates arrive as push. Sends are REST POSTs. |
| Local storage | Room (conversation and task cache, outbox), DataStore (prefs) |
| Secure storage | Android Keystore (device signing key, StrongBox when available), Tink for encrypting the local token blob. **No credentials stored on device.** |
| Background | WorkManager (outbox sync, uploads) |
| Push | FCM, with **opaque payloads** (`{type, task_id}`) only. The app fetches details over the API. |
| Auth helpers | SMS Retriever API, SMS User Consent API, BiometricPrompt (Class 3), Play Integrity API |
| Audio | MediaRecorder / AudioRecord → Opus, chunked upload to the backend (never directly to Sarvam) |
| Images | Coil 3 |
| Payments | UPI intent (`upi://pay`) with an app chooser. `<queries>` declares UPI apps for package visibility. |
| Deep links | Android App Links (`https://pambilabs.com/app/...`), verified through `pambilabs.com/.well-known/assetlinks.json` (served by PambiLabs-Web) |
| Identifiers | `applicationId = com.pambilabs.app`, root package `com.pambilabs`. API base `https://api.pambilabs.com` comes from build config per flavor (staging and prod). |
| Crash and analytics | Sentry SDK pointed at our **self-hosted GlitchTip in Mumbai**. Product events go to our own `/v1/events` endpoint (no third-party analytics SDK). No Firebase Analytics or Crashlytics, for data residency. |
| Feature flags | Served from our backend (AppConfig-backed) |
| Build | Gradle Kotlin DSL, version catalog (`libs.versions.toml`), convention plugins in `build-logic/` |
| Quality | ktlint (via Spotless), detekt, Android Lint (warnings as errors), Compose compiler metrics |
| Tests | JUnit 5, MockK, Turbine, kotlinx-coroutines-test, Compose UI tests, Roborazzi screenshot tests, Macrobenchmark + Baseline Profiles |
| CI/CD | GitHub Actions → signed AAB → Play Console internal → closed → production (staged rollout) using Gradle Play Publisher. Play App Signing. |

## 3. Module structure

```
PambiLabs-Android/
├── app/                          # Application, MainActivity, nav graph, DI wiring
├── build-logic/convention/       # shared Gradle conventions (android-library, compose, hilt, test)
├── core/
│   ├── designsystem/             # theme, typography (Noto Sans Indic), colors, components
│   ├── ui/                       # shared composables: TaskCard, ApprovalSheet, MicButton, EmptyState
│   ├── network/                  # generated OpenAPI client, auth interceptor, cert pinning, SSE
│   ├── data/                     # repositories
│   ├── database/                 # Room
│   ├── datastore/                # prefs
│   ├── security/                 # Keystore keys, signing, biometric, Play Integrity
│   ├── i18n/                     # locale mgmt, per-app language (AppCompat locales API)
│   ├── analytics/ observability/ # Sentry-SDK (GlitchTip) and own-event wrappers, PII-safe
│   └── testing/                  # fakes, test rules
├── feature/
│   ├── onboarding/               # language → value props → phone OTP → consents → permissions (just-in-time)
│   ├── chat/                     # home: conversation thread, text + voice input, task cards
│   ├── task/                     # task detail: live steps, screenshots, cancel
│   ├── approval/                 # approval sheet, biometric, UPI handoff
│   ├── otp/                      # OTP relay sheet (User Consent API / manual)
│   ├── vault/                    # connections (OAuth), saved logins, UPI IDs
│   ├── profile/                  # addresses, people (passengers/family), preferences
│   ├── activity/                 # audit log
│   ├── settings/                 # language, notifications, privacy (export/delete), linked channels
│   ├── scam/                     # Scam Shield: share-sheet "Is this a scam?", verdict card read aloud
│   ├── family/                   # family mode: simple home, link setup (QR/code + consent), who helps me, helper side
│   └── help/
└── benchmark/                    # macrobenchmarks, baseline profile generator
```

Feature modules never depend on each other. They communicate through navigation routes and `core`.

## 4. Key screens and flows

1. **Onboarding (under 60 s).**
   - Pick a language. Each language name is shown in its own script ("हिन्दी", "தமிழ்"…), and a voice greeting plays in the chosen language.
   - Three value-prop cards, which the user can skip.
   - Phone number, prefilled with the Phone Number Hint API. The OTP is read automatically.
   - Name.
   - Consent screen in plain language.
   - Done. **Permissions are requested only when they're first needed**, with an explanation (mic on first voice use, notifications after the first task).
2. **Home / chat.**
   - A single thread with rich task cards (status, ETA, actions) and quick-action chips ("Order food", "Book bus", "Book cab") that are personalized from history.
   - Large mic button with hold-to-talk or tap-to-toggle and a live waveform. The transcript appears so the user can confirm or edit.
   - Messages queue in the Room outbox when offline and send when the connection returns.
   - **Composer** (30 Nov 2026, `feature/chat/ChatComposer.kt`): ＋ at the start opens "More ways to ask" (Voice mode, Photo of a prescription → Health camera, Is this a scam? → Scam check, Government complaint → types a draft the user sends themselves, Screen help bubble → its settings). The mic is always there; send sits next to it when there is text, the voice-mode button when not. The "Try asking" ideas step aside while the keyboard is up or something is typed.
   - **Voice mode** (`feature/chat/voice/`): hands-free turns in a full-screen view. Pambi listens; 1.8 s of quiet ends the turn (a copy of the bubble's `SilenceDetector`, same values); the recording goes as a voice message (`sendVoice`), the backend's "🎤" echo and Pambi's reply show in large type, and the reply is spoken with the backend's Sarvam voice (the stream's `audio` event, played by `ChatRepository`). If no audio starts within 7 s, Android text-to-speech reads it in the app language. Then it listens again. Big Stop and End buttons; leaving the screen ends it. When a reply needs the user (review link, take-over, merchant-app link or a task in Needs you) the loop stops, says so, and offers "Open the review": voice mode never approves anything.
3. **Task detail.** A live timeline of steps in plain language ("Searching Swiggy for paneer biryani…"), plus optional screenshots and a cancel button.
4. **Choice picker.** Option cards with images, prices and ETAs, picked with one tap.
5. **Approval sheet.** This is the most important screen in the app.
   - It shows a summary built from structured data (merchant, items, ₹ total in large type, address, ETA, cancellation note).
   - The user confirms with a **BiometricPrompt** (falling back to the device credential). The app signs the approval payload with the Keystore key and sends it.
   - The payment step follows: open the UPI intent through the chooser, or show "Approve the request in your UPI app".
6. **OTP relay sheet.** "Swiggy sent an OTP to your phone." The SMS User Consent API offers to read it, and the user taps Allow. Manual entry is the fallback.
7. **Vault.**
   - **Connections:** one-tap OAuth with Swiggy, Zomato and Zepto.
   - **Saved logins:** add site credentials. These are write-only: after saving, the app shows only masked hints, and the user can delete them.
   - **UPI IDs.**
   - **Connection status:** each connected site shows valid or needs-login. "Log in again" opens the live-view login or the OTP relay (backend D16), so the cloud browser that does the tasks is the one that logs in.
   - Biometric gate on entry.
8. **Profile.**
   - Addresses with map pin and autocomplete.
   - People (family members and passengers, with age, gender and berth preference) so train and bus bookings are one shot.
9. **Activity log.** Everything the agent did, filterable, with receipts.
10. **Settings.** Language, notifications, linked channels (connect WhatsApp), data export, delete account, and a sign-out-all-devices option.
11. **Scam Shield ("Is this a scam?").** Entry points: the Android share sheet (`ScamShareActivity`, `ACTION_SEND` with `text/plain` or `image/*`, checked at once) and a "Stay safe" row at the top of Explore > Discover. A described call goes through the chat, by voice. The screen calls `POST /v1/scam/check` (backend `docs/app-api.md`, `docs/scam.md`) and shows a full-screen verdict card: colour plus icon plus words (never a green "safe"), the scam type, reasons, the spoken summary (played once when spoken replies are on, with a Listen again button), and the actions from the server's fixed list: call 1930 opens the dialler with `ACTION_DIAL` (the user presses call), Sanchar Saathi (Chakshu) and cybercrime.gov.in open in the browser, and "How to block this number" is an in-app guide. The app re-checks every number and link against the same list. `FLAG_SECURE` is on (the content may show an OTP). No SMS, call log, notification-listener or media permissions: Pambi sees only what the user shares; a picked or shared screenshot is downscaled to 1,600 px and re-encoded (no EXIF) before it is sent, and nothing is stored.
12. **Family mode** (built 27 Nov 2026; backend `docs/family.md`). An older person (owner) links with people they trust (helpers).
    - **Simple mode** (Settings → Simple mode, saved on the account): a home with one big microphone, Repeat, and four tiles (Needs you, Call, Ask family, Help/SOS), with a permanent "Riya helps you" line. Text size up to 200%.
    - **Owner:** scan the helper's QR in the app (CameraX + ZXing core, nothing leaves the phone to decode) or type the 8-digit code after a scam warning and an in-call check; a spoken consent screen with a switch per scope; accept with biometrics and the device signature. "Who helps me" lists helpers, what each sees (widening is signed), what they looked at, and Remove (quiet by default). Suggestions from family are read aloud with Yes / No. The big approval screen reads the card aloud; Pay is biometric plus signature, "Don't pay" stops the task, "Ask Riya" sends a help request. Voice never pays.
    - **Helper** (Settings → Family): a card per parent with a state chip and an unseen-alerts dot, Add a parent (rotating QR and code), and the parent's page (today's digest worded on the phone, alerts, help requests with text or voice replies, suggest a job, routines they suggested, what is shared and "Ask for more", digest time, Stop helping). A help task is a read-only card: only the parent can approve.

## 5. Security

- **TLS 1.3 + certificate pinning** (OkHttp `CertificatePinner` with primary and backup pins, plus a rotation plan). Network security config disallows cleartext.
- On first login the app creates a device key in Keystore (StrongBox when available), requires user authentication, and uses it to sign approvals and Vault writes.
- Play Integrity token on sign-up, approvals and Vault writes.
- `FLAG_SECURE` on the Vault, approval and OTP screens, which blocks screenshots and hides them from the recents preview.
- The app keeps no secrets and no API keys for Sarvam or LLMs. Everything goes through our backend.
- R8 full mode with obfuscation. Root and tamper checks are signals sent to the backend, not hard blocks.
- Clipboard: the app never reads it automatically.

## 6. Performance and size

- Baseline Profiles and a startup profile. Target cold start < 1.5 s on a low-end reference device.
- App Bundle with per-language and per-density splits. Fonts are downloaded on demand through the Downloadable Fonts provider.
- Images are cached and downsampled. The voice recorder uses Opus at 16 kHz mono.
- Track jank with JankStats. Use Compose stability rules and keep lazy list keys stable.
- Reference test devices: one ~₹8k Android Go phone, one mid-range phone and one recent flagship. Use network throttling profiles (3G, lossy).

## 7. Localization and accessibility

- Every string lives in `strings.xml` with translations for the launch languages (Hindi, English, Tamil, Telugu, Kannada, Marathi, Bengali, Gujarati, Malayalam, Punjabi, Odia), plus Urdu (RTL) later.
- Per-app language selection uses the AppCompat locales API. Numbers and currency are formatted for Indian conventions (₹1,23,456).
- Strings come from translators and are reviewed by native speakers. No machine translation ships without review.
- TalkBack labels on every interactive element, support for 200% font scaling, ≥48dp touch targets, and contrast ≥ 4.5:1. Screenshot tests run at large font sizes and in RTL.

## 8. Later: on-device executor (behind a flag)

- An `AccessibilityService` module that drives already-logged-in apps (Rapido, Ola, IRCTC Rail Connect) when the backend sends a device step.
- It requires a Play policy check, an accessibility-use declaration and a prominent disclosure screen. The user explicitly enables it per app.
- It runs only during an active task the user approved, shows a persistent overlay ("Pambi is working in Rapido — tap to stop"), and never touches UPI PIN screens.

## 9. Milestones

| # | Deliverable |
|---|---|
| A0 | Project scaffold, build-logic, design system, CI (lint, detekt, tests, build), GlitchTip and event-pipeline wiring, generated API client |
| A1 | Onboarding: language, phone OTP (SMS Retriever), consents, device key, Play Integrity |
| A2 | Chat with SSE streaming, text + voice input, offline outbox, push |
| A3 | Task detail, choice picker, approval sheet (biometric + signing), UPI handoff |
| A4 | Vault (OAuth connections, saved logins, UPI IDs), profile (addresses, people), OTP relay sheet |
| A5 | Activity log, settings (export/delete, link WhatsApp), full localization pass, accessibility audit |
| A6 | Performance pass (baseline profiles, low-end device testing), closed beta on Play → staged rollout |
| A7 | (Later) On-device executor behind a flag |
