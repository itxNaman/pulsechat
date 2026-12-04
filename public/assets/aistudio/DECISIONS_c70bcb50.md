# Decisions

| # | Decision | Reason |
|---|---|---|
| 1 | Single Gradle module (`:app`) with strict package boundaries (`domain` has no Android/Firebase imports) | Faster to get running and verify; modules can be split later without changing the layering. |
| 2 | Package `com.studora.app` | Default from the brief. |
| 3 | Profile creation and username reservation only via the `claimUsername` callable (Admin SDK, one Firestore transaction); client writes to `users` create and `usernames` are denied by rules | Guarantees uniqueness and prevents forged or half-created profiles. |
| 4 | Username stored with original casing in `users/{uid}.username`; unique key is `usernames/{lowercase}` | Case-insensitive uniqueness while preserving how the user wrote it. |
| 5 | Reserved-name list duplicated in Android and Functions; server is authoritative | Fast client feedback without trusting the client. |
| 6 | Register = create Auth account, then call `claimUsername`. If the claim fails, the user stays signed in and is routed to a username-setup screen | Avoids orphaned, unusable accounts and avoids deleting an account from the client. |
| 7 | "Missing profile" is only concluded from a **server-confirmed** snapshot; cache-only misses stay "Loading" | Prevents an offline user being sent to username setup. |
| 8 | Sensitive/private data (timezone, privacy settings, consent time) lives in `users/{uid}/private/settings`, owner-only; public profile holds only display fields | Friends and any signed-in user can read `users/{uid}`, so nothing private may live there. |
| 9 | Timezone is stored per user (IANA id) for Phase 3 streak/day boundaries | Server-side streaks must not depend on device-local guessing. |
| 10 | Default privacy is the most private reasonable setting: friends-only, topics hidden, leaderboard opt-in off, presence never `public` | Wellbeing/privacy principle; users opt in to sharing. |
| 11 | Age/terms checkbox required at sign-up; consent time stored server-side | App may be used by minors; minimal data collected. A fuller age-gate and DPDP review is in Phase 8. |
| 12 | Password reset reports success even for unknown emails | Prevents account discovery. |
| 13 | Avatar is resized to <=512 px square JPEG on device (EXIF dropped) and stored at fixed path `avatars/{uid}/avatar.jpg`; URL gets a `v=` cache-bust parameter | Small uploads, no location metadata, simple ownership rule. |
| 14 | Functions region `asia-south1`, Node 22, App Check enforced by default | Target users are in India; keep in sync with `FUNCTIONS_REGION` in `app/build.gradle.kts`. |
| 15 | Dark theme only for v1 | Per brief. |
| 16 | Project aliased to `demo-studora` in `.firebaserc` | Emulator runs work with no cloud project; replace via `firebase use --add`. |
| 17 | Dependency versions pinned in `gradle/libs.versions.toml` (AGP 8.7.3, Kotlin 2.0.21, Compose BoM 2024.12.01, Firebase BoM 33.7.0, Hilt 2.52) | Mutually compatible set; not yet compiled here, so bump if Android Studio suggests newer compatible versions. |
| 18 | Timer duration derived from `elapsedRealtime` + persisted state; no background ticking loop | Correct across sleep, process death and wall-clock changes; see `docs/TIMER.md`. |
| 19 | Reboot while running: close at last checkpoint (60 s) and mark `recovered`; paused sessions survive reboot | Never invent unobserved time; lose at most one interval. |
| 20 | Foreground service type `specialUse`, `START_NOT_STICKY`, inexact alarm for Pomodoro boundaries | No fitting dedicated FGS type; background restarts are restricted; exact alarms need a permission a timer isn't entitled to. Needs a Play Console FGS declaration. |
| 21 | Saved session row doubles as the sync outbox (`PENDING/SYNCED/REJECTED`); WorkManager uploads | Simple, transactional, one place to look; REJECTED sessions stay visible but are excluded from stats. |
| 22 | Clients submit session *claims* to `submitSession`; clients cannot write `users/{uid}/sessions` | Trusted statistics. Wall-clock start/end remain client-supplied (limit documented). |
| 23 | Sessions under 60 s are discarded; max 12 h per session | Avoids noise and unhealthy marathon sessions; matches server limits. |
| 24 | Daily goal kept on device (DataStore) in Phase 2 | Server-side goals arrive in Phase 7. |
| 25 | Subjects and topics live in Room only (per user, unique case-insensitively); not in Firestore yet | Sessions already carry the names, so nothing is lost; on a new device subject names are rebuilt from restored history. Topic lists and subject colours are *not* restored: accepted gap until Firestore sync (decide in Phase 8). |
| 26 | Subjects and topics are archived, never renamed or deleted | Finished sessions store the name they were recorded with (and so does the server); renaming would split one subject's history in two. |
| 27 | Analytics are computed on the device from counted sessions (PENDING + SYNCED), grouped by the day a session *started* in the device time zone; a session counts toward the hour it started | Works offline and instantly; no extra Firestore reads or cost. Not cross-device authoritative: leaderboards and server aggregates (Phase 7) will be calculated by the server. |
| 28 | Streak: consecutive days with at least one counted session, alive through today if today is still empty; computed over all history | Avoids showing a broken streak at 9 am. Same definition will be used by the server later. |
| 29 | History is downloaded once per account per device (owner-read rule), inserted with IGNORE, marked done only after every page succeeded (max 6,000 sessions) | A new or reinstalled device shows past sessions without ever overwriting local ones. Larger histories need pagination in the UI (later). |
| 30 | Only REJECTED sessions can be removed (from the device); synced sessions cannot be edited or deleted yet | Clients have no write access to server sessions by design (decision 22); editing/deleting needs a validated server function, not built. |
| 31 | Room upgrade 1 to 2 is a hand-written, non-destructive migration | Pending (not yet uploaded) sessions must survive an app update. Not covered by an automated test yet; see upgrade checklist in `docs/TESTING.md`. |
| 32 | Every friend, request and block change is a Cloud Function; clients may only *read* their own lists | A rules-only design cannot enforce limits, cooldowns, both-sides writes or hidden blocks. Rules tests assert all client writes are denied. |
| 33 | The friends' activity feed is assembled on request by `getFeed` from friends' validated sessions, applying each friend's *current* privacy settings; privacy is fail-closed | Nothing private is copied into a second place, and a privacy change or unfriend takes effect instantly. Cost: about 2 reads per friend per refresh (max 100 friends); fan-out on write is the alternative if this gets expensive (Phase 8). The feed never contains notes, goals or chapters. |
| 34 | Username search is a function (prefix, 2+ characters, 10 results, blocks excluded); `users` and `usernames` stay un-listable | Accounts cannot be enumerated from a client. |
| 35 | Friend and request documents store a snapshot of the other person's username, display name and photo | One read renders the lists without extra lookups. Accepted staleness until a profile-change fan-out exists. |
| 36 | A block is invisible to the blocked person: they see "not found" and are never notified; blocking deletes the friendship and requests both ways | Avoids retaliation. A decline is also silent: the sender sees nothing and cannot re-ask for 7 days (generic message). |
| 37 | If B asks A while A's request to B is pending, they become friends immediately | Both people clearly want it. |
| 38 | Request ids are `fromUid~toUid` | "~" cannot occur in the uids we accept, so `a_b`+`c` and `a`+`b_c` can never collide. |
| 39 | Chats exist only between current friends; the id is the two uids sorted and joined with `~`; the chat document is created only by the `openChat` function | One chat per pair, no client can invent a chat or add members. |
| 40 | Clients write messages directly (client-generated id, immutable, `createdAt` = server time); the chat summary and push come from a Firestore trigger | The id makes retries idempotent and lets Firestore's offline queue work; the trigger is at-least-once but writes the same values on a retry. |
| 41 | Sending requires that the sender still lists the other as a friend (rules `exists()`); reading history does not | Unfriend or block ends contact immediately, yet nobody loses their own conversation. |
| 42 | Push is data-only and carries no message text; the app builds the notification | Message content never passes through FCM or notification logs on the server; trade-off: no rich preview. |
| 43 | Unread is a boolean from a private per-user read marker; no read receipts or typing indicators | Nobody can see when you read; simpler and more private. |
| 44 | Attachments: JPEG/PNG/WebP/PDF, 10 MiB, stored at `chats/{chatId}/{messageId}/{file}`, readable by the two members; images re-encoded on device | Limits abuse and metadata leaks; SVG/HTML/archives are refused. Content type is client-claimed (documented gap). |
| 45 | Device push tokens live at `users/{uid}/devices/{deviceId}` (write-only for the owner); the server deletes tokens FCM reports as dead; sign-out removes this device's token | A token is never readable by clients, so it cannot be harvested. |
| 46 | Notes live at `users/{uid}/notes` and are written directly by the owner (rules validate size/shape); sharing is a function that copies a snapshot to the friend | Offline editing works; a friend never gets read access to your note collection; revoke and note deletion remove the copies. |
| 47 | Rooms are created, joined and left only through functions; members write only their own presence document | Nobody can add themselves or others; presence is cheap realtime data. |
| 48 | A room invite adds the friend directly (no accept step); the member can leave, and the owner can remove | Fewer moving parts; limited to existing friends and 20 members. A pending-invite flow is the upgrade if abuse appears. |
| 49 | Unfriend/block does not remove people from shared rooms or delete notes already shared | Those are separate relationships the owner manages (remove member / stop sharing); automatic cascade would be surprising and hard to test. |
| 50 | Goals are Firestore documents but progress and achievements are computed on the device from session history | Sessions are already validated on the server; nothing to forge or sync for badges. |
| 51 | Leaderboard is friends-only and opt-in; no global board | Avoids exposing strangers' (possibly minors') activity; ranking uses only validated durations. |
| 52 | Per-user fixed-window rate limits on callable functions, stored in `rateLimits/{uid~action}` (no client access) | Cheap abuse/cost control. Direct Firestore writes can't be limited by frequency in rules (documented gap). |
| 53 | Account deletion requires a sign-in within 5 minutes (password re-entry) and a literal "DELETE"; the Auth user is deleted last so it can be retried | Prevents a stolen unlocked session from erasing an account; idempotent. Reports are kept for safety review. |
| 54 | Chats are deleted for both people when either deletes their account | Simple and privacy-protective for the leaver; the other person is warned in the policy text. Anonymising instead is a possible later change. |
