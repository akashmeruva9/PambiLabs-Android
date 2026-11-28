# Connecting the app to the backend

The app talks to `PambiLabs-Backend` (branch `python-port-plan-alignment` at the time of writing). The contract
is `docs/app-api.md` in that repo.

## What is real and what is not

| Part | State |
|---|---|
| Phone sign-in (OTP), tokens, refresh | Real. Tokens are encrypted at rest under a Keystore key. |
| Device key registration | Real. The key is registered after sign-up and renewed if biometrics change. |
| Chat messages and live stream (SSE) | Real. Messages carry the message id as the `Idempotency-Key`. |
| Approvals | Real. The device signs `pambi-approval-v1 / approval id / approve / quote hash`; the backend checks it. |
| Name and consent | **Real.** `PUT /v1/me/name` and `POST /v1/me/consents`. Consent includes an "I am 18 or older" confirmation (only the confirmation is kept, never a date of birth) and carries `CONSENT_TEXT_VERSION`; change it whenever the Terms, Privacy Policy or consent wording changes. |
| Chats | **Real.** Like ChatGPT: the app opens on a fresh chat, and the menu button (or a swipe from the left edge) opens a drawer with "New chat" and every past chat grouped by Today, Yesterday, the previous 7 days and older. A chat with work going on shows "Working" or "Needs you", so ordering food in one keeps going while you use another. The phone chooses a chat's id (a UUID) and sends it as `X-Pambi-Chat`; the backend runs each chat in its own lane (`user~chat`) and tags every reply with its chat. History is kept on the phone (Room, schema 3); deleting a chat (the "..." on its row) removes it on both sides and is refused while its task is running. The conversation from before there were chats stays, as "default". Not yet: listing chats started on another device (the backend has `GET /v1/chats`), and push notifications for a background task that finishes or needs you. |
| Voice | **Real.** The microphone in the chat records AAC (audio/mp4, up to 29 s) and sends it to `POST /v1/voice`. The microphone permission is asked for only on the first tap, with an explanation. The recording is never saved on the phone or the backend. Replies to a spoken message are also spoken back (an `audio` event, fetched from `GET /v1/audio/{id}` and played from memory); the text always shows too. "Speak replies" in Settings turns it off, and Pambi stops talking when the user taps the microphone or sends something. |
| Settings | **Real.** Name, saved addresses (add, remove, optionally pinned to where the phone is) and the location permission are all managed in Settings. Nothing but the consent screen is compulsory in onboarding. |
| Connections tab | **Real.** The third tab (formerly "Vault"; the module is still `feature/vault`). Biometric lock and `FLAG_SECURE` as before; its sheets and dialogs are secure too. Lists the apps and sites from `GET /v1/me/connections` (switch on/off, "Forget login", add a username and password), saved passwords (`/v1/me/secrets`: each is a name, an optional username, email or phone, and a password; the list shows the name and the username masked by the backend, like "ak•••@gmail.com"; the password never comes back, so the details sheet shows "Saved · encrypted" and Delete, never the password; older entries show "No username" and keep their note) and files (`/v1/me/files`: picked with the system document picker, read into memory only when uploading, never copied to the phone). Opening the picker is the one exception to "lock when the app goes to the background": the screen stays open while the picker is in front, for up to 2 minutes. |
| Explore tab and routines | **Real.** Routines from `/v1/me/routines` (list, create, edit, pause, delete, run now) and `/v1/me/routines/suggestions`, as in the "Routines" section of `docs/app-api.md`. The tab has two halves, Routines and Discover (the last one picked is kept while the app is open; the default is Routines when the user has any). Routines are grouped rows (Needs you, Scheduled, Tap to run, Paused) with filter pills, a search for longer lists, their schedule and next run in words, a status dot, and a compact one-tap action: Play to run, Review when it needs you, a spinner while it runs (Review and the spinner open the routine's own chat). Suggestions are a "Suggested" group. Discover searches the catalogue and filters it by category. A run never pays or submits: it stops at the review step like any chat task. A run refused with 409 is "still running"; a 202 with `"status": "skipped"` (today's task limit) is a plain message, not an error. Unknown schedule kinds show as "Custom" and are never sent back. Discover ("What Pambi can do") is a catalogue kept in the app (`feature/explore/Catalogue.kt`): a workflow is "New" for 45 days after its `addedOn` date; app-only services are listed as "Not yet". Not yet: opening a routine's chat from a push (the app has no push handling yet; the backend sends `data.type = "routine"` with the task id), and a routine's chat shows only what arrived on this phone. |
| Family mode | **Real** (backend `docs/family.md`, client `core/data/.../family` and `network/FamilyApi.kt`, screens `feature/family`). Helper side: Settings → Family. Linking by in-app QR scan (CameraX + ZXing core; the value must be exactly `pambi-family-v1:fin-…:<secret>` or nothing is sent) or by 8-digit code (scam warning first; refused while `AudioManager` reports a call). Accept, confirm and widening scopes are signed with the approval key (`pambi-family-v1 / link id / verb / sorted scopes without sos / consent version`) after BiometricPrompt, with the screen lock allowed on Android 11+. Narrowing, keep, decline and quiet removal need no signature. Digest items and alerts are worded from the app's own strings; unknown item kinds and alert kinds are skipped; only a name, the owner's own goal (task_details), a registrable domain and a checked amount come from the server. A helper's reply arrives as a stream `message` with `from.kind = "helper"`: stored as their words (Room v7, `senderName`), shown as "From Riya", never as Pambi's and never tied to a task; its `audio` event is spoken like any reply. **No push handling yet** (no Firebase in the app): updates arrive through the stream's `family` event (screens refetch) and when a screen opens or comes back to the front. The owner's "Call" and SOS contact is picked with the system picker (no contacts permission) and kept only on the phone, encrypted under its own Keystore key. Not yet: "Do it for Papa" (`share_addresses` shown off and locked), medicine reminders, the daily spoken reminder during code-path cooling-off, translations of the new strings (the app ships English only today). |
| Simple mode | **Real.** `GET /v1/me` `ui_mode`/`text_scale` and `PUT /v1/me/ui`, toggled in Settings (with a text size: normal, large, larger, largest). A copy is kept in DataStore so the app opens straight on the simple home; it is refreshed from the backend at start. In simple mode there is no tab bar, every screen has a big Back button, body text is 20sp or more, text size multiplies the phone's own up to 200%, nothing auto-dismisses, and approvals open the big approval screen (`feature/approval/SimpleApprovalScreen.kt`, same signing as the normal one, `FLAG_SECURE`, no countdown). Words the app says itself (an approval card, a suggestion, who wants to link) are read with Android's text-to-speech, preferring an offline voice; Pambi's replies use the backend's `audio` events as before. |
| Location | **Real.** Asked once, with the reason, on the first message or microphone tap (while the app is open only, never "all the time"). Sent as `X-Pambi-Location` with each message when allowed; read with the phone's own location service, no Google Play services. Saying no never blocks anything. |
| Address prefill | **Testing only.** Opening "Add an address" asks for the location and fills the street, city and PIN code from it using the phone's own geocoder (`GeocoderAddressLookup`). That asks Google's servers, so coordinates leave India: it answers nothing in a release build. Before the app ships, replace it with an approved provider (Ola Maps, MapmyIndia or self-hosted Nominatim in Mumbai) after a written residency check (CLAUDE.md section 2.1). |
| Certificate pinning | **Not yet.** Needs the real API certificates. |
| API client | **Interim hand-written** (`core/data/.../network`). Rule 3 says generate it from OpenAPI; replace it when the backend publishes the spec. |

