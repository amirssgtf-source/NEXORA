# NEXORA Firebase account administration

This repository contains callable Firebase Functions for account administration.

## Functions

- `revokeAllSessions`: requires authentication, revokes the account's Firebase refresh tokens, and marks all registered Android session records as revoked. Firebase ID tokens already issued can remain valid until they expire; the Android app also listens to its own session record and signs out when it is marked revoked. This is account-wide, not selective per-device revocation.
- `deleteMyAccount`: requires a recently authenticated user (within five minutes) and the exact confirmation phrase `DELETE NEXORA ACCOUNT`. It deletes the user's chat documents and their nested messages, support tickets, username claims, profile/settings/session documents, files under the user's media/profile-image prefixes, and finally the Firebase Authentication user.

## Deployment is intentionally manual

No Firebase deployment is performed by this change. Before deploying, verify the active Firebase project is `nexora-fde57`, install dependencies in `functions`, and review the deletion scope and billing/region requirements. Deploy only after explicit owner approval.

Suggested commands (run manually after review):

```bash
cd functions
npm install
cd ..
firebase use nexora-fde57
firebase deploy --only functions
```

The callable functions run in `us-central1`. They require Firebase Functions and Admin SDK billing/plan eligibility. The account deletion endpoint is destructive and must only be called after the user deliberately confirms it in the app.
