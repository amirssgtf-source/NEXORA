# NEXORA — Full Cloudflare Migration Plan

## Scope

Move the NEXORA application backend and hosting to Cloudflare while keeping this GitHub repository as the development workspace. Firebase must not be accessed, changed, deployed to, or used as a migration source. No production deployment or destructive operation is authorized by this plan.

## Repository audit (main branch)

The current Android application is not yet a Cloudflare-backed messenger:

- `MainActivity.kt` sends and reads messages through the Gmail API.
- The Room database stores local conversations and messages on-device.
- `app/build.gradle.kts` still includes Firebase Auth, Firestore, Storage, Messaging, and the Google Services Gradle plugin.
- The repository contains a Google Services configuration file; it is not needed by the proposed Cloudflare runtime and must not be copied into the new backend.
- The current app UI and data layer are not yet wired to a remote chat API.
- Existing Cloudflare workflows are read-only inventory/connection checks. The configured token was intended for read access only.

## Target architecture

| Concern | Cloudflare service | Responsibility |
|---|---|---|
| API | Workers | Versioned HTTPS API, validation, authorization, rate limiting |
| Database | D1 | Accounts, profiles, conversations, memberships, message metadata, device sessions |
| Realtime | Durable Objects | Per-conversation WebSocket fanout, online presence, typing and delivery coordination |
| Media | R2 | Private object storage for attachments and profile images using short-lived authorized access |
| Static web app (optional later) | Pages | Web client hosting; keep publishing disabled until the owner explicitly re-enables web work |

## Identity and security

- Replace Firebase Auth usage with Google OpenID Connect sign-in. The Android client obtains an ID token; the Worker verifies signature, issuer, audience, expiry, and nonce before creating its own NEXORA session.
- Do not send Google access tokens to chat endpoints and do not request Gmail mailbox scopes for NEXORA messaging.
- Store only hashed opaque session tokens in D1; support rotation, expiry, logout, and server-side revocation.
- Enforce ownership, membership, role, and verification checks on the server for every protected operation.
- Keep the NEXORA owner/super-admin policy server-enforced. The owner identity must be verified, and ordinary users must never be able to grant themselves a badge or change another user's verification.
- Apply request size limits, schema validation, abuse throttles, per-user quotas, and audit events.
- R2 objects remain private by default. Use Worker-authorized upload/download flows and short-lived access, not public buckets.
- Do not claim end-to-end encryption until a reviewed client-side key agreement, identity verification, key rotation, multi-device behavior, and recovery design exist. TLS alone is not E2EE.

## Data model outline (D1)

Initial schema should cover:

- users, profiles, usernames
- sessions and devices
- conversations and conversation_members
- messages and message_receipts
- attachments (R2 object key, size, MIME type, owner, conversation)
- blocks, reports, support_tickets
- owner-controlled verification records and audit_events

Use stable UUID/ULID identifiers, UTC timestamps, foreign keys, indexes for conversation timelines, and cursor pagination. Message content should be stored encrypted by the client if the product requires server-blind content storage.

## Android migration

1. Introduce a typed API client and environment-based API base URL.
2. Replace Gmail send/inbox polling with authenticated HTTPS message endpoints and WebSockets.
3. Add Google ID-token sign-in and NEXORA session lifecycle.
4. Keep Room as a local cache/offline queue, not the source of truth.
5. Add media upload/download through Worker-authorized R2 flows.
6. Add retry, idempotency keys, pagination, reconnect/backoff, and push-notification strategy.
7. Remove Firebase/Gmail dependencies only after all replacement code compiles and tests pass; do not edit or deploy Firebase.

## Delivery phases

### Phase 0 — Planning and safe baseline
- Audit repository and existing Cloudflare account inventory.
- Document API contracts, schema, threat model, and acceptance tests.
- No Cloudflare resources are created or modified.

### Phase 1 — Backend foundation (development branch only)
- Add a Cloudflare Workers TypeScript project and local Wrangler configuration.
- Add D1 schema/migrations, Durable Object chat-room skeleton, and private R2 adapter.
- Add unit tests and local-only development instructions.
- No production bindings, secrets, resource creation, or deploy.

### Phase 2 — Authentication and API
- Implement Google OIDC token verification and NEXORA sessions.
- Implement profile, conversation, message, membership, and attachment APIs.
- Add authorization tests, rate limits, and audit logging.

### Phase 3 — Android integration
- Replace Gmail transport and add Cloudflare API/WebSocket client.
- Preserve Room as cache and verify app build and integration tests.
- Keep Firebase untouched.

### Phase 4 — Staging and controlled launch
- Create Cloudflare D1/R2/Workers resources only after explicit approval and required write permissions are configured.
- Deploy to a staging environment first, run security and functional checks, then request separate approval for production.
- Production DNS changes, data import, and user cutover each require explicit approval.

## Data migration constraint

No existing Firebase data will be exported, read, copied, or deleted. Without an explicitly authorized export, existing Firebase accounts, conversations, and media cannot be migrated automatically. The Cloudflare backend will start with a clean data store; users will need to sign in again unless a separately approved migration process is later agreed.

## Web hosting decision

The Android backend/API migration can proceed without publishing a web client. The web client remains out of scope and unpublished until the owner explicitly asks to resume web development.

## Approval boundaries

This document authorizes planning and repository-only development preparation. It does not authorize:

- Firebase access or changes
- Cloudflare resource creation, updates, deletion, or deployment
- DNS/domain changes
- production release or user cutover
- importing or deleting user data
- merging this or any other pull request