## Run it against a backend on your computer

1. Start the backend with sign-in on (it prints each sign-in code to its log, development only):

   ```bash
   cd ../PambiLabs-Backend
   export PAMBI_ENV=dev AUTH_PEPPER=<16+ random characters> AUTH_SMS=console MEMORY_MODEL=off
   export LOGIN_VAULT_KEY=$(uv run python -m pambi.cli.task -genkey)
   uv run python -m pambi.server          # listens on :8080
   ```

   The agent needs a model (Bedrock, or `LLM_PROVIDER=anthropic` with a key) to do real tasks.

2. Build the app pointing at it. `10.0.2.2` is the emulator's name for your computer; debug builds allow plain HTTP to it:

   ```bash
   ./gradlew :app:installStagingDebug -Ppambi.apiBaseUrl=http://10.0.2.2:8080
   ```

   The override is refused for release builds.

3. Sign up in the app. Read the six-digit code from the backend's log line `DEV SMS: the sign-in code is ...`.

## How the backend's model maps onto the app's

The backend has one conversation with one current task. Pambi's replies arrive as `message` events.

- A reply that arrives while a new task is running carries that task's card; later replies update it. A task
  already over when it first replies (a greeting) gets no card.
- A quote becomes the approval screen. The screen shows the quote's fields and signs the quote's hash.
  An amount the app cannot read exactly is never offered for signing.
- A question or a code request stays a chat message; the user answers by typing.
- Cancelling a task works only for the backend's current task.

## Known gaps

- The stream is open whenever the user is signed in and online, including in the background. It should follow the
  app's foreground state until push notifications exist (backend has none yet).
- Signing in as a different user on the same phone does not clear the previous user's chat history in Room.
- `chooseOption` and payment prompts have no backend equivalent yet.
- The previous offline stand-in for a whole task (`FakeChatRemote`) was removed; use git history to get it back.
