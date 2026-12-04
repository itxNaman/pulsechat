# Data model (Phase 1 implemented; later collections planned)

## Implemented

### `users/{uid}`: public profile
| Field | Type | Notes |
|---|---|---|
| uid | string | equals doc id |
| username | string | original casing, 3-20 `[A-Za-z0-9_]` |
| usernameLower | string | lowercase, matches `usernames/{key}` |
| displayName | string | 1-40 chars |
| bio | string | 0-160 chars |
| photoUrl | string or null | https URL (<=600 chars) |
| createdAt, updatedAt | timestamp | server time |

- **Read**: any signed-in user, by id only (no list/query yet; username search arrives in Phase 4).
- **Create/delete**: nobody from clients (Cloud Function only).
- **Update**: owner, only `displayName`, `bio`, `photoUrl`, `updatedAt`; `updatedAt` must equal server time.

### `users/{uid}/private/settings`: owner-only
`timezone` (IANA string), `termsAcceptedAt` (timestamp), `privacy` map:
`activityVisibility` (private|friends|public), `showStudyTime`, `showTopics`, `presenceVisibility`
(private|friends, never public), `statsVisibility`, `leaderboardOptIn`.
Owner may update only `privacy` and `timezone`; the privacy map is shape- and enum-validated.

### `usernames/{lowercase}`: reservation
`{ uid, createdAt }`. Clients may `get` one lowercase key (availability check) but cannot list or write.

### Storage `avatars/{uid}/avatar.jpg`
JPEG only, 1 byte to 1 MiB, owner writes; signed-in users read.

### `users/{uid}/sessions/{sessionId}`: validated study sessions (Phase 2)
Document id = client-generated session UUID (idempotency key).
| Field | Type | Notes |
|---|---|---|
| sessionId | string | equals doc id |
| startAtMs, endAtMs | number | client wall clock (ms); used for overlap checks |
| startAt, endAt | timestamp | derived from the above |
| studiedSec | number | what the client claimed |
| validatedDurationSec | number | **server-validated; the only value aggregates may use** |
| mode | string | stopwatch / countdown / pomodoro |
| subject, chapter, topic, objective, description | string | <= 60 / 100 / 100 / 120 / 500 chars |
| recovered | bool | closed by reboot recovery |
| status | string | "validated" |
| submittedAt | timestamp | server time |

- **Read/list**: owner only. **Create/update/delete**: nobody from clients; only `submitSession` (Admin SDK).
- Query patterns: owner lists by `startAtMs` (single-field, automatic index); overlap check uses a range on
  `startAtMs` inside a transaction (no composite index needed).
- Growth: one small document per session; no unbounded arrays; aggregates come in Phase 3 as separate docs.

### Social (Phase 4); every write is a Cloud Function
`users/{uid}/friends/{friendUid}`: `{uid, username, displayName, photoUrl, since}`, written on both sides. Owner-read only.
`users/{uid}/blocks/{blockedUid}`: `{uid, username, displayName, photoUrl, createdAt}`. Owner-read only; the blocked person cannot see it.
`friendRequests/{fromUid~toUid}`: `{fromUid, toUid, status: pending|declined, from*/to* username, displayName, photoUrl, createdAt, declinedAt?}`.
Readable only by the two people (queries must filter on `fromUid` or `toUid` = your uid). A declined request is kept for 7 days
to enforce the cooldown. Privacy for the feed is `users/{uid}/private/settings.privacy` (existing, owner-writable).
Queries use equality filters or a single-field order only, so no composite index is needed.

### Chat (Phase 5)
`chats/{a~b}` (uids sorted): `{members: [a, b], memberProfiles: {uid: {uid, username, displayName, photoUrl}}, createdAt, lastMessage?: {senderUid, preview (<=80), hasAttachment}, lastMessageAt?}`.
Created only by `openChat`; `lastMessage*` only by the `onMessageCreated` trigger. Members read; no client writes. A chat without `lastMessageAt` is not listed.
`chats/{id}/messages/{clientUuid}`: `{senderUid, text (<=2000), attachment?: {path, name, contentType, sizeBytes, kind}, createdAt}`. Members read; a member
who is still a friend may create (sender = self, server time, exact keys); never updated or deleted by clients.
`chats/{id}/readState/{uid}`: `{lastReadAt}`; only that user can read or write it.
`users/{uid}/devices/{deviceId}`: `{token, platform: "android", updatedAt}`; owner create/update/delete, nobody can read.
Storage `chats/{chatId}/{messageId}/{fileName}`: members read; a member who is still a friend may create once (no overwrite, no delete); <= 10 MiB, allowed types only, file name `[A-Za-z0-9._-]{1,80}`.
Index: `chats` on (`members` array-contains, `lastMessageAt` desc).

### Notes, goals, rooms (Phases 6-7)
`users/{uid}/notes/{noteId}`: `{title (1-120), body (<=20000), subject? (<=60), createdAt, updatedAt}`; owner-only, owner-written.
`users/{uid}/goals/{goalId}`: `{title, kind: DAILY|WEEKLY, targetMinutes (5..1440 | 5..10080), subject?, archived, createdAt, updatedAt}`; owner-only.
`users/{uid}/sharedNotes/{ownerUid~noteId}`: snapshot `{ownerUid, ownerUsername, ownerDisplayName, ownerPhotoUrl, noteId, title, body, subject, sharedAt}`; written by `shareNote`; the recipient can read and delete it.
`users/{uid}/noteShares/{noteId~toUid}`: `{noteId, toUid, toUsername, toDisplayName, toPhotoUrl, sharedAt}`; written by functions; owner-read.
`rooms/{roomId}`: `{name (<=40), ownerUid, members: [uid] (<=20), memberProfiles: {uid: profile}, createdAt}`; members read; written only by functions.
`rooms/{roomId}/presence/{uid}`: `{status: studying|break|idle, subject? (<=40), updatedAt}`; members read, each member writes only their own.
`rateLimits/{uid~action}`: `{uid, action, windowStartMs, count}`; server only. `reports/{id}`: `{reporterUid, targetUid, reason, details, status, createdAtMs}`; server only.
Queries needing no composite index: rooms by `members` array-contains; notes/goals/shares by single-field order or equality.

### Local (Room, on device): `active_session`, `sessions`, `subjects`, `topics`
`active_session` and `sessions`: see `docs/TIMER.md`. `sessions` also receives a one-time copy of the server documents above
(state SYNCED), inserted with IGNORE so existing local rows win.

`subjects(subjectId PK, uid, name, nameLower, colorIndex, archived, createdAtMs)` unique on (uid, nameLower).
`topics(topicId PK, uid, subjectId, name, nameLower, archived, createdAtMs)` unique on (uid, subjectId, nameLower).
Not part of Firestore (decision 25). Room database version 2; migration 1 to 2 only adds these two tables.

### Indexes
One composite index: `chats` (members, lastMessageAt desc), in `firestore.indexes.json`. Deploy it before opening the Chats tab.

## Planned (design only, not implemented)
`subjects`, `topics`, `notes`,
`friends`, `devices`; `friendRequests`, `blocks`, `chats/{id}/messages`, `chatMembers`, `studyRooms`
(+`participants`), `activities`, `userStats` (server-written aggregates), `leaderboards/{period}/entries`,
`reports`. Each will be added with its rules, rules tests, indexes and a section here.
