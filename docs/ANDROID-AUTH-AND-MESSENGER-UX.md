# NEXORA Android sign-in and messenger UX

## Goal
Make Android NEXORA feel and behave like a real chat app, and make Google sign-in more resilient and diagnosable without changing the Cloudflare/Firebase data architecture.

## Decisions
- Keep the existing native Android activity and API/E2EE transport; do not replace the backend or touch Firebase.
- Use a dark navy/purple NEXORA visual system with a dedicated sign-in screen, an inbox with searchable conversations and a new-chat action, and a proper conversation view with individual message bubbles and a composer.
- Implement the already-supported exact-email user search and direct-conversation API.
- Use Credential Manager's explicit Google sign-in option for the button, with a Google ID option fallback when no credential is available.
- Show actionable auth/network/server errors without logging ID tokens, session tokens, or message plaintext.
- Keep web message composition disabled and preserve ciphertext-only transport.

## Verified current issues
- MainActivity builds a basic light UI with programmatic LinearLayouts; the existing Compose dark theme is not used.
- Google sign-in only tries GetGoogleIdOption and reports an unclassified exception string.
- `conversationId` is declared lateinit but never initialized before conversation-row clicks, causing a crash path.
- Worker already exposes `GET /v1/users/search?q=<exact email>` and `POST /v1/conversations` for direct chats; the Android UI does not expose them.
- Staging Worker has the same Web OAuth client ID as Android BuildConfig, so the audience values match. This does not by itself prove the Google Cloud Android package/SHA-1 OAuth client is configured correctly.

## Scope
Android UI and sign-in client only. No production deploy, Cloudflare binding/secret changes, Firebase changes, database migration, or E2EE protocol changes.
