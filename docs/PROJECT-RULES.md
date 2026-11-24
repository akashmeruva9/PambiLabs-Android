# PambiLabs — Project-wide Rules

> **Shared project rules.** This file is copied into every PambiLabs repo (Backend: `docs/plan/`; Android, iOS, Web: `docs/`). If you change a rule, change it in all four copies in the same sitting.

These rules apply to **every repo** (Backend, Android, IOS, Web) and to every change, whether a person or an AI makes it. Each repo's own `CLAUDE.md` adds platform-specific rules on top. If a rule here conflicts with a convenience, the rule wins. To change a rule, edit this file in a reviewed change. Don't work around it.

Architecture source of truth: `docs/plan/ARCHITECTURE.md` in the PambiLabs-Backend repo, with trade-offs and the verification log in `DECISIONS.md` and the AWS service map in `AWS.md` (same folder). Per-platform plans: each repo's `docs/PLAN.md`.

---

## 0. Brand, domain and identifiers (use these everywhere)

| Thing | Value |
|---|---|
| Company | **PambiLabs** (byline: "Pambi · A PambiLabs product") |
| Product / app name (store listing, launcher) | **Pambi** (the "Pambi app") |
| Agent (the assistant users talk to) | **Pambi**. Every agent message, notification and prompt persona speaks as Pambi ("Pambi is booking your bus…"). |
| Primary domain | **pambilabs.com** (landing site, hosted from `PambiLabs-Web`) |
| Deep links (App Links / Universal Links) | `https://pambilabs.com/app/...`. `PambiLabs-Web` serves `/.well-known/assetlinks.json` and `/.well-known/apple-app-site-association`. |
| Backend API + live stream (SSE) | `https://api.pambilabs.com/v1/...`, with the SSE stream at `https://api.pambilabs.com/v1/stream` (AWS Mumbai). Staging: `api.staging.pambilabs.com`. |
| OAuth redirect URIs (Swiggy/Zomato/Zepto) | `https://api.pambilabs.com/v1/connections/{provider}/oauth/callback` |
| Android `applicationId` / Kotlin root package | `com.pambilabs.app` / `com.pambilabs` |
| iOS bundle ID / extensions | `com.pambilabs.app`, `com.pambilabs.app.notifications`, `com.pambilabs.app.widgets` |
| Python package | `pambi` |
| Emails | `support@pambilabs.com`, `privacy@pambilabs.com` (DPDP grievance contact), `security@pambilabs.com` |
| Legal pages | `https://pambilabs.com/privacy`, `https://pambilabs.com/terms` |

Never hardcode these values in code. Read them from build config or environment so staging and prod can differ.

---

## 1. Customer first: make it effortless

1. **Language first.** Every user-facing string is localized from day one. There are no hardcoded strings. Users can switch language anytime. Support code-mixed input (Hinglish and similar). Errors, confirmations and notifications appear in the user's language.
2. **Voice is a first-class input.** Anywhere a user can type, they can also speak.
3. **Never ask twice.** If we already know something (address, passenger details, preferences, UPI ID), use it and show it for confirmation. Don't ask for it again.
4. **Fewest possible steps.** Every flow is reviewed for taps and typing. Prefill, use smart defaults, auto-read OTPs where the platform allows, and approve with one tap plus biometric.
5. **Always show what is happening.** Long tasks show live progress in plain language. Never leave a silent spinner. Every task ends with a clear outcome: done, failed (with why and what next), or needs you.
6. **Plain-language errors with a next step.** Never show stack traces, codes or "something went wrong" with no action. Every error says what happened and what the user can do.
7. **Built for real Indian conditions.** The apps must work well on low-end Android devices (2–3 GB RAM), on slow or flaky networks (3G, intermittent), with small app sizes and low battery use. Test on these conditions, not only on flagship phones on office Wi-Fi.
8. **Accessible by default.** Support screen readers (TalkBack / VoiceOver), dynamic font sizes, ≥48dp / 44pt touch targets, sufficient contrast, and RTL layouts (Urdu).
9. **Never wrong silently.** 100% accuracy isn't achievable, so every action Pambi takes is verified against the merchant's real state (read the cart back, confirm the order exists), approval cards are built from the merchant's own data, and when we can't be sure we stop and ask. The silent error rate (tasks that finished but were wrong) is our most important quality metric.
10. **The user is always in control.** Nothing that spends money, sends a message, submits a form or accepts terms happens until the user has reviewed it and confirmed it in the app (section 1A). Every action is visible in the activity log. Every connection can be revoked.

