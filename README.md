# NEXORA Messenger

NEXORA is an Android-first messaging project using a Cloudflare Worker API and D1 for its staging backend.

## Verified project state

- Android package: `com.gtf.nexora`; current Gradle version is `1.2.0-alpha`.
- Google sign-in uses Android Credential Manager and exchanges a Google ID token for a NEXORA bearer session. No Gmail API is used for message transport.
- The Android client supports Google sign-in, exact-email user discovery, direct and group conversation creation, message history and sending, per-device key registration, encrypted outgoing envelopes, and a Durable Object WebSocket connection with reconnect handling. The inbox now includes dedicated navigation actions for conversations, contacts, saved notes, and profile editing. These flows still require automated and staging integration tests.
- The staging Worker exposes authenticated API routes for profiles, user lookup, conversations, message history/submission, saved messages, device keys, verification administration, and a live WebSocket route.
- Cloudflare D1 stores application records. The staging Worker has a Durable Object binding for chat rooms.
- Room database classes exist, but the Android UI/API flow does not yet use Room as an offline message cache.
- The web client supports sign-in, account/profile operations, conversation listing, and message history. Message composition is intentionally disabled until browser-side E2EE key management exists.

## Encryption status

Android contains an experimental per-device envelope scheme using ECDH P-256, HKDF-SHA256, and AES-256-GCM. Private device keys are encrypted at rest with Android Keystore. A legacy shared-passphrase AES-GCM decrypt fallback remains for older message payloads.

This is **not** a Signal-protocol implementation and has not received an independent security audit. It does not yet provide a reviewed ratchet/forward-secrecy design, signed device identity/key transparency, or a complete key rotation and recovery system. Do not describe NEXORA as having audited or production-grade E2EE.

## Staging configuration

Set these local Gradle properties in `~/.gradle/gradle.properties` (never commit secrets):

```properties
NEXORA_API_BASE_URL=https://nexora-api-staging.amirssgtf.workers.dev
GOOGLE_OAUTH_CLIENT_ID=YOUR_GOOGLE_OAUTH_WEB_CLIENT_ID
```

The OAuth client ID is a public identifier, not a client secret. The current staging Worker expects the configured Web application client ID as the ID-token audience.

Build the Android debug APK from the repository root:

```bash
gradle assembleDebug
```

## Known gaps before a public release

- Automated Worker API, D1, authorization, and Durable Object tests.
- Automated Android unit/instrumentation tests and end-to-end sign-in/message tests.
- Room offline cache/outbox integration and reliable delivery/read receipts.
- Verified multi-client realtime behavior, reconnection, and WebSocket hibernation tests.
- Browser E2EE and secure web session hardening before enabling web message composition.
- Device identity verification, key rotation/revocation, forward secrecy, and independent cryptographic review.
- Rate limiting, abuse controls, monitoring, account recovery, and operational runbooks.

## Safety boundaries

- Firebase configuration and dependencies are intentionally untouched.
- R2 remains disabled; media upload/download is not available.
- The deployed Cloudflare Worker is staging only. No production release, DNS cutover, user-data migration, or production resource mutation is authorized by this repository documentation.
- The platform owner identity in the Worker source is `amirssgtf1390@gmail.com`. Only this owner can grant or revoke other users' verification badges.
