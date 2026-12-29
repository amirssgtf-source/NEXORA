# NEXORA Cloudflare backend (staging)

This directory contains the staging backend foundation for NEXORA. It is not a production deployment.

## Implemented in this branch

- Worker health endpoint.
- Google OpenID Connect ID-token verification using Google's published signing keys (RS256, issuer, audience, expiry, verified email, and one-time nonce).
- Opaque NEXORA bearer sessions; only SHA-256 token hashes are stored in D1.
- Session lookup, logout/revocation, and current-user endpoint.
- Profile read/update with unique username validation.
- Direct/group conversation creation and membership-scoped conversation listing.
- Membership-protected message history and encrypted-payload submission endpoints.
- Owner-only verification grant/revoke endpoint. The owner identity is fixed to `amirssgtf1390@gmail.com`, requires Google's verified-email claim, and the owner badge cannot be revoked through the API.
- D1 schema for users, sessions, conversations, memberships, messages, receipts, attachments, blocks, verification, audit events, and one-time Google sign-in nonces.

## API outline

- `GET /health`
- `POST /v1/auth/google` — JSON: `{"id_token":"...","nonce":"..." }`
- `GET /v1/auth/me`
- `POST /v1/auth/logout`
- `GET|PUT /v1/profile`
- `GET|POST /v1/conversations`
- `GET|POST /v1/conversations/{conversation_id}/messages`
- `PUT /v1/admin/users/{user_id}/verification` — owner only; JSON: `{"verified":true}`

Authenticated endpoints require `Authorization: Bearer <NEXORA-session-token>`. Message payloads must be client-encrypted ciphertext; the server does not encrypt plaintext on behalf of clients.

## Required staging configuration

Set `GOOGLE_OAUTH_CLIENT_ID` to the exact OAuth **Web application client ID** that is also used as the ID-token audience by the Android sign-in flow. It is an identifier, not a client secret. Do not commit OAuth client secrets, API tokens, Firebase configuration, or private keys.

The Android client must generate a fresh cryptographically random nonce for each sign-in, pass it to Google as the ID-token nonce, then send that same nonce with the returned ID token. The backend consumes each nonce once.

Apply migrations in order before enabling the API:
1. `0001_initial.sql`
2. `0002_google_auth_nonces.sql`

## Not implemented / not ready

- Android app integration and end-to-end sign-in flow.
- Durable Object authenticated WebSocket fanout, presence, typing, and realtime delivery. WebSocket requests deliberately fail closed.
- Push notifications, attachment upload/download, reports, moderation, group membership administration, message receipts, and full account recovery.
- Rate limiting and operational monitoring still need to be configured before public exposure.
- No claim of end-to-end encryption is made. The backend stores the client-supplied ciphertext but does not implement key agreement, device identity verification, key rotation, or recovery.

## Cost and safety boundaries

- R2 is intentionally disabled. No R2 subscription, bucket, or paid storage feature is required for this stage.
- Keep media uploads disabled until a no-cost storage approach is selected and its limits are verified.
- Firebase has not been accessed or changed.
- No Worker deployment, production release, DNS change, data import, user cutover, or web publishing is included.
- The web client remains paused. Do not merge or deploy this branch without a separate explicit approval.
