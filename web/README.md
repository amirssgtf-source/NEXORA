# NEXORA Web Client

The web client is an early account and conversation-history interface connected to the NEXORA staging API (`/v1`). It is **not yet a complete web messenger**.

## Available in the current client

- Google Identity Services sign-in.
- Account profile read/update.
- Conversation listing and exact-email user lookup.
- Direct conversation creation through the API.
- Message history retrieval.
- Saved notes.

## Intentionally unavailable

- Sending messages from the browser is disabled. The composer displays an explanatory note until browser-side E2EE key management is implemented and reviewed.
- The current client polls for message/conversation updates; it does not use the Durable Object WebSocket transport.
- Do not publish this as a production messaging client. Browser session storage and the web security model still need hardening.

## Staging configuration

Edit `js/config.js`:

```js
API_BASE: "https://nexora-api-staging.amirssgtf.workers.dev",
GOOGLE_CLIENT_ID: "YOUR_GOOGLE_OAUTH_WEB_CLIENT_ID",
```

- `API_BASE` is the same staging Worker used by Android.
- `GOOGLE_CLIENT_ID` must be a **Web application** client ID.
- The OAuth client ID is public; never put a client secret in browser code.

## Run locally

Serve `index.html` from a local HTTP server. The Worker CORS configuration currently allows localhost development origins only.
