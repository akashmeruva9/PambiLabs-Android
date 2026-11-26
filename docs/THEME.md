# Pambi Android theme

The app uses the website's theme (PambiLabs-Web `src/index.css`): the same palette, the same three fonts and the same corner radii. This page explains how the website's tokens map to Material 3 on Android, and the few places where the app deliberately differs.

Code: `core/designsystem` (`PambiColors.kt`, `PambiType.kt`, `PambiShapes.kt`, `PambiTheme.kt`).

## Palette

| Website token | Hex | Used on Android as |
|---|---|---|
| `obsidian` | `#050505` | Dark background and surface |
| `ink` | `#0B0B0C` | Light text; text on the orange accent in the dark theme; the user's chat bubble in the light theme |
| `bone` | `#ECEAE4` | Light background and surface; dark text; the user's chat bubble in the dark theme |
| `paper` | `#F7F6F2` | Light cards, the assistant's bubble and sheets |
| `stone` | `#C3C2BD` | Light borders; secondary text in the dark theme |
| `signal` | `#FF4D1A` | The single accent. Primary buttons and links in the dark theme; "needs you" |
| `mute` | `#7D7C78` | Borders of inputs in the dark theme |

Both themes follow the system light and dark setting. **Dynamic colour (Android 12+ wallpaper colours) is turned off on purpose**, so the brand looks the same on every phone.

## Where the app differs from the website, and why

1. **A deeper orange on the light theme.** The website's signal is only 2.8:1 against bone, and text needs 4.5:1. The app uses `SignalDeep` (`#B8330C`) on light backgrounds: 5.0:1 on bone, and 6.0:1 for white text on top of it. On dark backgrounds the original signal is used (6.1:1 on obsidian, with ink text on it at 5.9:1).
2. **`mute` is not used for text.** It drops to 4.3:1 on dark cards. Secondary text is `stone` on dark (9.5:1 or more) and `#55544F` on light (6.3:1 on bone).
3. **Orange means "needs you".** A finished task is shown in the normal text colour, not the accent. This matches the website, where orange marks what wants your attention, such as Approve.
4. **Cards are flat with a hairline border** (`outlineVariant`), not shadows, because shadows do not show on a dark background.
5. **The light theme's surface containers are not a strict light-to-dark ladder.** Cards, sheets and dialogs are lighter than the canvas, as on the website, instead of darker as in the stock Material light scheme.

## Fonts

| Use | Family | Where |
|---|---|---|
| Display and headlines | Instrument Serif (regular and italic; no bold, so keep these styles at normal weight) | `display*`, `headline*` |
| Interface text | Inter Tight (one variable font file, weights 300 to 700) | `title*`, `body*`, `label Large/Medium` |
| Small tags | DM Mono | `labelSmall`. The website shows these in capitals, so pass the text through `uppercase()` |

- The fonts are **bundled in the app** (`core/designsystem/src/main/res/font`), about 820 KB in total. They work offline, and nothing is fetched from a font service.
- All three are under the **SIL Open Font License 1.1**. The licence text ships in the app at `core/designsystem/src/main/assets/licenses/fonts-OFL.txt`. Keep it when updating the fonts.
- **Indian-language text** falls back to the system fonts (Noto), because these families only cover Latin. Check headlines in Hindi, Telugu and the other launch languages at large font sizes.

## Shapes

12dp for inputs and tiles, 16dp for cards, 24dp and 28dp for large surfaces and sheets, pills for chips and buttons, and 18dp chat bubbles with a 6dp corner on the sender's side.

## Bottom bar

`PambiNavigationBar` in `core/designsystem`: flat on the canvas colour with a hairline on top, 64dp plus the
gesture-bar inset. Each tab has an outline icon and a filled one on the same silhouette (`ic_nav_*` and
`ic_nav_*_filled`, 24dp, 1.75dp round strokes); the selected tab gets the filled icon, a heavier label and a short
ink line that slides to it. Orange appears only as the "needs you" dot on Chat. Labels scale up to 1.5x and then
shrink to fit. Screenshots: `core/designsystem/screenshots/navbar_*.png`.

## Logo

The logo (chosen 26 Nov 2026, same as pambilabs.com): a heavy, round, lowercase **pambi** drawn in single strokes, with
an orange dot on the i. Its symbol is the "p" plus the dot.

- `PambiWordmark(height)` and `PambiMark(size)` in `core/designsystem/PambiLogo.kt` draw it on a Canvas from the
  website's SVG geometry, so it is sharp at every size. The wordmark takes the theme's text colour; the mark is an ink
  circle on the light theme and a bone one on the dark theme. The dot is always `Signal`.
- The launcher and splash icon is `app/src/main/res/drawable/ic_launcher_foreground.xml`, the same "p" and dot on ink
  (`ic_launcher_background`), sized into the adaptive icon's 66dp safe circle.
- Source files: PambiLabs-Web `public/brand/`. Don't redraw or recolour it.

## Splash and window

The launcher and splash background is ink with the "p" and orange dot. The window background is set per day and night (`pambi_window_background`) so there is no white flash before the first frame.

## Keeping it in step with the website

When a website token changes, change the matching value in `PambiPalette` and re-check the contrast ratios noted in `PambiColors.kt`. The first seven values of `PambiPalette` mirror the website; `SignalDeep` is the app's own.
