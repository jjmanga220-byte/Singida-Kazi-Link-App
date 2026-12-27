# KAZI LINK SINGIDA

**An Instant Messenger App for Casual Workers and Employers in Singida**

---

## 1. Introduction

Kazi Link Singida is an Android chat app. It helps casual workers and employers in Singida talk about jobs. A user can find another user, send messages, and get the reply on the other phone in one or two seconds.

The system serves two main users:

- **Employers:** Post job details in chat and talk with workers.
- **Workers:** Ask about jobs and reply to employers.

Both users have the same app and the same features.

---

## 2. Problem Statement

In Singida, job offers for casual work are spread by word of mouth. This causes problems:

- Workers hear about jobs late, or not at all.
- Employers must call or visit many people to find a worker.
- Phone calls cost money and are easy to miss.
- There is no record of what was agreed.
- Workers and employers cannot easily share photos or voice notes about a job.

---

## 3. Project Objectives

The main objective is to build a real-time chat app so that employers and workers can talk about posted jobs.

**Specific objectives:**

- Allow users to register, log in and log out.
- Let users find other users and start a one-to-one chat.
- Deliver messages in real time without refreshing.
- Show message time, status (sent, delivered, read) and online or last-seen.
- Send push notifications when the app is in the background.
- Show a chats screen with the latest message first and unread counts.
- Save messages on the phone so old chats can be read without internet.
- Allow editing and deleting of messages.
- Allow searching in chat history.
- Allow image and voice messages.
- Protect message text with encryption.

---

## 4. Project Scope

The app supports one-to-one chat between registered users in Singida.

### Main Features

- Registration, login and logout.
- User list and search.
- Real-time one-to-one chat.
- Message status, online and last-seen indicator.
- Typing indicator.
- Push notifications.
- Chats screen with unread counts.
- Offline reading of old chats.
- Edit and delete messages.
- Search in chat history.
- Image and voice messages.
- Encrypted message text.


---

## 5. System Requirements

### 5.1 Users and Responsibilities

| User     | Responsibilities                                        |
|----------|---------------------------------------------------------|
| Employer | Chat with workers about a job, send photos and voice.   |
| Worker   | Chat with employers, ask about jobs, reply to messages. |

### 5.2 Functional Requirements

- User authentication.
- Real-time messaging.
- Message status and presence.
- Push notifications.
- Chat list with unread counts.
- Edit and delete messages.
- Search in chat history.
- Image and voice messages.
- Message encryption.

### 5.3 Non-Functional Requirements

- Security and privacy.
- Reliability.
- Simple and easy interface.
- Offline reading of old chats.
- Android compatibility (Android 8.0 and above).

---

## 6. System Design

### 6.1 System Architecture

The app uses a client-cloud architecture.

| Component          | Technology                          |
|--------------------|-------------------------------------|
| Frontend           | Android Application                 |
| Authentication     | Firebase Authentication             |
| Database           | Cloud Firestore                     |
| Push Notifications | Firebase Cloud Messaging            |
| Push Server        | Small Node.js function on Vercel    |
| Media Storage      | Cloudinary                          |
| Communication      | HTTPS and JSON                      |

The app reads and writes messages in Firestore. A small server checks the sender and sends push notifications. This is needed because Cloud Functions are not on the free plan.

### 6.2 Database Design

**Cloud Firestore (online):**

| Collection                    | Purpose                                              |
|-------------------------------|------------------------------------------------------|
| users                         | User profile, public key, push token, online status. |
| chats                         | Two participants, last message, unread counts, typing. |
| chats/{chatId}/messages       | Encrypted text or media link, time, status.          |

**Room (on the phone):**

| Table         | Purpose                                         |
|---------------|-------------------------------------------------|
| UserEntity    | Saved users.                                    |
| ChatEntity    | Saved chats and unread counts.                  |
| MessageEntity | Saved messages (decrypted) for offline and search. |

### 6.3 Security Design

- Firestore rules allow only chat participants to read a chat.
- Only the sender can edit or delete their own message.
- Message text uses end-to-end encryption (see section 8.3).
- The push server checks the user's Firebase ID token.
- No secret keys are stored in the app.

---

## 7. Interface Design

The app uses Material Design 3.

### Screens

- Splash
- Login and Register
- Chats List
- Users List and Search
- Chat Screen
- Chat Search
- Profile and Logout

---

## 8. Implementation

### 8.1 Tools and Technologies

| Component            | Technology                        |
|----------------------|-----------------------------------|
| Programming Language | Kotlin                            |
| User Interface       | Jetpack Compose                   |
| UI Design            | Material 3                        |
| Navigation           | Navigation Compose                |
| Authentication       | Firebase Authentication           |
| Online Database      | Cloud Firestore                   |
| Push Notifications   | Firebase Cloud Messaging          |
| Local Database       | Room                              |
| Background Tasks     | WorkManager                       |
| Image Loading        | Coil                              |
| Audio Playback       | Media3 ExoPlayer                  |
| Media Storage        | Cloudinary                        |
| Push Server          | Node.js on Vercel (firebase-admin)|
| Version Control      | Git and GitHub                    |

### 8.2 Android Implementation

The app follows a layered architecture:

- Data layer (Room and Firestore)
- Repository layer
- ViewModel layer
- User interface layer

The screens read only from Room. A repository listens to Firestore and saves new data into Room. This gives fast screens and offline reading.

### 8.3 Important Mechanisms