## 1A. Review, then confirm (non-negotiable)

Pambi does the legwork; the user makes the decision. This section applies to every channel, every site, every connector, every runbook and every new tool or flow.

**What it covers.** Any step that:
- **spends or moves money:** orders, bookings, tickets, rides, recharges, bill payments, subscriptions and renewals, transfers, donations, tips, adding money to a wallet, paid upgrades;
- **acts in the user's name:** submitting a form or application, sending a message, email, review or post, accepting terms or giving consent, creating an account, registering or signing up for anything;
- **is hard to undo:** cancelling an order, booking or subscription, deleting data or an account, changing a merchant account's settings, saved addresses, passwords or payment methods.

If it is unclear whether a step is covered, treat it as covered.

**The rules.**
1. **Pambi stops before the final step.** It fills in everything (items, options, address, dates, passengers, form fields) and stops on the final page. It never presses the final button itself (Pay, Place order, Book, Submit, Send, Confirm, Cancel booking, Delete, I agree and the like).
2. **The user reviews the exact final state.** The default is the merchant's own final page, opened inside the Pambi app (in-app review), where the user sees exactly what will happen and can change it. The alternative is an approval card built from the merchant's own data (items, total, address, date, passengers), never from model-written text or page text.
3. **The user confirms with an explicit action in the app.** They pay or submit on the page themselves, or tap Approve with biometrics (the backend then presses the button once, bound to that exact quote). None of these count as confirmation: silence, a timeout, a chat "yes", a saved preference, an earlier approval, "always do this", or anything a web page says.
4. **One confirmation, one action.** Each action is confirmed on its own exact details. If anything changes after the review (price, items, seats, date, address, availability), the confirmation is void and the user reviews again.
5. **Only in the app.** Review and confirmation happen only in the Pambi app (section 2.3). WhatsApp and SMS send a link that opens the review in the app.
6. **Check, then report.** Afterwards Pambi checks the merchant's real state (the order exists, the total matches) and tells the user. Until then it says plainly that nothing has been done.
7. **Enforced in code, not just in prompts.** The backend refuses final-step clicks on its own (policy gate). Replays, recorded site actions and runbooks never contain a final step. Every tool that can act ends in a review or approval pause. Prompts and runbooks say the same thing, but they are the second line of defence, not the first.
8. **Changes are checked against this section.** Every new site, tool, runbook or flow is checked against this section before merge. Any change that weakens it needs a second reviewer and a threat note (section 2.10).

## 2. Privacy, security and data residency (non-negotiable)

