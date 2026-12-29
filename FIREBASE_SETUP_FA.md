# NEXORA Firebase setup — Phase 1

This branch adds a first working Firebase email/password sign-in flow and private one-to-one Firestore chat foundation.

## Firebase Console steps required

1. Open Firebase Console and select the existing project connected to this app.
2. Authentication → Sign-in method → enable **Email/Password**.
3. Firestore Database → create the database if it does not exist.
4. Firestore → Rules → publish the contents of `firestore.rules` from this repository.
5. Keep Storage disabled until media upload is implemented. Do not use public/open database rules.

## How to start a private chat

After registration/sign-in, each user sees their Firebase Authentication UID. Share that UID with the intended contact. Paste the other person's UID in **Start private chat**. The app creates a two-member chat and listens for messages in real time.

## Current limitations

- The first phase supports email/password accounts and text-only one-to-one messages.
- It does not yet include group chats, file uploads, push notifications, calls, presence, or end-to-end encryption.
- Firestore rules restrict chat and message access to the two listed participant UIDs.
- The profile document is intentionally not publicly listable; the app uses UID-based contact creation rather than exposing a directory of user email addresses.
- Firebase services must be enabled in the console and rules published before the live chat can work.
