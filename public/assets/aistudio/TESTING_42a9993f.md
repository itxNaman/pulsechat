# Testing

## What exists (Phases 1-5)

| Suite | Location | Needs | Count |
|---|---|---|---|
| Android unit tests: validators, use cases, session state, timer engine, TimerController, dashboard maths, subject manager, history, analytics, social rules and parsing, privacy mapping, chat policy/validation/unread/push parsing | `app/src/test` | JDK 17 + Gradle | 175 |
| Cloud Functions unit tests (username schema; session claims; social decisions, search, feed privacy; chat decisions, previews, push payload) | `firebase/functions/src/*.test.ts` | Node 22 | 98 |
| `claimUsername`, `submitSession` and social transaction tests (uniqueness, idempotency, requests, cooldown, blocks, search, feed privacy, openChat, message trigger with a fake push sender) | `firebase/functions/src/*.emulator.test.ts` | Firestore emulator + JDK 21 | 48 (skipped without emulator) |
| Firestore rules tests (incl. deny cases) | `firebase/rules-tests/firestore.test.ts` | emulator + JDK 21 | written |
| Storage rules tests | `firebase/rules-tests/storage.test.ts` | emulator + JDK 21 | written |

## Commands

```bash
./gradlew :app:testDebugUnitTest
cd firebase/functions && npm install && npm run build && npm run typecheck && npm test
cd firebase && npm install && (cd rules-tests && npm install) && (cd functions && npm install)
npm run test:rules               # starts emulators, runs rules tests, shuts down
npm run test:functions:emulator  # runs the claimUsername integration tests
```

A skipped test is not a passed test: if `claimUsername.emulator.test.ts` reports "skipped", the
emulator was not running.

## Manual test checklist (needs a device/emulator and a Firebase project)

- Register with a new username; kill and reopen the app: you land in the app, not on login.
- Register with a taken username (try a different case): account created, username-setup screen shown.
- Wrong password shows a generic credentials error; airplane mode shows the network message.
- Forgot password shows the same message for known and unknown emails.
- Edit display name/bio; change photo; confirm the new photo appears and persists after restart.
- Test on a phone and a tablet/large-screen emulator and with font scale 200%.
- Go offline while signed in: the app must not show username setup.

## Phase 2 manual checklist: timer (needs a real device; none of this has been run yet)

Run each on a physical phone (and once on Android 13+ for the notification permission, once on Android 14+).
1. **Background**: start a stopwatch, press Home, open other apps for 5 min, return: elapsed time is correct.
2. **Screen locked**: start, lock the screen for 5 min, unlock: correct time; the notification chronometer was running.
3. **Notification**: title "STUDORA - <subject>", Pause/Resume and Stop work from the notification and from the app.
4. **Permission**: on Android 13+, denying notifications still starts the timer; the in-app hint appears.
5. **Process death**: start, then `adb shell am kill com.studora.app` (or swipe away), reopen: the session continues with
   correct time and the notification returns.
6. **Reboot while running**: start, wait > 1 min, reboot, open the app: a dialog says the session was closed at the
   last confirmed moment; it appears in Recent activity as "Recovered".
7. **Reboot while paused**: pause, reboot, open: still paused; Resume works.
8. **Countdown ends in the background**: 1-minute countdown, lock the phone: a "Session complete" alert arrives
   (may be delayed in Doze); the session is saved exactly once.
9. **Pomodoro**: 1 min focus / 1 min break, 2 rounds: break alert, Skip break, completion; only focus time is saved.
10. **Double taps**: tap "End and save" repeatedly: exactly one session. Start twice quickly: one session.
11. **Offline**: airplane mode, finish a session: "waiting to sync"; disable airplane mode: it uploads (becomes counted,
    banner disappears; check `users/<uid>/sessions` in the console).
12. **Account switch**: sign out while a session runs: it is saved to the first account; the second account sees none of it.
13. Tablet / large-screen emulator: navigation rail instead of the bottom bar; font scale 200% stays usable.

## Phase 3 manual checklist: subjects, history, analytics (device needed; nothing here has been run yet)

1. **Upgrade (do this first)**: install the Phase 2 build, finish a session while in airplane mode (so it stays
   "waiting to sync"), then install the Phase 3 build over it (do not uninstall). The app must open, the session must still
   be there and upload once online, and its subject must appear under Subjects.
2. **Subjects**: add "Maths"; adding "maths" is refused; add a topic; archive and restore both; archived subjects disappear from the Study chips.
3. **Study form**: tap a subject chip, then a topic chip; start; a new typed subject/topic appears in Subjects afterwards.
4. **History**: filters (today / 7 / 30 days, mode, subject), search by topic and notes, "Clear filters", day totals, "Details" shows chapter/goal/notes.
5. **Rejected session** (e.g. force an overlap): shows "Not counted", is excluded from totals, "Remove from this device" works.
6. **Analytics**: empty state with a new account; after sessions, totals match History; switching ranges updates; streak; TalkBack reads the chart summaries.
7. **Restore**: sign in on a second device or after reinstall: past sessions appear in History within a minute of being online; sessions are not duplicated.
8. Time zone: change the device time zone; day grouping follows it.

## Phase 4 manual checklist: friends (needs 2 devices/emulators and the deployed functions; nothing here has been run yet)