1. **User data is stored in India.** All user data is stored and processed in AWS ap-south-1 (Mumbai) or ap-south-2 (Hyderabad). AI models are called through India endpoints by default (Sarvam; Claude on Bedrock India); since 22 Nov 2026 (backend ADR 003) the browser agent may also use Claude outside India, switched on per deployment with `INDIA_ONLY=false`. Any new vendor or SDK that receives user data needs a written residency and data-handling check before it is added.
2. **Third-party SDKs are a data leak until proven otherwise.** No analytics, crash-reporting or ads SDK may send user data outside India. Push notifications (FCM/APNs) carry **opaque IDs only**, never personal data. The client fetches details over our own API.
3. **The app is the only place for sensitive input.** Sign-up, credentials, one-time codes and every other login step, UPI IDs, personal info, approvals and payments happen only in the mobile app. WhatsApp and SMS never collect or display them; if a task that started there needs one, they send a link that opens the app.
4. **Credentials live only in the backend Vault.** Each user's secrets are encrypted with their own data key (envelope encryption: a few KMS keys wrap per-user DEKs stored in our DB, never one KMS key per user). Clients can write them but never read them back. Credentials are decrypted just in time inside the executor and **never reach an LLM** (the LLM sees placeholders only).
5. **Never store** card numbers (PAN), CVV, UPI PIN or raw Aadhaar numbers. Not in databases, logs, analytics, screenshots or crash reports.
6. **No PII in logs.** Use structured logging with automatic redaction. Log user IDs, not phone numbers or names.
7. **Untrusted input stays data.** Web page content, emails and messages are never treated as instructions. Approval summaries are built from structured task state, not from page text.
8. **Least privilege everywhere.** Each IAM role, service account and API token grants the minimum access needed. No shared credentials. Secrets live only in AWS Secrets Manager or KMS, never in code, git, `.env` files that are committed, or CI logs.
9. **DPDP compliance by design.** Collect consent explicitly, minimize data, and support self-service export and deletion. Deletion is real: it crypto-shreds the user's wrapped data keys. Retain logs for at least 1 year. Have breach-notification runbooks.
10. **Security reviews.** Any change that touches auth, the Vault, payments, approvals or executors needs a second reviewer and a short threat note in the PR.

## 3. Engineering standards

1. **Simple first.** Start with a modular monolith and clear module boundaries. Split into a separate service only when there is a concrete reason, such as isolation, scaling or security. Don't add abstractions without a second real use case.
2. **Contract-first APIs.** The backend's OpenAPI spec is the single source of truth. Android and iOS clients are **generated** from it. Breaking changes need a new version (`/v2`). Clients must tolerate unknown fields and enum values.
3. **Every mutating API is idempotent.** It requires an `Idempotency-Key` header. Retries are safe everywhere, because mobile networks will retry.
4. **Typed everything.** Use strict typing (mypy/pyright strict, Kotlin, Swift 6 strict concurrency, TypeScript strict). No `Any` or force unwraps (`!!`, `!`) without a justification comment.
5. **Tests are part of the change.** Business logic needs unit tests. API contracts need contract tests. Critical user flows (sign-up, approval, payment, Vault) need end-to-end or UI tests. Bug fixes come with a regression test.
6. **The agent eval suite gates agent changes.** Any change to prompts, models, playbooks or executors runs the eval suite. A drop in success rate blocks the merge.
7. **CI must be green to merge.** CI runs format, lint, type-check, tests, build, dependency and vulnerability scan, and secret scan. Nobody pushes directly to `main`.
8. **Observability from day one.** Use OpenTelemetry traces across app → API → workflow → executor, carrying one `trace_id` per user task. Every service has health checks, metrics and alerts for its SLOs.
9. **Feature flags for risky changes.** Roll out gradually (internal → 1% → 10% → 100%). Every release must be revertible within minutes.
10. **Pin dependencies.** Use lockfiles everywhere and keep updates automated (Renovate or Dependabot). Avoid unmaintained libraries.
11. **Infrastructure as code only.** All AWS resources are defined in Terraform. No click-ops in staging or prod. Dev, staging and prod live in separate AWS accounts.

## 4. Process

1. **Small PRs** (ideally under 400 lines), each with a clear description, screenshots or recordings for UI changes, and a test plan.
2. **Conventional Commits** (`feat:`, `fix:`, `chore:` and so on). Use trunk-based development with short-lived branches.
3. **Write a decision record** (`docs/adr/NNN-title.md`) for any architecture, vendor or data-handling decision.
4. **Keep docs current.** If a change makes `ARCHITECTURE.md`, a `PLAN.md` or a `CLAUDE.md` wrong, update it in the same PR.
5. **Definition of done:** merged, tested, localized, accessible, observable, documented, behind a flag if risky, and verified in staging.
