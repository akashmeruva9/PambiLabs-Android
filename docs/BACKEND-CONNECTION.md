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
| Name and consent | **Still stand-ins.** The backend has no endpoints for them yet. |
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
