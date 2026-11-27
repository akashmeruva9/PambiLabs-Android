# Design polish brief (27 Nov 2026)

The owner finds the new screens (Bubble, Scam Shield, Health, Emergency,
Family and simple mode, Bills and Gmail, and the chat activity block) "noobish".
Each screen is correct, but together they read as a template. This brief
sets the bar for the polish pass. It changes no behaviour, contracts or rules
(CLAUDE.md §1A, accessibility and localization still apply in full).

## What is wrong today
1. **Box soup.** Cards sit inside cards, every group has a border, and every
   section has a mono small-caps label ("WHY", "STEPS · 2", "FINAL BUTTON").
   The result looks like developer tooling.
2. **Colour everywhere.** Full-width orange or salmon buttons and dark-red
   blocks appear on almost every screen, so nothing is the hero.
3. **Forms where answers belong.** Health's "check every line" shows five
   outlined text fields per medicine. People need to read the line first and
   edit only what is wrong.
4. **Repetition.** Titles and bodies say the same thing (the scam verdict).
5. **Mixed language and jargon** inside one surface ("You asked:" next to a
   Hindi answer; "FINAL BUTTON").
6. **Flat.** No motion, no state transitions, every element the same weight.

## The bar
Calm, confident, premium, in the spirit of the best consumer apps (Apple
Health, Google Pay, Cred's restraint, Linear's hierarchy), on a 2–3 GB phone.

- **One hero per screen.** One primary action, in the accent colour.
  Everything else is tonal (secondary) or a text button.
- **Colour means something.** Use accent orange only for the primary action
  and live state. Use red only for danger (likely scam, emergency, delete),
  green for done or safe-to-proceed, and amber for "check this". Use soft
  tinted surfaces at 8–12% alpha, never full saturated blocks behind long
  text, except the emergency card.
- **Fewer containers.** Prefer whitespace and type hierarchy over borders. At
  most one level of card. Group with spacing (24dp between sections, 12dp
  within). Use dividers only inside a grouped list.
- **Section labels** are sentence case in labelMedium with a muted colour. No
  mono caps except tiny metadata.
- **Type scale:**
  - Serif display only for the screen title, or for one hero number such as
    a total.
  - titleLarge for the main statement.
  - bodyLarge for content and bodyMedium for secondary text.
  - Line length 60–70 characters.
- **Read first, edit second.** Show data as readable sentences or rows, with
  tap-to-edit in a bottom sheet. Example: "Pantocid 40 mg · 1 tablet ·
  morning · before food · 10 days", with a status chip if a field is unclear.
- **Progressive disclosure.** Show the verdict or answer first. Put "Why"
  and details behind an expandable row, open by default only when it matters.
- **Motion** (Material 3 motion tokens, ≤300 ms, respect "remove animations"):
  - animateContentSize for expanding parts;
  - crossfade between states such as listening, thinking and answer;
  - a subtle pulse on the live mic or listening state;
  - a progress shimmer instead of a bare spinner.
- **Speak the user's language end to end** on a surface. No English chrome
  next to Indian-language content. Every label is a string resource; mixing
  only happens when a translation is missing.
- **Icons:** one family (Material Symbols Rounded via the existing path-icon
  approach), 20–24dp, consistent stroke, tinted, inside a 40dp soft circle
  where used as a leading element.
- **Bottom actions:** at most one filled button, plus one tonal or text button.
  Pin them in a bottom bar with a top scrim when content scrolls.
- **Empty, loading and error states** are designed, not defaulted: an
  illustration-free icon in a soft circle, one sentence and one action.
- **Accessibility unchanged:** 48dp targets, TalkBack labels, 200% font, RTL,
  contrast ≥ 4.5:1 (check tinted surfaces).

## Per-surface direction
- **Bubble panel:**
  - Header shows Pambi and the question as a quote, in the user's language.
  - The answer is the hero, with play and replay as a small icon button next
    to it.
  - Steps form a vertical stepper. The final-action step gets an amber "You
    press this" chip in words, not "FINAL BUTTON".
  - "Show me on screen" is the single primary action.
  - "Ask again" and "Do this for me" are tonal buttons.
  - The caution sits as an inline amber note above the steps, not a heavy block.
  - The guide overlay ring has a soft glow and a short label bubble with the
    spoken step.
- **Scam Shield verdict:**
  - Large icon and verdict word ("Likely scam" / "Be careful" / "No scam signs
    found").
  - One plain sentence, then a Listen icon button.
  - "What to do" comes first, as action rows with icons (Call 1930, Report,
    Block).
  - "Why we think so" is collapsible.
  - Tinted (not saturated) red, amber or neutral surface.
  - The 1930 action is primary only when money is lost or at risk.
- **Health:**
  - The home has a calm header and today's next reminder as the hero ("Next:
    Pantocid at 8:00 AM").
  - Prescriptions as rows.
  - Emergency is a compact persistent red pill or row, not a big block at the
    top.
  - "Check every line" uses readable rows with tap-to-edit sheets and a sticky
    "Confirm 3 medicines" button.
  - The schedule is a timeline of the day (morning, afternoon, night).
  - The emergency card stays bold, as the one exception.
- **Family and simple mode:**
  - Keep simple mode big and clear, but use softer tiles: tonal surfaces with
    one highlighted tile.
  - The speak button is the hero, with a gentle listening pulse.
  - On the helper side, Papa's page has a header (avatar, "Active · linked 3
    days ago") and a "Today" summary card with chips: 2 done, 1 scam blocked,
    1 needs help. Help requests sit inline with reply.
  - Consent is a clear checklist of what is shared, with toggles. No wall of
    text.
- **Bills and Gmail:**
  - Bills as rows with due-date chips (amber for soon, red for overdue).
  - Mark paid as a swipe or an overflow action, not two buttons on every row.
- **Chat activity block:** remove nested borders, make it lighter, and keep
  the current behaviour.

## Process for each agent
1. Look at the current screenshots of your surfaces first.
2. Change the Compose code: shared style tokens in your feature module, or
   in `core/designsystem` only if the orchestrator says so.
3. Re-record your Roborazzi screenshots, look at every one, and iterate until
   it meets this bar.
4. Unit tests, spotlessCheck, lint and assemble must pass.