- **Encryption:** Each user makes an EC key pair. The private key stays in the Android Keystore. The public key goes to Firestore. Two users make a shared key (ECDH), and each message is encrypted with AES-256-GCM.
- **Message status:** `sent` when saved online, `delivered` when the other phone receives it, `read` when the chat is open.
- **Presence:** Online is true when the app is open. Last seen is saved when the app goes to the background.
- **Unread counts:** Increase for the receiver on send, reset when the chat is opened.
- **Edit and delete:** Only the sender can do it. A deleted message shows "message deleted".
- **Media:** Images are compressed before upload. Voice is recorded as AAC and limited to 2 minutes.
- **Offline:** Old chats are read from Room. Messages sent offline are retried with WorkManager.

### 8.4 Push Server

A small Node.js function runs on Vercel. The app sends the Firebase ID token and the chat ID. The server checks the token and the chat participants, then sends the push through FCM. The push text is only "New message", because the server cannot read encrypted text.

---

## 9. Testing and Results

*Fill this section after testing. Write only what you really tested.*

### Test Plan

| Test                                   | Result |
|----------------------------------------|--------|
| Register, login and logout             |  Pass  |
| Send and receive text in real time     |  Pass  |
| Status: sent, delivered, read          |  Pass  |
| Online and last-seen                   |  pass  |
| Chats ordered by latest, unread counts |  Pass  |
| Read old chats with no internet        |  Pass  |
| Edit a message                         |  Pass  |
| Delete a message                       |  Pass  |
| Search in chat history                 |  Pass  |
| Send and play an image                 |  Pass  |
| Record, send and play voice            |  Pass  |
| User cannot read another user's chat   |  Pass  |

Tested on two phones. Unit tests: encryption, Different chat ID, 
---

## 10. Challenges and Solutions


| Challenge                              | Solution                                           |
|----------------------------------------|----------------------------------------------------|
| No Cloud Functions on the free plan    | Small push server on Vercel.                       |
| Safe storage of images and voice       | Cloudinary unsigned preset with limits.            |
| Search in encrypted messages           | Save decrypted text in Room and search locally.    |
| Reading chats with no internet         | Room is the single source for the screens.         |

---

## 11. Conclusion
The Kazi Link Singida project met its objectives and the project requirements given by the lecturer.
The app lets workers and employers chat in real time, see message status and unread counts, and read old chats offline.
It also supports edit and delete, chat search, image and voice messages, push notifications and encrypted text.
I used what I learned in class: Kotlin, Jetpack Compose, Room, Firebase and app security.
The app gives workers and employers a simple digital way to talk about jobs.

---

## 12. Future Improvements

- Group chats.
- Encrypt images and voice files.
- Job posts inside the app, with apply and accept buttons.
- Swahili language.
- Worker profiles with skills and ratings.
- Improve release-build security and code shrinking.

---

## 13. Acknowledgements

The project used Android Developers documentation, Firebase documentation, Cloudinary documentation, lecturer notes, classmates and online learning resources.

---

## 14. References

- Google Android Developers – Jetpack Compose.
  https://developer.android.com/develop/ui/compose
- Firebase – Authentication, Cloud Firestore and Cloud Messaging.
  https://firebase.google.com/docs
- Android Developers – Room persistence library.
  https://developer.android.com/training/data-storage/room
- Cloudinary – Upload documentation.
  https://cloudinary.com/documentation

---

## 15. User Guide

1. Install and open Kazi Link Singida.
2. Create an account with your name, email and password.
3. Log in.
4. Open the Users list and search for a person.
5. Tap the person to open a chat and type a message.
6. Tap the attach button to send an image. Hold the microphone button to record a voice message.
7. Press and hold your own message to edit or delete it.
8. Use the search icon in a chat to find old messages.
9. Open the Chats screen to see all your chats and unread counts.
10. Go to Profile to log out.

---

## 16. Setup for Developers

1. Clone the repo:
   `git clone https://github.com/jjmanga220-byte/Singida-Kazi-Link-App.git`
2. Create a Firebase project. Turn on Authentication (email and password), Firestore and Cloud Messaging.
3. Put `google-services.json` in the `app/` folder. Do not commit this file.
4. Add your Cloudinary cloud name and unsigned preset name to `local.properties`.
5. Publish the Firestore rules from the repo.
6. Deploy the `/server` folder to Vercel. Add the Firebase service account as a Vercel environment variable. Never put it in git.
7. Open the project in Android Studio and run it.

---

## Project Links

- **Android Source Code:** https://github.com/jjmanga220-byte/Singida-Kazi-Link-App
- **Push Server Source Code:** `/server` folder in the same repo
- **Android APK:** [Add APK Download Link]

---
## Appendix A: Declaration of Own Work

I, **Joshua M. Samuel**, registration number **03.4813.02.01.2024**, declare that:

1. the app, source code and report I am submitting for ITU08111 Individual Assignment A1 are my own work, written by me during this assignment;
2. I have not copied code from other students, online projects or tutorials, and I have not used AI tools such as ChatGPT, Gemini, Claude or GitHub Copilot to write my code;
3. all libraries, documentation and other help I used are acknowledged in my report and in my code;
4. I have not shared my code with any other student; and
5. I understand that if this declaration is found to be false my work will be awarded zero and may be dealt with under the CBE examination regulations.

**Date:** *27/Dec/2026*

*Developed as an academic project for the Bachelor of Information Technology Collage Of Business Education.*
