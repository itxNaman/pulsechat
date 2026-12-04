# STUDORA privacy policy (TEMPLATE: not legal advice)

> Fill in the bracketed parts and have this reviewed by a qualified lawyer before publishing. It describes what the app does today.
> The same summary is shown in the app (Profile -> Account and data -> Privacy policy and terms; source: `LegalText` in
> `features/account/AccountScreens.kt`). Keep both in sync.

**Controller / contact:** [Company or developer name, address, support email]

## What we collect and why
| Data | Why | Who can see it |
|---|---|---|
| Email, password (hashed by Firebase Authentication) | Sign-in, password reset | Only you (and us, as the operator, for support) |
| Username, display name, bio, profile photo | Your public profile | Signed-in users who find you |
| Study sessions: start/end, validated duration, mode, subject, chapter, topic, objective, description | History, analytics, goals, leaderboard | You. Friends see only what your Privacy settings allow (time and subject/topic are opt-in; never notes, goals or chapters) |
| Notes and goals | Your study tools | You. A note you share is copied to the friend you choose until you stop sharing |
| Friends, requests, blocks | Social features | You (blocks are never shown to the blocked person) |
| Chat messages, photos and PDFs | Messaging | The two people in the chat |
| Study-room membership and status | Rooms | Room members |
| Device push tokens | Notifications (no message text is sent through push) | Server only |
| Privacy settings, leaderboard opt-in | Honour your choices | You |
| Abuse reports | Safety | Moderators only |
| Technical data (crash reports, basic analytics) via Firebase Crashlytics/Analytics | Fix bugs | Operator |

## Where it is stored
Google Firebase / Google Cloud (Firestore, Cloud Storage, Cloud Functions, Cloud Messaging, Authentication) in the region(s) chosen by the operator: [region]. Messages are protected in transit and at rest by Google, but are **not end-to-end encrypted**.

## Your choices
- **Download:** Account and data -> Export my data (JSON; chat messages are not included).
- **Delete:** Account and data -> Delete account. Removes your profile, username, sessions, notes, goals, friendships, rooms you own, and your one-to-one chats (for both people), attachments and avatar. Abuse reports are kept for safety review. Backups/log retention: [period].
- **Privacy settings:** activity visibility, show study time, show subject/topic, leaderboard opt-in. Block and report people from their profile.

## Children
[State the minimum age. In India the DPDP Act requires verifiable parental consent for under-18s; the app currently has no age gate or parental-consent flow, which must be added or the audience restricted before release.]

## Changes and contact
[How you will announce changes.] Contact: [support email].
