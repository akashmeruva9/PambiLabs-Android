# Pambi Bubble (screen help) on Android

A floating Pambi bubble over any app. When the user taps it, Pambi takes **one picture of the screen** (only on
that tap, after Android's own consent dialog), the user asks in their own words, and Pambi answers aloud and
**points** at where to tap. Pambi never taps anything itself (project rules §1A). Backend contract:
`docs/app-api.md` → "Screen help (Pambi Bubble)" in PambiLabs-Backend; design: its `docs/research/bubble-2026-11.md`.

## Where things are

| Piece | Code |
|---|---|
| API client (multipart `POST /v1/screen/ask`, `DELETE /v1/screen/sessions/{id}`, consent grant/withdraw) | `core/data/.../network/ScreenApi.kt`, `OkHttpPambiApi` |
| Repository, models, on-phone switches (`BubblePrefs`) | `core/data/.../screen/` |
| Settings page and the notice (consent) | `feature/bubble/.../settings/` (`BubbleSettingsDestination`) |
| Turning on/off (also withdraws consent) | `feature/bubble/.../BubbleController.kt` |
| The bubble and the guide overlay | `feature/bubble/.../service/BubbleService.kt`, `BubbleView`, `GuideViews` |
| One-frame capture | `feature/bubble/.../capture/CaptureService.kt`; maths in `capture/FrameMath.kt` |
| The answer panel | `feature/bubble/.../ask/` (`CaptureActivity`, `AskViewModel`, `AskPanel`) |

**The toggle:** Settings tab → **Screen help bubble** (shows On/Off) → the bubble's own page. Off: the notice with
"Turn on". Agreed: two quick steps (Display over other apps; on Xiaomi/Redmi/POCO also "Display pop-up windows while
running in the background"). On: a switch to turn it off. The bubble can also be turned off from its notification
("Turn off"), by dragging it onto the "×" that appears at the bottom centre while it is dragged, and by long-pressing
it (Minimise / Turn off → "Turn off the bubble?" → Turn off). **Every way of turning it off also
withdraws the `screen_help` consent** (`POST /v1/me/consents/withdraw`), so turning it on again shows the notice again.

## Flow

1. Tap the bubble → it hides, and the transparent `CaptureActivity` opens. It draws nothing yet.
2. Android's capture dialog. On Android 14+ it is created with `MediaProjectionConfig.createConfigForDefaultDisplay()`,
   so it offers only "entire screen" (no app picker). Cancel → nothing happens.
3. Start → the activity (visible, so background-start rules don't bite) starts `CaptureService`
   (`foregroundServiceType="mediaProjection"`), which gets the projection, makes a `VirtualDisplay` + `ImageReader`
   at the real screen size, reads **one** frame after 250 ms, and releases all three at once. Its own stop after the frame is not a failure:
the projection's stop callback is unregistered first (and ignored once the frame is in hand). Before this fix, that
callback reached the main thread while the picture was still being scaled and compressed, and turned every good
capture into "I couldn't take a picture".
4. On the phone: scaled to longest side 1280, checked for a black frame (FLAG_SECURE apps come out black; the middle
   band is checked so the status/nav bars don't count). Black → "This app hides its screen", **nothing uploaded**.
   Otherwise JPEG quality 70 (lowered if over 1 MiB), **in memory only**.
5. The panel window gets `FLAG_SECURE` (it now holds the answer) and the mic starts if already allowed (else the user
   taps the mic; `RECORD_AUDIO` is asked just then). Quick actions: Explain, Translate, Is this a scam?, Do this for me.
6. The answer is shown in big type, a caution first, and spoken (`GET /v1/audio/{id}`, replayable). Steps are listed;
   **Show me on screen** closes the panel and the bubble service draws the guide.
7. Guide: a full-screen `TYPE_APPLICATION_OVERLAY` with `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`, window alpha 0.8,
   `LAYOUT_IN_SCREEN | LAYOUT_NO_LIMITS`, cutout mode `ALWAYS`, drawing a ring around the target (never filling it)
   and an arrow. A small touchable pill shows the step with Stop and Next / Done / Look again. The step is spoken with
   the phone's own TTS (when it has the language) and announced to TalkBack. The ring hides when the screen turned or
   20 s passed ("The screen has changed. Tap Look again."). Look again = a new capture asking for the next step in
   the same session.
8. **Do this for me**: the suggested goal goes into an editable field; only on the user's own tap on Start is that text
   sent with the normal chat send to a new chat, and the app opens on it. The screenshot is never passed on. The agent's
   own review-then-confirm rules apply from there.
9. Close / Stop ends the server session (`DELETE /v1/screen/sessions/{id}`).

**The bubble's look and moves:** a 48dp ink disc with Pambi's mark and a soft shadow, in a 56dp window (the touch
target). Three seconds after it was last touched it docks: the disc slides half past the edge and fades to 70%; a touch
brings it back. Drag: it snaps to the nearer edge. **Minimise** (long-press menu, the panel's "–", or TalkBack's
Minimise action) tucks it into a slim orange tab on the edge (48×64dp touch target); tap the tab to bring the bubble
back. Close and system Back on the panel both close it and bring the bubble back. TalkBack actions on the bubble:
Open, Minimise, Turn off the bubble; on the tab: Show the bubble, Turn off the bubble. Placement maths (edge snap,
docking, the "×" hit test) is in `service/BubbleLayout.kt`.

**Window context:** services are not visual contexts, so `BubbleService` and `CaptureService` use
`Screens.overlayContext()` (a `TYPE_APPLICATION_OVERLAY` window context on the default display) for their windows and
for the screen size. Asking a Service for the WindowManager is flagged on Android 11+ and can give wrong metrics.

Idle cost: one 56dp window and a foreground service that does nothing (no polling, no timers, no capture). The
bubble is a plain `View`, not Compose, to keep its memory small; the panel's Compose UI loads only on tap.

## Manifest (feature/bubble)

- `SYSTEM_ALERT_WINDOW`: the bubble and the guide. Requested through `ACTION_MANAGE_OVERLAY_PERMISSION` after our own
  notice, never at launch.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`: `BubbleService`, with
  `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` describing it.
- `FOREGROUND_SERVICE_MEDIA_PROJECTION`: `CaptureService`.
- `POST_NOTIFICATIONS`: the bubble's notification with Turn off (asked right after "Turn on", Android 13+).
- `RECORD_AUDIO` is already in the app manifest and asked just in time.
- **No `AccessibilityService`.** Pambi cannot read or tap other apps; capture-on-tap can't act, by construction.

## Play policy checklist (before a store release)

- [ ] Play Console **foreground service declarations** for `mediaProjection` and `specialUse`, each with a short
      description and a **video**: turning the bubble on, tapping it, Android's capture dialog, the answer and the guide.
      `specialUse` is the riskiest; if Play refuses it, drop the keeper service and offer a Quick Settings tile instead.
- [ ] **Prominent disclosure and affirmative consent** in the app before the first capture: the notice on the bubble
      page (what is captured, when, where it goes, that it is not kept, that FLAG_SECURE screens stay hidden, that Pambi
      never presses buttons) and an explicit "Turn on" (nothing pre-ticked). Recorded as `screen_help` with
      `ScreenHelpRepository.CONSENT_VERSION`; change that version whenever the notice text changes.
- [ ] Android's own capture dialog is shown for every picture.
- [ ] **FLAG_SECURE is respected**: black frames are never uploaded; no workaround is attempted.
- [ ] **Data safety form**: screen content and voice recordings are collected, shared with a service provider,
      processed ephemerally, encrypted in transit, not used for ads; users can turn the feature off (and withdraw).
- [ ] Privacy policy (pambilabs.com/privacy) has a bubble section, including other people's data visible on screen.
- [ ] No analytics or crash SDK sees screen content (rule §2.2). The picture is never written to disk or logged.

## Known limits

- Android hides other apps' overlays over its own Settings screens (and some system dialogs), so the bubble is not
  shown there; use another app to test.

- The panel is an `AppCompatActivity`, so the per-app language applies below API 33 too.
- Keyboard-open staleness is not detected from the overlay (rotation, resize and age are).
- Xiaomi: a failed launch (panel didn't open within 1.5 s) brings the bubble back and posts a notification that opens
  MIUI's permission page. Oppo/Vivo autostart guides are not built yet.
- Strings: English and Hindi in `feature/bubble`; the two new Settings strings are English only (the Settings module has
  no other locales yet).

## Tests

- Unit: `FrameMathTest` (box mapping incl. rotation, cutout/overlay origin, resize; staleness; downscale; black-frame
  detection), `AskViewModelTest`, `BubbleSettingsViewModelTest`; `core/data` `OkHttpScreenApiTest` (multipart, parsing,
  unknown values, allow-listed scam actions, error codes).
- Screenshots: `./gradlew :feature:bubble:testDebugUnitTest -Proborazzi.record=true` → `feature/bubble/screenshots/`.

## Manual device test

1. Settings → Screen help bubble → read the notice → Turn on → allow notifications → Open the setting → switch on
   Pambi → back: the bubble appears on the right edge.
2. Xiaomi/Redmi: tap the bubble; if nothing opens, a notification appears → it opens "Other permissions" → turn on
   "Display pop-up windows while running in the background" → tap the bubble again.
3. On a bill/form screen: tap the bubble → Android's dialog (Android 14+: entire screen only) → Start → ask in Hindi
   by voice → spoken answer, steps, caution on a final button → Show me on screen → ring and arrow over the real
   button; tap the real button **through** the ring (it must work) → Next / Done.
4. Rotate the phone during the guide: the ring disappears and "Look again" shows. Wait 20 s: same.
5. Open a banking/UPI app (FLAG_SECURE) → tap the bubble → "This app hides its screen"; confirm with a proxy that no
   request was made.
6. Is this a scam? on a fake "KYC expired" SMS → verdict card; "Call 1930" opens the dialler (does not call).
7. Do this for me → edit the goal → Start → the app opens on a new chat with that message; nothing is paid or submitted
   without the normal review.
8. TalkBack on: the bubble reads "Ask Pambi about this screen", has Open, Minimise and "Turn off the bubble" actions; steps are
   announced; all buttons are at least 48dp; 200% font scale works.
9. Long-press the bubble → Turn off → "Turn off the bubble?" → Turn off (or drag it onto the "×"): bubble and notification go; Settings shows Off; turning on
   again shows the notice.
10. Long-press → Minimise: a slim tab stays on the edge; tap it: the bubble comes back. Same from the panel's "–".
    Leave the bubble alone for 3 s: it docks half past the edge at 70%; touch it: it comes back.
11. Kill the app from recents with the bubble on, reopen the app: the bubble comes back.
