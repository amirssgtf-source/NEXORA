# NEXORA Quality and Reliability Roadmap

**Purpose:** Turn the current alpha into a dependable messaging product without risking existing accounts, data, or production infrastructure.

## Non-negotiable constraints

- Keep Firebase configuration, dependencies, and existing Firebase data untouched.
- Use the existing Cloudflare Workers + D1 + Durable Objects staging architecture; do not add Redis, Socket.IO, a separate server, or paid services without a demonstrated need and explicit approval.
- Keep R2 disabled.
- Use staging for development and integration tests. Do not change production, DNS, user data, or release channels.
- The platform owner is `amirssgtf@gmail.com`; no other identity may grant or revoke verification.
- Never commit API tokens, private keys, client secrets, or user message plaintext.
- Do not label the current experimental encryption as Signal or audited E2EE.

## Current verified baseline

- The staging Worker is deployed and has D1 and a `ChatRoom` Durable Object binding.
- Worker source contains Google ID-token verification, hashed bearer sessions, profile/user/conversation/message endpoints, device-key endpoints, owner-only verification management, saved notes, and an authenticated WebSocket route.
- Android contains Google sign-in, API calls, per-device ECDH envelope encryption, and a Durable Object WebSocket client with reconnect logic.
- Room data classes exist but are not wired into the Android message flow.
- The web client can read conversation history but intentionally cannot send messages before browser E2EE exists.
- Current automated CI includes Android APK assembly and Worker TypeScript checking. There is no committed Worker integration-test suite or Android behavioral test suite yet.
- The latest observed Android APK workflow run completed successfully; this does not prove API, encryption, or realtime behavior.

## Delivery order

### Phase 0 — Establish a trustworthy baseline

1. Keep documentation synchronized with deployed bindings and source behavior.
2. Add reproducible Worker test setup using Cloudflare's supported Workers test runtime.
3. Add tests for auth, nonce replay, session expiry/revocation, owner-only badge changes, conversation membership isolation, message validation/idempotency, and WebSocket authorization/fanout.
4. Make CI run Worker typecheck and tests on every relevant pull request.
5. Add Android unit tests and keep the debug APK build in CI.

**Exit gate:** clean CI with tests that fail when auth, authorization, or message delivery invariants are broken.

### Phase 1 — Make core messaging reliable

1. Replace manual conversation-ID workflows with user discovery and conversation creation in Android.
2. Add pagination and stable ordering to message history.
3. Add a Room-backed cache and pending-send outbox; persist ciphertext only.
4. Make retries idempotent using client nonces and reconcile server acknowledgements.
5. Test offline/online transitions, app restarts, duplicate requests, and account sign-out.

**Exit gate:** a user can sign in, find another user, create a direct chat, exchange messages, restart the app, and recover the conversation without losing or duplicating messages.

### Phase 2 — Prove realtime behavior

1. Add Cloudflare runtime tests for WebSocket upgrade, membership checks, multiple clients, broadcast fanout, close/error behavior, and Durable Object hibernation recovery.
2. Add Android tests for connect, reconnect, conversation switching, logout, and duplicate event handling.
3. Keep D1 as the source of truth; realtime events are notifications, not the only copy of a message.
4. Add bounded reconnect backoff and avoid overlapping polling/WebSocket refresh loops.

**Exit gate:** staging tests demonstrate that persisted messages reach authorized connected clients and are recovered from history after disconnects.

### Phase 3 — Strengthen encryption and device trust

1. Write a threat model and protocol specification before changing cryptographic behavior.
2. Add device-key ownership, revocation, and a user-verifiable fingerprint/safety-number flow.
3. Design signed device identity and key transparency.
4. Design a reviewed ratchet/forward-secrecy and multi-device key lifecycle before implementation.
5. Preserve legacy-message decryption only as a clearly bounded migration path.
6. Obtain independent cryptographic review before making strong E2EE claims.

**Exit gate:** documented threat model, test vectors, cross-device interoperability tests, recovery behavior, and independent review. Do not claim Signal compatibility unless the actual Signal protocol is implemented.

### Phase 4 — Complete web safely

1. Implement browser-side key generation/storage and cross-client protocol compatibility.
2. Use a secure session model that minimizes token exposure to JavaScript.
3. Add CSP, dependency controls, origin restrictions, and XSS-focused tests.
4. Enable message composition only after the browser encryption and authorization tests pass.

**Exit gate:** web can send and receive encrypted messages with Android in interoperability tests; otherwise keep the composer disabled.

### Phase 5 — Production readiness (separate approval required)

- Rate limiting, abuse prevention, reporting/moderation, monitoring, alerting, backups/restore drills, privacy/data-retention policy, incident response, and support procedures.
- Evaluate push notifications and media storage against the free-tier budget before choosing a provider.
- Require explicit approval before production deployment, DNS changes, data migration, or user cutover.

## Quality gate for every change

- Add or update a test that reproduces the behavior.
- Run the relevant tests, typecheck, and build; record actual command output.
- Review authorization boundaries, privacy, encryption, migrations, and failure behavior.
- Use a small pull request with a clear diff; do not mix unrelated changes.
- Verify the deployed staging result when deployment is in scope.
- Report what passed, what failed, and what remains unverified. Never infer success from a commit or a green build alone.
