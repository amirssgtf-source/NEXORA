# NEXORA Android Sign-in and Messenger UI Implementation Plan

> **For agentic workers:** Execute task-by-task with the native session workflow. Steps use checkbox syntax.

**Goal:** Repair the Google sign-in UX and make the Android app operate and look like a recognizable modern messenger.

**Architecture:** Preserve MainActivity's existing Cloudflare API and E2EE operations. Improve the native Android presentation, use Credential Manager's explicit Google sign-in path with a safe fallback, and wire the existing exact-email search/direct-chat endpoints into a new-chat flow.

**Tech Stack:** Kotlin, Android Views, AndroidX Credential Manager, Google Identity, OkHttp, Cloudflare Workers API, JUnit/Robolectric.

**Spec:** `docs/ANDROID-AUTH-AND-MESSENGER-UX.md`

## Global Constraints
- Keep Firebase configuration and code untouched.
- Do not change production Cloudflare resources, secrets, D1 data, or DNS.
- Keep `amirssgtf@gmail.com` as the only owner identity; never substitute the invalid address.
- Do not introduce Gmail API messaging.
- Do not send plaintext messages to the Worker; preserve existing E2EE envelopes.
- Never log Google ID tokens, session tokens, private keys, or message plaintext.

## Review Focus
- User cancels Google sign-in: remain on sign-in screen with a non-alarming message.
- No Google credential exists: offer the explicit Google account picker flow.
- Google OAuth client/package/SHA-1 mismatch: show a useful diagnostic, not a generic failure.
- Search email not found or malformed: show actionable feedback without crashing.
- Empty conversation list and empty message history: show proper empty states.
- Tapping a conversation: must not crash from uninitialized state.

---

### Task 1: Google sign-in reliability and diagnostics

**Files:**
- Modify: `app/src/main/java/com/gtf/nexora/MainActivity.kt`
- Test: existing Android unit-test suite; add focused tests for extracted error mapping if it can be isolated without Android framework coupling.

- [ ] Use `GetSignInWithGoogleOption` for the explicit button.
- [ ] Fall back to `GetGoogleIdOption` only when Credential Manager reports no available credential.
- [ ] Distinguish cancellation, no credential, provider/configuration errors, and server token rejection.
- [ ] Preserve nonce binding and existing Worker token exchange.
- [ ] Verify with `gradle testDebugUnitTest assembleDebug`.

### Task 2: Messenger UI and missing conversation flow

**Files:**
- Modify: `app/src/main/java/com/gtf/nexora/MainActivity.kt`

- [ ] Add a dedicated branded sign-in view and authenticated inbox view.
- [ ] Add inbox search, new-chat action, conversation rows, and empty/loading/error states.
- [ ] Add exact-email user search and create a direct conversation through the existing Worker endpoints.
- [ ] Render messages as individual incoming/outgoing bubbles and keep the composer attached to the bottom.
- [ ] Remove the uninitialized `conversationId` lateinit crash path.
- [ ] Keep existing E2EE encrypt/decrypt functions and WebSocket behavior.
- [ ] Verify with `gradle testDebugUnitTest assembleDebug`.

### Task 3: Review and delivery

- [ ] Review the diff for accidental Firebase/production changes and sensitive logging.
- [ ] Run CI and inspect the final job result.
- [ ] Open a PR; do not merge until CI succeeds.
- [ ] Deliver the APK artifact only after verifying the uploaded artifact.
