# Pambi Bubble (screen help) on Android

A floating Pambi bubble over any app. When the user taps it, they **share their screen** with Pambi (Android's own
consent dialog), then simply talk: Pambi listens, looks at the screen **as it is now** each time they ask, answers
aloud in a small card beside the bubble, and **points** at where to tap with a hand on the real screen. The
conversation carries on across screens until they stop sharing. Pambi never taps anything itself (project rules
§1A). Backend contract: `docs/app-api.md` → "Screen help (Pambi Bubble)" in PambiLabs-Backend; design: its
`docs/research/bubble-2026-11.md`.

## Where things are

| Piece | Code |
|---|---|
| API client (multipart `POST /v1/screen/ask`, `DELETE /v1/screen/sessions/{id}`, consent grant/withdraw) | `core/data/.../network/ScreenApi.kt`, `OkHttpPambiApi` |
| Repository, models, on-phone switches (`BubblePrefs`) | `core/data/.../screen/` |
| Settings page and the notice (consent) | `feature/bubble/.../settings/` (`BubbleSettingsDestination`) |
| Turning on/off (also withdraws consent and stops a share) | `feature/bubble/.../BubbleController.kt` |
| The bubble, the live card window and the guide overlay | `feature/bubble/.../service/BubbleService.kt`, `BubbleView`, `GuideViews` |
| Starting a share (mic + Android's dialog, draws nothing) | `feature/bubble/.../live/ShareActivity.kt` |
| The live share (one projection, newest frame in memory) | `feature/bubble/.../capture/LiveScreenService.kt`, `FrameEncoder`; maths in `FrameMath.kt` |
| The conversation (listen, look, answer, follow-up) | `feature/bubble/.../live/LiveConversation.kt`, `SilenceDetector.kt` |
| The card beside the bubble (Compose in an overlay window) | `feature/bubble/.../live/LiveCard.kt`, `OverlayComposeView.kt` |
| "Has the screen changed and settled?" for the guide | `feature/bubble/.../capture/ScreenSettle.kt` |

**The toggle:** Settings tab → **Screen help bubble** (shows On/Off) → the bubble's own page. Off: the notice with
"Turn on". Agreed: two quick steps (Display over other apps; on Xiaomi/Redmi/POCO also "Display pop-up windows while
running in the background"). On: a switch to turn it off. The bubble can also be turned off from its notification
("Turn off"), by dragging it onto the "×" that appears at the bottom centre while it is dragged, and by long-pressing
it (Minimise / Turn off → "Turn off the bubble?" → Turn off). **Every way of turning it off also
withdraws the `screen_help` consent** (`POST /v1/me/consents/withdraw`), so turning it on again shows the notice again.

## Flow

1. Tap the bubble (not sharing) → the see-through `ShareActivity` asks for the microphone if needed (once), then shows
   Android's "Start sharing?" dialog. On Android 14+ it is created with
   `MediaProjectionConfig.createConfigForDefaultDisplay()`, so it offers only "entire screen". Cancel → nothing happens.
2. Start → the activity (in front, so the microphone service type is allowed) starts `LiveScreenService`
   (`foregroundServiceType="mediaProjection|microphone"`) and finishes. The service keeps **one** projection,
   `VirtualDisplay` and `ImageReader` for the whole share (a token is single-use on Android 14+); the reader keeps only
   the newest frame in memory. **Nothing is sent while the user is quiet.** Its notification says "Sharing your
   screen with Pambi" with **Stop**; the bubble gets an accent ring.
3. Pambi listens at once. The small card (at most 300dp wide, beside the bubble, no dim, `FLAG_NOT_FOCUSABLE`, so the
   app underneath keeps working) shows "Listening…" with level bars. Listening ends by itself after ~1.8 s of quiet
   (`SilenceDetector`, from `MediaRecorder.maxAmplitude` every 100 ms; 29 s cap), or on a tap on the bubble. Listening
   also sends `POST /v1/screen/warm`, so the server's connections are open by the time the question arrives.
4. Then a **fresh** frame: Pambi's own windows go see-through for one frame, the newest frame is scaled to longest
   side 1280, checked for black (FLAG_SECURE apps come out black → "This app hides its screen", **nothing uploaded**),
   JPEG'd (≤1 MiB) in memory and sent with the question and the session id, so follow-ups keep context.
5. **Voice first.** The answer is spoken, not shown: its pieces (`answer.audio_parts`) are fetched all at once and
   played in order, so the first sentence starts as soon as it is ready. The card shows only a speaking wave with
   stop/replay, the scam verdict word when there is one, and **at most one** next step: **Call 1930** (dial only) when
   a scam is likely, else **Show me** when there are steps. The words show only with More → "Show words too" (kept),
   with TalkBack on, or when no voice came. Then Pambi listens once more for a follow-up ("Anything else?"); nothing
   said within 10 s → it stops listening. The header has the live dot, **More** (⋯) and **Stop**. More opens, inside
   the card, Explain, Translate, Is this a scam?, Report (scam answers), Do this for me, Show words, and Hide this
   card (the share goes on). Every surface is solid (no see-through backgrounds); tints are mixed onto the card colour.
6. **Show me**: the card steps aside and the guide is drawn over the real app: a full-screen
   `TYPE_APPLICATION_OVERLAY` with `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`, window alpha 0.8, cutout mode `ALWAYS`.
   Per step `gesture` (from the backend): **tap** = a hand that taps at the target with a ripple; **type** = a field
   outline with a blinking caret; **scroll_up/down** = gliding chevrons; **look** = a ring. A soft breathing glow and a
   pointer turns amber on a final button (Pay, Submit, Send…). Nothing to read is drawn on this layer (its window must
   stay at most 0.8 opaque for taps to pass through); the solid pill holds the step counter, a solid amber "You press
   this" on a final button, and Stop and Next / Done / Look again. Motions are under 300 ms each and stop with "Remove
   animations". Each step is spoken in **Pambi's voice and the session's language** (`steps[].audio`, fetched when the
   guide starts); the phone's TTS, in the session's language, only if that audio cannot be had. The step's words show
   in the pill only with words on, TalkBack on, or no voice; it is always announced to TalkBack.
7. **Looking again by itself** (only while sharing, only for tap and scroll steps, never on a final button or after
   the last step): the pill's window watches for outside touches (Android says only that a touch happened). After the
   user's own touch, `ScreenSettle` compares tiny 24×48 grey signatures of the live frames (made on the phone, never
   sent; Pambi's own pointer and pill are masked out): once the screen has changed and stayed still for 0.5 s, Pambi
   takes a fresh picture, asks for the next step and moves the pointer. Type steps wait for Next (the keyboard is a
   change too).
8. **Do this for me**: the app opens on a new chat with the suggested request **typed in, not sent**
   (`AppIntents.EXTRA_CHAT_DRAFT`); the user reads it and sends it. The share stops. The picture is never passed on.
9. The share ends on Stop (card or notification), Android's own status-bar chip, turning the bubble off, or 10 minutes
   with nothing asked; the server session is ended (`DELETE /v1/screen/sessions/{id}`).

**The bubble's look and moves:** a 48dp ink disc with Pambi's mark and a soft shadow, in a 56dp window (the touch
target). Three seconds after it was last touched it docks: the disc slides half past the edge and fades to 70%; a touch
brings it back. Drag: it snaps to the nearer edge. **Minimise** (long-press menu or TalkBack's
Minimise action) tucks it into a slim orange tab on the edge (48×64dp touch target); tap the tab to bring the bubble
back. While the card is open the bubble does not dock. TalkBack actions on the bubble:
Open, Minimise, Turn off the bubble; on the tab: Show the bubble, Turn off the bubble. Placement maths (edge snap,
docking, the "×" hit test) is in `service/BubbleLayout.kt`.

**Window context:** services are not visual contexts, so `BubbleService` and `LiveScreenService` use
`Screens.overlayContext()` (a `TYPE_APPLICATION_OVERLAY` window context on the default display) for their windows and
for the screen size. Asking a Service for the WindowManager is flagged on Android 11+ and can give wrong metrics.

Idle cost: one 56dp window and a foreground service that does nothing (no polling, no timers, no capture). The
bubble is a plain `View`, not Compose, to keep its memory small; the card's Compose UI loads only while sharing.
While sharing: the projection runs (Android draws it anyway), frames are only kept, not processed, except a tiny grey
signature every 120 ms while the guide watches for the user's tap.

## Bubble-only interface and grounding (29 Nov 2026)
- **The bubble is the interface.** While sharing there is no card: the bubble draws what Pambi is doing (a ring
  that breathes with the voice while listening, a turning arc while looking, a soft wave while speaking; still
  when "Remove animations" is on) and TalkBack hears each change. The only other things on screen are the pointer
  during a guide and, for 8 seconds after an answer, one solid chip with its next thing: Call 1930 on a likely
  scam, or "Open WhatsApp" when the next step is in another app. Words show only with "Show words", TalkBack, a
  failed voice, or a problem.
- **Long-press while sharing** opens the menu: Stop sharing, Explain, Translate, Is this a scam?, Do this for
  me, Show words, Hide bubble, Close menu (a touch outside closes it too). Turn off is in the notification.
- **Goal, plan, point.** What the user says is a goal; the server returns the whole plan. When step 1 is on this
  screen the guide starts at once while the answer is spoken (step 1 is not said twice); every tap re-looks and
  points at the next step.
- **On-device text (ML Kit, Devanagari model, also reads Latin; via Play services, not in the APK).** Each
  question sends the lines the phone read with their boxes; the server points by line, so the pointer lands on
  real text. Telugu is not read by ML Kit; the picture still carries it. Reading has a 900 ms cap.
- **Noise is ignored silently.** A sound under 450 ms of loudness (a cough) or one that never dips (a TV) is not
  sent; a transcript that is a filler is dropped by the server; a "not heard" never shows an error.
- **Language.** The bubble's words follow the language picked inside Pambi even when it changes while sharing.
- **Diagnosis.** `adb logcat -s PambiLive` shows when the system ended a share and how long after the last picture.

## Manifest (feature/bubble)

- `SYSTEM_ALERT_WINDOW`: the bubble and the guide. Requested through `ACTION_MANAGE_OVERLAY_PERMISSION` after our own
  notice, never at launch.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`: `BubbleService`, with
  `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` describing it.
- `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `FOREGROUND_SERVICE_MICROPHONE`: `LiveScreenService`.
- `POST_NOTIFICATIONS`: the bubble's notification with Turn off (asked right after "Turn on", Android 13+).
- `RECORD_AUDIO`: asked by `ShareActivity` the first time the user shares (refused → the card's buttons still work).
- **No `AccessibilityService`.** Pambi cannot read or tap other apps; it only sees the shared screen and points.

## Play policy checklist (before a store release)

- [ ] Play Console **foreground service declarations** for `mediaProjection`, `microphone` and `specialUse`, each with a
      short description and a **video**: turning the bubble on, tapping it, Android's share dialog, the card and the guide.
      `specialUse` is the riskiest; if Play refuses it, drop the keeper service and offer a Quick Settings tile instead.
- [ ] **Prominent disclosure and affirmative consent** in the app before the first capture: the notice on the bubble
      page (what is captured, when, where it goes, that it is not kept, that FLAG_SECURE screens stay hidden, that Pambi
      never presses buttons) and an explicit "Turn on" (nothing pre-ticked). Recorded as `screen_help` with
      `ScreenHelpRepository.CONSENT_VERSION`; change that version whenever the notice text changes.
- [ ] Android's own share dialog is shown for every share; the status-bar chip and our notification show while it runs.
- [ ] **FLAG_SECURE is respected**: black frames are never uploaded; no workaround is attempted.
- [ ] **Data safety form**: screen content and voice recordings are collected, shared with a service provider,
      processed ephemerally, encrypted in transit, not used for ads; users can turn the feature off (and withdraw).
- [ ] Privacy policy (pambilabs.com/privacy) has a bubble section, including other people's data visible on screen.
- [ ] No analytics or crash SDK sees screen content (rule §2.2). The picture is never written to disk or logged.

## Known limits

- Android hides other apps' overlays over its own Settings screens (and some system dialogs), so the bubble is not
  shown there; use another app to test.

- The card is drawn by a service: below API 33 the per-app language may not reach it (the phone's language is used).
- Typing a question is not offered in the card (an overlay would need focus); the chips work without the microphone.
- A screen that animates by itself (a carousel) can be taken for the user's change while the guide watches.
- Keyboard-open staleness is not detected from the overlay (rotation, resize and age are).
- Xiaomi: a failed launch (the share dialog didn't open within 1.5 s) brings the bubble back and posts a notification that opens
  MIUI's permission page. Oppo/Vivo autostart guides are not built yet.
- Strings: English and Hindi in `feature/bubble`; the two new Settings strings are English only (the Settings module has
  no other locales yet).

## Tests

- Unit: `FrameMathTest` (box mapping incl. rotation, cutout/overlay origin, resize; staleness; downscale; black-frame
  detection), `LiveConversationTest`, `SilenceDetectorTest`, `ScreenSettleTest`, `BubbleSettingsViewModelTest`; `core/data` `OkHttpScreenApiTest` (multipart, parsing,
  unknown values, allow-listed scam actions, error codes).
- Screenshots: `./gradlew :feature:bubble:testDebugUnitTest -Proborazzi.record=true` → `feature/bubble/screenshots/`.

## Manual device test

1. Settings → Screen help bubble → read the notice → Turn on → allow notifications → Open the setting → switch on
   Pambi → back: the bubble appears on the right edge.
2. Xiaomi/Redmi: tap the bubble; if nothing opens, a notification appears → it opens "Other permissions" → turn on
   "Display pop-up windows while running in the background" → tap the bubble again.
3. Tap the bubble → allow the microphone (first time) → Android's dialog (Android 14+: entire screen only) → Start:
   the bubble gets a ring, the notification says sharing, the small card says "Listening…". Ask in Hindi; stop
   talking: it answers by itself, speaks, then "Anything else?".
4. Open another app or page, tap the bubble, ask "what is this?": the answer is about the **new** screen.
5. In a bill app (not Android's Settings, where overlays are hidden) ask "how do I pay this?" → Show me: a hand taps at
   the target and Pambi says the step in the language you spoke. Tap the real item **through** the hand: once the next
   page settles, Pambi looks again by itself and points at the next one. On a Pay/Submit button the pointer turns
   amber, the pill says "You press this", and Pambi stops there.
6. Open a banking/UPI app (FLAG_SECURE) → ask → "This app hides its screen"; confirm with a proxy that no request
   was made.
7. Is this a scam? on a fake "KYC expired" SMS → verdict in the card; "Call 1930" opens the dialler (does not call).
8. Do this for me → the app opens on a new chat with the request typed in, not sent; the share stops.
9. Stop (card, notification, or Android's chip): ring, card and notification go.
10. TalkBack on: the bubble reads "Ask Pambi about this screen", has Open, Minimise and "Turn off the bubble" actions; steps are
   announced; all buttons are at least 48dp; 200% font scale works.
11. Long-press the bubble → Turn off → "Turn off the bubble?" → Turn off (or drag it onto the "×"): bubble and notification go; Settings shows Off; turning on
   again shows the notice.
12. Long-press → Minimise: a slim tab stays on the edge; tap it: the bubble comes back. The card's "–" hides only the card.
    Leave the bubble alone for 3 s: it docks half past the edge at 70%; touch it: it comes back.
13. Kill the app from recents with the bubble on, reopen the app: the bubble comes back.