Use two accounts, A and B. Deploy first: `npm run deploy:rules && npm run deploy:functions`.
1. **Search**: A searches 2+ letters of B's username (try capitals and an `@`): B appears. One letter shows a hint. Your own name never appears.
2. **Request**: A taps Add: button becomes "Requested"; B sees it under Requests; A can Cancel it.
3. **Accept**: B accepts: both appear in each other's Friends within a few seconds; the request disappears.
4. **Both ask**: with no friendship, A asks B and B asks A before either responds: they become friends at once.
5. **Decline**: B declines: A sees nothing change except the request vanishing; A asking again shows "can't send a request right now".
6. **Privacy**: B studies and finishes a 1+ minute session. A opens Activity and refreshes: sees it. B sets "Only me": A refreshes: gone. Back to Friends, turn off "Show how long I studied": A sees no duration. Turn "Show subject and topic" on/off: subject appears/disappears. Notes are never shown.
7. **Remove**: A removes B: both lists update; B's activity disappears from A's feed.
8. **Block**: A blocks B from B's profile: friendship ends; B cannot find A in search and sending A a request says "couldn't find that person"; B is not notified. A unblocks in Privacy.
9. **Offline**: airplane mode: actions show a network message; nothing is duplicated after reconnecting.
10. **Limits** (optional, with a script or many accounts): 101st friend and 51st pending request are refused.
11. **Rules sanity**: in the Firebase console Rules Playground, a client write to `users/A/friends/B` is denied.

## Phase 5 manual checklist: chat and push (2 devices/emulators with Play services, deployed functions, rules, indexes; nothing here has been run yet)

1. **Start**: A and B are friends. A taps Message on B (Friends tab or B's profile): an empty chat opens. B sees nothing in Chats yet (no message = no listing).
2. **Text**: A sends "hi": appears right away (dimmed "Sending…" then a time). B's Chats tab shows A with a dot and a preview; opening the chat clears the dot.
3. **Push, app in background**: B's app backgrounded, A sends: B gets a notification "A sent you a message" with **no message text**. Tapping opens that chat.
4. **Push, app killed** and **chat open**: killed app still gets it (OEM battery savers may delay); with that chat open on B, no notification appears.
5. **Permission**: on Android 13+, first chat open asks for notification permission. Deny: no push, chats still work.
6. **Photo**: A attaches a JPEG with EXIF location: B sees it; downloaded copy has no location data. Try PNG and WebP.
7. **PDF**: A sends a PDF: B taps Save and picks a location; the file opens in a PDF viewer.
8. **Refused files**: pick a .zip/.txt: refused with a clear message. A >10 MB file: refused. A renamed file (e.g. a .txt named photo.jpg): refused as not what it claims.
9. **Offline**: A in airplane mode sends text: shows "Sending…"; after reconnecting it is delivered once (no duplicate). Attaching a file offline fails with a network message.
10. **Unfriend**: A removes B: sending in the existing chat now fails with "You can only message people you're friends with"; history is still readable for both.
11. **Block**: A blocks B: B cannot send; Message on B's profile reports not found. A unblocks and re-friends: chat continues with history.
12. **Sign-out**: B signs out, A sends: B's device gets no push; B signs in as C on the same device: C receives nothing of the old chat.
13. **Paging**: with >50 messages, "Load earlier messages" appears and loads more.
14. **Rules sanity** (Rules Playground): a client create on `chats/{id}` is denied; update/delete of a message is denied; reading `users/B/devices/*` is denied.
15. **Index**: first open of the Chats tab with the index not yet built shows an error mentioning an index; after it builds, the list loads.

## Phases 6-8 manual checklist (2 devices, deployed functions/rules; nothing here has been run yet)

**Notes**
1. Profile -> Notes -> New: title + body + subject, Save. It appears in My notes; search finds it by title, body and subject. Airplane mode: edit and save works and syncs later.
2. Open the note, Share with a friend: friend sees it under Shared with me (read-only, "copy" notice). Edit the note, tap "Update their copy": friend's copy changes. "Stop sharing": it disappears for the friend.
3. Share with a non-friend is impossible in the UI; with a friend you then unfriend, the old copy stays (decision 49) until you revoke.
4. Delete the note: all friends' copies vanish within seconds. Friend taps "Remove my copy" on one: only theirs goes.
5. Limits: a 20,001-character body and a 121-character title are refused with a message.

**Rooms**
6. Create "Night owls". Invite a friend (Add): they see the room in Study rooms. A non-friend can't be invited. 21st member is refused.
7. Both open the room: set Studying + subject: the other sees "Studying" within seconds. Close the app for 30+ min: shown as Idle. Break/Idle chips work.
8. Owner removes the friend: the friend's room disappears. Friend leaves a room: they vanish from members. Owner taps Delete room: it disappears for everyone.
9. A non-member can't open a room by URL/id (Rules Playground: get is denied).

**Goals and achievements**
10. New daily goal 5 min: study 5 minutes in the timer: progress bar fills, "Done!" shows. A weekly goal with a subject counts only that subject. Edit, archive, restore, delete work.
11. After midnight local time the daily goal resets; on Monday the weekly goal resets. Change the phone's time zone: periods follow it.
12. Achievements: first session unlocks "First step"; progress bars move; badges are only visible to you.

**Leaderboard**
13. With two friends who have NOT opted in: only you appear. Friend turns on "Appear on leaderboards": they appear, ranked by validated minutes for 7 / 30 days. They turn it off: gone. A tie shares the rank.
14. Refresh 21 times within 5 minutes: you see "You're doing that too often" (rate limit).

**Account**
15. Account and data -> Export: a JSON file is saved; contains sessions/notes/goals/friends, no chat messages.
16. Delete account: wrong password is refused; correct password + typing DELETE: the app returns to sign-in; signing in again fails; the friend no longer sees you or your chats; the username is free again; Firebase console shows no `users/{uid}` and no Auth user. Retrying after an interruption completes.
17. Report a person from their profile: a document appears in `reports`; self-report is impossible; 11th report in a day is refused.

**Rules sanity (Rules Playground)**: client write to `rooms/*`, `sharedNotes`, `noteShares`, `rateLimits`, `reports` is denied; goal with targetMinutes 4 or kind MONTHLY is denied.
