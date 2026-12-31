# NEXORA Cloudflare backend

This directory contains the Cloudflare Workers backend for the NEXORA **staging** environment. A staging Worker deployment is present; this is not a production deployment.

## Implemented in the Worker source

- `GET /health` health endpoint.
- Google OpenID Connect ID-token verification using Google's published signing keys (RS256 signature, issuer, audience, expiry, verified email, and nonce).
- Opaque NEXORA bearer sessions; only SHA-256 token hashes are stored in D1.
- Session lookup, logout/revocation, and current-user endpoint.
- Profile read/update with unique username validation.
- Exact-email user lookup.
- Direct/group conversation creation and membership-scoped conversation listing.
- Membership-protected message history and encrypted-payload submission endpoints, including duplicate client-nonce protection.
- Device public-key registration and conversation-member device-key listing.
- Owner-only verification grant/revoke endpoint.
- Authenticated WebSocket upgrade route backed by the `ChatRoom` Durable Object. Message creation is persisted in D1 before a best-effort realtime broadcast.
- D1 migrations for users, sessions, conversations, memberships, messages, receipts, attachments, blocks, verification, audit events, one-time Google sign-in nonces, device keys, and saved messages.

## Owner identity

The Worker source fixes the owner email to **`amirssgtf@gmail.com`**. The email must also carry Google's verified-email claim. The owner's own verification record is created during sign-in and cannot be revoked through the admin endpoint. Only this owner may grant or revoke verification for other users.

Do not use `amirssgtf1390@gmail.com`; it is not the configured owner identity.

## API outline

- `GET /health`
- `POST /v1/auth/google` — JSON: `{"id_token":"...","nonce":"..."}`
- `GET /v1/auth/me`
- `POST /v1/auth/logout`
- `GET|PUT /v1/profile`
- `GET /v1/users/search?q=<exact-email>`
- `POST /v1/devices/register`
- `GET /v1/conversations/{conversation_id}/devices`
- `GET|POST /v1/conversations`
- `GET|POST /v1/conversations/{conversation_id}/messages`
- `GET /v1/conversations/{conversation_id}/live` — authenticated WebSocket upgrade
- `GET|POST /v1/saved-messages`
- `DELETE /v1/saved-messages/{saved_message_id}`
- `PUT /v1/admin/users/{user_id}/verification` — owner only; JSON: `{"verified":true}`

Authenticated endpoints require `Authorization: Bearer <NEXORA-session-token>`. Message payloads must be client-encrypted ciphertext; the server does not encrypt plaintext on behalf of clients.

## Required staging configuration

Set `GOOGLE_OAUTH_CLIENT_ID` to the exact OAuth **Web application client ID** used as the ID-token audience by the Android sign-in flow. It is an identifier, not a client secret. Do not commit OAuth client secrets, API tokens, Firebase configuration, or private keys.

The Android client generates a fresh cryptographically random nonce for each sign-in, passes it to Google as the ID-token nonce, then sends that same nonce with the returned ID token. The backend consumes each nonce once.

Apply all migrations in order before enabling a new environment:

1. `0001_initial.sql`
2. `0002_google_auth_nonces.sql`
3. `0003_device_keys.sql`
4. `0004_saved_messages.sql`

## Not production-ready

- Durable Object WebSocket routing and fanout exist in source and are bound in staging, but authenticated multi-client behavior, reconnects, hibernation recovery, and load behavior still need automated and staging integration tests.
- Push notifications, attachment upload/download, reports, moderation, group membership administration, message receipts, and full account recovery are not complete.
- Rate limiting, abuse controls, and operational monitoring still need to be configured before public exposure.
- The backend stores client-supplied ciphertext. It does not implement or independently validate a complete end-to-end encryption protocol.

## Cost and safety boundaries

- R2 remains intentionally disabled. No R2 subscription, bucket, or paid storage feature is required for the current stage.
- Keep media uploads disabled until a no-cost storage approach is selected and its limits are verified.
- Firebase has not been accessed or changed.
- Do not deploy to production, change DNS, import user data, or cut over users as part of staging work.
- The web client remains read-only for message content until browser E2EE key management and secure session handling are implemented.
