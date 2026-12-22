# Kazi Link Singida

English Android messenger for casual workers and employers. Sign up, find someone in **People**, and start a private conversation about a job. Conversations are per pair of accounts. Job listings and separate threads by job are outside this version.

## Android setup

1. Open the project in Android Studio with JDK 17 and Android SDK 37. The minimum supported version is Android 8 (API 26).
2. Register the Android application `com.kazilink.singida` in Firebase. Enable Email/Password Authentication, create Cloud Firestore in Native mode, and enable Firebase Cloud Messaging. Download the client configuration into **app/google-services.json**. A build without this file displays a setup message.
3. From the repository root, sign in with the Firebase CLI and run `firebase deploy --only firestore:rules --project YOUR_PROJECT_ID`. Use the same project for the app and server. Deploy the rules before testing.
4. In Cloudinary create an unsigned upload preset. Restrict allowed formats to JPEG and M4A audio and enforce a size limit such as 5 MB. Check that oversized files, videos and other formats are rejected before distributing the app. Cloudinary uses the video upload endpoint for audio. If your account cannot enforce the restrictions, keep uploads disabled until server-side controls are available.
5. Add these public settings to the root **local.properties**, keeping your existing sdk.dir line. Rebuild after changes.

```properties
CLOUD_NAME=your-cloud-name
UPLOAD_PRESET=your-unsigned-preset
NOTIFY_URL=https://your-vercel-domain.vercel.app/api/notify
```

6. Run `./gradlew assembleDebug` or use Android Studio. Allow notifications on Android 13+. Microphone permission is requested when you first hold the record control. Hold again after granting access.

## Account emails

Firebase Authentication sends password resets and verification links with its managed email service. Enable Email/Password and review both templates under Authentication → Templates. Keep mail credentials out of the Android app. Registration requests verification automatically. Existing users can select Profile → Send verification email. Open the link and use Check status. Verification is optional. For a password reset, enter your email on the login screen and tap Forgot password? The response intentionally does not disclose whether an account exists. Test both flows with a mailbox you control before rollout.

## Push server

Create a Vercel project with **server** as the root directory and the Other framework preset. Use the Node version in package.json. Create a Firebase service account with the necessary Firestore read and FCM send permissions. Store its entire JSON as the sensitive Vercel environment variable **FIREBASE_SERVICE_ACCOUNT**. Deploy the project, set NOTIFY_URL to the production HTTPS endpoint and rebuild. Keep credentials out of git and Android. The app never needs a Cloudinary API secret.

The app calls POST /api/notify after committing a new message. The endpoint verifies the Firebase ID token, checks both participants and the latest sender, then sends the sender's name and **New message** with routing IDs. A free-plan cold start may slow the first push. The endpoint needs rate limiting before public use. Firebase App Check is not enabled.

## Features and privacy

- Email accounts, profile and logout, searchable people, latest-first chats, unread counts, online and last seen, typing, and visible read receipts. A single tick indicates sent, two indicate delivered, and Read confirms visibility.
- Room stores per-account conversations locally. Search uses literal substrings and SQLite case folding. WorkManager retries queued sends when connectivity returns. Edits and deletion need server confirmation. Photos use the system picker and JPEG compression to 1280 pixels. Voice messages use AAC, up to two minutes, with playback and progress.
- Text uses P-256 ECDH, HKDF-SHA256 and AES-256-GCM with fresh 12-byte IVs. Chat, message and sender IDs are authenticated. Android 12+ uses a non-exportable Keystore EC key. Android 8–11 uses a software EC key encrypted at rest by a Keystore AES key. On these older devices the private key is present in app memory during use.
- **Media is not end-to-end encrypted.** Anyone with a media URL may access the file. Deleting a message removes its content from Firestore but does not remove the Cloudinary asset. Offline media playback depends on cache availability.
- Room stores plaintext locally for search, including after logout. Backup is disabled. One active device per account is assumed. Reinstallation or another device can replace the public key and make earlier messages unreadable. There is no key recovery, out-of-band identity verification or forward secrecy.
- Signed-in accounts can read user profiles including emails, public keys and FCM tokens under the requested schema. Chat metadata is visible to the backend. Sudden process death can leave stale presence. Listeners currently follow every chat and its history, so usage grows with message volume. Delivery latency depends on the network, device scheduling and backend.

## Verification

Run `./gradlew testDebugUnitTest assembleDebug assembleRelease` and `./gradlew connectedDebugAndroidTest` with a test emulator. Run `node --test tests/notify.cjs` for the mocked push checks. Start a fresh Firestore emulator for project demo-singida with firestore.rules on 127.0.0.1 port 8787, then run `node tests/rules.mjs`.

### Two-phone acceptance checklist

1. Install the configured build on two devices and register different accounts. Search for the other account and open a chat. Check presence and typing, including the three-second timeout.
2. Send text in each direction. Time arrival without refreshing against the 1–2 second goal. Check unread counts and delivery ticks. Scroll to an unseen message to check read status.
3. Edit and delete a sent message. Confirm the other account sees edited and message deleted. Search old and replacement terms. Inspect Firestore for ciphertext and a changed IV.
4. Send a large photo and a voice clip. Check image orientation, microphone denial, recording cutoff and playback.
5. Background the recipient. Send another message, confirm generic notification content and tap to open the correct chat.
6. Enable airplane mode, restart and search local history. Queue a message. Reconnect and verify one copy arrives. Log out and verify another account cannot see the first account's Room history.
