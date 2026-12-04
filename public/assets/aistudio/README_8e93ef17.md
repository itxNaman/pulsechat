# STUDORA: Study. Track. Connect.

Native Android social study tracker (Kotlin, Jetpack Compose, Firebase).

**Status: all 8 phases written (nothing compiled or run on a device yet)** (foundation, auth, usernames, profile, rules; the study timer, foreground
service, offline session storage and sync, `submitSession`, dashboard; subjects/topics, history, analytics; friends, search, blocking, privacy, friends' activity feed; one-to-one chat with photo/PDF attachments and push notifications). The Android app has **not been compiled or run on a
device yet**: see `docs/STATUS.md` for exactly what was and was not verified.
Read `docs/STATUS.md` first: it lists exactly what was verified and what was not.

## What exists

**Phases 6-8:** private notes with search and read-only sharing to friends (revocable); study rooms (invite-only, friends only, live
"studying / break / idle" status); daily and weekly goals with progress; 12 achievements; a friends-only, opt-in leaderboard
(last 7 / 30 days); account deletion with password re-confirmation; data export (JSON); report a person; per-user rate limits on
the callable functions; in-app privacy policy and terms (templates); CI. Everything under Profile: Notes, Goals and achievements,
Study rooms, Leaderboard, Account and data.

**Phase 5:** one-to-one chat between friends (Friends tab -> Chats, or "Message" on a friend/profile): live messages, offline
queueing of text, photos (JPEG/PNG/WebP, re-encoded on device, EXIF stripped) and PDFs up to 10 MB, a simple unread dot (no
read receipts), and push notifications that say *who* wrote but never include message text. Messages are written by the
app directly, locked down by rules (members who are still friends, immutable, server timestamps); the chat summary and the push
are produced by a Firestore trigger (`onMessageCreated`). Unfriending or blocking stops sending but keeps history readable.

**Phase 4:** find people by username, friend requests (send, accept, decline, cancel), friends list, remove and block
(a block is invisible to the other person), a Privacy screen, and a Friends tab whose Activity feed shows friends' recent
sessions exactly as far as each friend allows (time, subject/topic are opt-in; notes are never shared). Friend and block
changes run through Cloud Functions; clients can only read their own lists.

**Phase 3:** managed subjects and topics (quick-pick chips on the Study form; archive, not delete), a History screen
(date range, subject, mode and text filters, grouped by day, details, a downloaded copy of your server-side history on a new
device), and an Analytics tab (totals, trend vs the previous period, streaks, per-subject and per-topic time, weekday and
hour-of-day patterns). All calculated on the device.

**Phase 2:** stopwatch / countdown / Pomodoro timer with a foreground-service notification (Pause/Resume/Skip break/Stop),
Room persistence and recovery after process death or reboot (`docs/TIMER.md`), offline-first upload through WorkManager to
the server-validating `submitSession` function, and a Home dashboard (today, goal, last 7 days, by subject, recent activity)
built from local data. Bottom navigation: Home, Study, Friends, Analytics, Profile.

**Phase 1:**

- Email/password registration, login, logout, forgot password.
- Unique, case-insensitive usernames (3-20 chars, letters/digits/underscore), claimed atomically by the
  `claimUsername` Cloud Function. Live availability check while typing.
- Profile: display name, bio, profile picture (resized and re-encoded on device, EXIF stripped).
- Session gate: signed out -> auth screens; signed in without profile -> username setup; ready -> profile.
- Firestore + Storage security rules with deny-by-default, plus rules tests with explicit deny cases.
- App Check (debug provider in debug builds, Play Integrity in release).

## Prerequisites

- Android Studio (current stable), JDK 17 for the Android build.
- Node 22 and JDK 21 (for the Firebase emulators), Firebase CLI (`npm install` in `firebase/` installs it locally).
- A Firebase project (Blaze plan is required to deploy Cloud Functions).

## Firebase setup (exact steps)

1. Firebase console -> **Add project** (e.g. `studora-dev`). Analytics optional but the app includes it.
2. **Project settings -> Your apps -> Add app -> Android**.
   - Package name: `com.studora.app`
   - Add your debug **SHA-1 and SHA-256** (`./gradlew signingReport`).
3. Download **`google-services.json`** and put it at **`app/google-services.json`**
   (the `app` folder, next to `app/build.gradle.kts`). It is git-ignored; never commit it.
4. **Build -> Authentication -> Get started -> Sign-in method -> Email/Password -> Enable.**
5. **Build -> Firestore Database -> Create database** (production mode). Pick a region near your users.
6. **Build -> Storage -> Get started** (production mode).
7. **Build -> Functions**: upgrade to Blaze if prompted. Functions deploy to `asia-south1`
   (change in `firebase/functions/src/index.ts` AND `FUNCTIONS_REGION` in `app/build.gradle.kts` together).
8. **App Check**: register the Android app with **Play Integrity**; then enable enforcement for
   Firestore, Storage and Functions once testing passes. For debug builds, run the app once, copy the
   debug token from Logcat (`DebugAppCheckProvider`) and add it under App Check -> Apps -> Manage debug tokens.
9. **Cloud Messaging**: the FCM API is enabled automatically with the project; nothing else to configure. Chat pushes are
   sent by the `onMessageCreated` function (Admin SDK, no keys in the app). On Android 13+ the app asks for the notification
   permission the first time a chat is opened.
   **Region caution:** `onMessageCreated` is a Firestore trigger and must run in a region that matches your Firestore database
   location (e.g. Firestore in `asia-south1` with functions in `asia-south1`). If you chose another database location, change
   `setGlobalOptions({ region })` (and `FUNCTIONS_REGION`) to match before deploying, or the trigger deploy will fail.
   **Storage rules:** chat attachment rules read Firestore. The first time you deploy `storage.rules`, the CLI may ask to grant
   Storage permission to read Firestore; answer yes. Also deploy indexes (`npm run deploy:rules` includes
   `firestore.indexes.json`) - the chat list needs its composite index, which takes a few minutes to build.
10. Deploy backend:
    ```bash
    cd firebase
    npm install
    (cd functions && npm install)
    npx firebase login
    npx firebase use --add          # choose your project; replaces the demo-studora alias
    npm run deploy:rules            # Firestore rules, indexes, Storage rules
    npm run deploy:functions
    ```

## Run the app

```bash
./gradlew :app:installDebug
```

### Against the local emulators (no cloud project needed for backend logic)

```bash
cd firebase && npx firebase emulators:start      # Auth 9099, Firestore 8080, Storage 9199, Functions 5001
./gradlew :app:installDebug -Pstudora.useEmulator=true
```
The Android emulator reaches your machine at `10.0.2.2`. Set `ENFORCE_APP_CHECK=false` in
`firebase/functions/.env.local` for local function runs only. You still need a `google-services.json`
(any real one) for the Firebase SDK to initialise.

## Functions to deploy (all in `firebase/functions`)
`claimUsername`, `submitSession`, `sendFriendRequest`, `respondFriendRequest`, `cancelFriendRequest`, `removeFriend`, `blockUser`,
`unblockUser`, `searchUsers`, `getFeed`, `openChat`, `onMessageCreated` (trigger), `shareNote`, `revokeNoteShare`, `onNoteDeleted`
(trigger), `createRoom`, `inviteToRoom`, `removeRoomMember`, `leaveRoom`, `getLeaderboard`, `deleteAccount`, `exportMyData`,
`reportUser`. Then `npm run deploy:rules && npm run deploy:functions`. The Cloud Functions service account needs permission to
delete Storage objects and Auth users (the default App Engine / compute service account has both). Reports are written to the
`reports` collection; review them in the Firebase console. Set a **budget alert** in Google Cloud billing.

## Tests

See `docs/TESTING.md`. Quick reference:

```bash
# Android unit tests (domain, timer engine, controller)
./gradlew :app:testDebugUnitTest

# Cloud Functions: build, typecheck, unit tests
cd firebase/functions && npm install && npm run build && npm run typecheck && npm test

# Security rules + username-claim integration tests (needs the Firestore/Storage emulators + JDK 21)
cd firebase && npm install && (cd rules-tests && npm install) && npm run test:rules
npm run test:functions:emulator
```

## Build an APK

Debug: `./gradlew :app:assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`.
Release / signing / AAB: see `docs/RELEASE.md`.

## Layout

```
app/src/main/java/com/studora/app/
  core/{common,di,navigation,utils}   shared errors, Hilt modules, nav shell, avatar processing
  data/{remote,repository}            Firebase-backed repositories, error mapping
  data/local                          Room database (active session + saved sessions/outbox)
  domain/{models,repository,usecases,validation,timer,subjects,history,analytics,social}   pure Kotlin (no Android/Firebase imports)
  features/{authentication,profile,study,dashboard,subjects,history,analytics,social}   Compose screens + ViewModels
  services/                           StudyTimerService, notifications, alarm
  ui/{theme,components}               design system
firebase/{firestore.rules,storage.rules,firestore.indexes.json,functions/,rules-tests/}
docs/                                 architecture, data model, threat model, decisions, testing, release, status
```
