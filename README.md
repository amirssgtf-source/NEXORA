# NEXORA Messenger — Android

The Android client is being migrated away from Gmail transport to the NEXORA Cloudflare API.

## Current migration state
- Gmail API send/read calls and Gmail mailbox OAuth scopes have been removed from the Android activity.
- Sign-in uses Google ID tokens through Android Credential Manager; the token is exchanged for a NEXORA session with the Cloudflare Worker.
- Authenticated conversation listing and message history/submission use the NEXORA `/v1` API.
- Room/local-cache integration and realtime WebSocket delivery are not yet connected in this migration step.
- The current AES-GCM helper encrypts message bodies with a shared passphrase. This is not a complete end-to-end encryption protocol.

## Local build configuration

Set these Gradle properties in your local `~/.gradle/gradle.properties` (do not commit credentials or secrets):

```properties
NEXORA_API_BASE_URL=https://YOUR-STAGING-WORKER-URL
GOOGLE_OAUTH_CLIENT_ID=YOUR_GOOGLE_OAUTH_WEB_CLIENT_ID
```

The OAuth client ID is a public identifier, not a client secret. The API URL must point to the configured staging Worker before sign-in and messaging can work.

Build with:

```bash
gradle assembleDebug
```

## Remaining work
- Configure the staging Worker URL and Google OAuth Web client ID.
- Add user discovery and conversation creation UI.
- Connect Room as an offline cache and add authenticated realtime delivery after the Worker WebSocket implementation is ready.
- Add automated Android build and API integration tests.

Firebase configuration and dependencies were intentionally not modified as part of the Gmail removal.
