# Verification status

Last updated 2026-12-04. This file lists what was actually run, and what was not.

All **8 phases are written**: accounts and profile; timer, service, sync and dashboard; subjects, history, analytics; friends,
search, blocking, privacy and activity feed; chat with attachments and push; notes with sharing and study rooms; goals,
achievements and a friends leaderboard; hardening (rate limits, account deletion and export, reports, legal text, CI).
**"Written" does not mean "proven": the Android app has never been compiled or run, and the rules and emulator tests have never run.**

## Verified (command run, output seen)

| Check | Result |
|---|---|
| Cloud Functions `tsc` build and type-check (incl. test files) | pass, no errors |
| Cloud Functions unit tests (`validation`, `sessions`, `social`, `chat`, `phase6to8`) | **119 passed** (Phase 6-8 added 21: rate limiter, note-share and room decisions, name normalisation, leaderboard ranking and opt-in, deletion re-login rule, schemas, export JSON) |
| Rules-test files (`firebase/rules-tests`) type-check | pass |
| Rules files: bracket/brace balance | balanced (a syntax sanity check only, not a rules compile) |
| Android pure-Kotlin layer (`domain/`, `core/common`, `core/utils/TimeFormat`) compiled with Kotlin 2.0.21 | compiles, no errors |
| Android unit tests (JUnit 4.13.2; timer engine, controller with fakes, validators, subjects, history, analytics, social, chat, notes, rooms, goals, achievements, leaderboard parsing) | **189 passed, 0 failed** (Phase 6-8 added 14) |
| Every `com.studora.app` import in the Android sources resolves to a declaration (script check) | pass (only generated `R`/`BuildConfig` unresolved, as expected) |

The Android unit-test run uses `kotlinc` + JUnit directly, with a one-line `runTest` shim standing in for
`kotlinx-coroutines-test` (not downloadable in the build sandbox). Your Gradle run uses the real library.

## NOT verified (could not be run in the build environment)

| Item | Why | How to verify |
|---|---|---|
| **Android app build**: every Compose screen, Hilt wiring, Room, WorkManager, foreground service, FCM service, manifest, resources | No Android SDK; Google's Maven is blocked in the sandbox | `./gradlew :app:assembleDebug` (needs `app/google-services.json`) |
| Android lint, instrumented tests, R8 release build | same | `./gradlew :app:lintDebug :app:assembleRelease` |
| Firestore and Storage **rules tests** (all phases) | Emulator JAR download is blocked | `cd firebase && npm run test:rules` |
| **Function integration tests** against the emulator: username, sessions, social, chat/push, notes, rooms, leaderboard, rate limit, account deletion/export, reports (60 tests, *skipped* here, not passed) | same | `cd firebase && npm run test:functions:emulator` |
| Real-device behaviour: timer service, reboot recovery, FCM push, attachments, offline queue, rooms presence | No device | Manual checklists in `docs/TESTING.md` |
| All callable functions deployed and called from the app; App Check; Play Integrity | Needs your Firebase project | `README.md`, `docs/RELEASE.md` |

Because the Android code has never been compiled, expect the first `./gradlew :app:assembleDebug` to surface compile errors
(imports, API signatures, KSP/Room/Hilt setup, Compose API details). Paste them back and they get fixed. The rules have likewise never
run: treat them as unproven until `npm run test:rules` is green.

## Known gaps / deferred by design

Timer, history, analytics
- Subjects/topics are local to the device (decision 25). Synced sessions can't be edited or deleted (decision 30). History download is capped at 6,000 sessions.
- Room migration 1 to 2 is untested (upgrade checklist in `docs/TESTING.md`). Chapters are free text. Sessions auto-complete at 12 h; no break nudge.
- The daily-goal shortcut on Home is stored on the device; the new Goals screen (below) is stored in Firestore.

Social and chat
- Friend limits (100 friends, 50 pending) are soft. Friend and chat-list rows show the name/photo captured when created (decision 35).
- The activity feed is pulled on demand and costs about 2 reads per friend per refresh.
- Chat: 1:1 between current friends only; no edit/delete, no typing indicators, no read receipts, unread is a dot, no mute, no search in chats.
  Attachments: content type is declared by the sender (rules can't inspect bytes; the app checks magic bytes and re-encodes photos; PDFs are never opened by the app).
  A failed message write after an upload can leave an orphan file. Files need a connection (text is queued offline). A queued message refused later by the rules disappears silently.
- Push is best effort (Doze, OEM battery managers, denied permission). No push for friend requests, notes or rooms. Nothing is end-to-end encrypted.

Notes and rooms (Phase 6)
- Notes are stored in Firestore (offline cache works) with no version history. Shared notes are read-only snapshots; edits are not pushed until you share again. Notes may be up to 20,000 characters; there is no per-user note count limit.
- Rooms: invite-only, friends only, max 20 members, max 10 owned rooms; a friend is added directly (they can leave). No room chat, no shared timer, no room goals.
  Status is "studying / break / idle" set by the person, refreshed every 5 min while the room screen is open, and shown as idle after 30 min. Leaving the screen marks you idle only if the app can still send (best effort). It is not tied to the real timer.
- Blocking or unfriending someone does not remove them from rooms you share or delete notes already shared with them (decision 49).

Goals, achievements, leaderboard (Phase 7)
- Goals: daily or weekly (Monday start, device time zone) minute targets, optionally per subject; progress is computed on the device. No streak goals, no reminders.
- Achievements: 12 fixed badges computed on the device from history. Not stored, not shared, not server-verified.
- Leaderboard: friends only, opt-in ("Appear on leaderboards"), last 7 or 30 days (rolling, server time), validated study time; no global board (decision 51). Costs about 2 reads per friend plus up to 1,000 session reads per person per refresh; capped by rate limits.

Hardening (Phase 8)
- Rate limits (fixed window, per user and action) on search, feed, friend requests, chat open, note share, rooms, leaderboard, export, deletion and reports. **Not rate-limited:** claimUsername, submitSession (App Check + `maxInstances`), and direct Firestore writes of messages, notes, goals and presence (rules cap size, not frequency). Use Firebase budget alerts.
- Account deletion removes the profile, username, sessions, notes, goals, friendships, owned rooms and chats (both people), attachments and avatar. Abuse reports stay. Another person's *block list entry* of you, and any export you already downloaded, are not touched.
- Data export covers profile, settings, sessions, notes, goals, friends, blocks and notes shared with you; **chat messages are not included**.
- Privacy policy and terms (`docs/PRIVACY_POLICY.md`, in-app Legal screen) are **templates, not legal advice**. Contact address placeholders must be filled in and the text reviewed by a lawyer (DPDP/GDPR, minors) before publishing.
- Email verification mail is sent on sign-up but nothing gates features on it. No admin/moderation UI: reports are read in the Firebase console (`reports` collection). No scheduled cleanup of orphan files. No analytics events beyond Firebase defaults.
