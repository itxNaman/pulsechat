# Threat model: Phase 1 (STRIDE, accounts and profiles)

| Threat | Scenario | Mitigation | Status |
|---|---|---|---|
| Spoofing | Writing to someone else's profile | Rules: update requires `request.auth.uid == uid` | rules tests written, **not yet run** |
| Spoofing | Forging identity in `claimUsername` | uid taken from verified `request.auth`, never from payload; schema `.strict()` rejects extra keys | unit-tested (schema) |
| Tampering | Changing immutable fields (`username`, `uid`, `createdAt`) | `affectedKeys().hasOnly([...])` | rules tests written, not run |
| Tampering | Client-chosen timestamps | `updatedAt == request.time` required | rules tests written, not run |
| Tampering | Stealing a username / two users same name | Single Firestore transaction on `usernames/{lower}`; client writes denied | emulator tests written, not run |
| Repudiation | Disputing consent | Server-written `termsAcceptedAt` | by design |
| Info disclosure | Enumerating users/usernames | `list` denied on `users` and `usernames`; `get` only by exact key | rules tests written, not run |
| Info disclosure | Reading private settings | Owner-only `private/settings` | rules tests written, not run |
| Info disclosure | Account discovery via password reset | Uniform success message | implemented |
| Info disclosure | Location data in photos | Re-encode strips EXIF | implemented, untested on device |
| DoS / abuse | Scripted account/username claims | App Check enforced on Functions; `maxInstances: 10`; per-user throttling TBD | partial (Phase 8) |
| DoS | Oversized uploads | Storage rules size/type limit; client caps and downsizes | rules tests written, not run |
| Elevation | Client creating profile or reservation | Denied by rules; Admin SDK only in Cloud Function | rules tests written, not run |
| Secrets | Admin keys in app | None in client; `google-services.json` git-ignored | by design |

## Phase 2 additions (study sessions)

| Threat | Scenario | Mitigation | Status |
|---|---|---|---|
| Tampering | Client writes inflated sessions or totals directly | `users/{uid}/sessions` is read-only for clients; only `submitSession` writes | rules tests written, not run |
| Tampering | Inflated claim (more studied time than elapsed, future dates, overlapping sessions, > 12 h) | `validateClaim` + overlap check in a transaction; strict schema rejects extra fields | unit-tested (claim validation); emulator tests written, not run |
| Tampering | Fabricated but plausible, non-overlapping sessions (wall-clock is client-supplied) | **Not fully prevented.** Mitigations planned: per-day caps, rate limits, anomaly checks (Phases 7-8) | open |
| Repudiation / replay | Resubmitting a session to double count | Session id is the document id; idempotent transaction | emulator tests written, not run |
| Info disclosure | Another user reads your session history | Owner-only rule | rules tests written, not run |
| Info disclosure | Another account on the same device sees local sessions | Every Room query is filtered by uid; sign-out saves the running session to its owner first | unit-tested at controller level |
| DoS | Spamming `submitSession` | App Check enforced; strict validation; per-user rate limit still to add | partial |
| Safety | Unhealthy marathon sessions | 12 h cap per session; leaderboard caps and break nudges planned | partial |

| Info disclosure | Local database read on a rooted or backed-up device | Not encrypted at rest (Room is plain SQLite); holds study sessions, subjects and notes of the session. Android app data is sandboxed; backup rules not yet reviewed | open (Phase 8: review `allowBackup`/data-extraction rules, consider encryption) |
| Tampering | Forged server documents poisoning the restored history | Restore reads only the signed-in user's own `users/{uid}/sessions` (client-write denied by rules); malformed documents are skipped by a strict parser | parser unit-tested; rules tests written, not run |

## Phase 4 additions (friends and activity)

| Threat | Scenario | Mitigation | Status |
|---|---|---|---|
| Spoofing / tampering | Forging a friendship or accepting your own request | Clients cannot write friends/requests/blocks; uids come from the verified token; only the recipient can respond | rules + emulator tests written, not run; decisions unit-tested |
| Info disclosure | Enumerating accounts | `users`/`usernames` not listable; search needs sign-in + App Check, 2+ chars, 10 results | rules tests written, not run |
| Info disclosure | Learning that someone blocked you | Blocked sender gets "not found"; blocks are owner-read only; excluded from search | unit-tested decision; emulator tests written |
| Info disclosure | Seeing a friend's private study data | Feed built server-side, fail-closed on privacy, only subject/topic/duration (each opt-in); never notes, goals or chapters; stops at unfriend/block | unit-tested (shaping); emulator tests written |
| Harassment | Repeated requests after a decline | 7-day cooldown with a vague message; block; 50 pending limit | unit-tested decision |
| DoS / cost | Many feed refreshes with 100 friends | App Check, 14-day window, 5 sessions per friend, 50 items; per-user rate limiting still missing | open (Phase 8) |
| Info disclosure | Malicious photo URL or markup from another user | Only `https://` photo URLs accepted by the client parser; all text rendered as plain text | unit-tested (parser) |
| Spam | Sending requests to everyone found by search | 50 pending cap, 100 friend cap; no bulk APIs; no per-user rate limit yet | partial |

## Phase 5 additions (chat, attachments, push)

| Threat | Scenario | Mitigation | Status |
|---|---|---|---|
| Spoofing | Sending as someone else | Rules: `senderUid == auth.uid`, server timestamp, exact keys | rules tests written, not run |
| Tampering | Editing or deleting a sent message, overwriting an attachment | Messages and files immutable for clients | rules tests written, not run |
| Info disclosure | Reading others' chats or files | Members-only reads (Firestore and Storage via `firestore.get`); read markers owner-only (no receipts) | rules tests written, not run |
| Harassment | Messaging after unfriend/block | Sending needs a current friendship (rules); a block removes it and is invisible to the blocked person | rules tests written, not run |
| Info disclosure | Message text leaking via push | Data-only push, no text; private-visibility notification | unit-tested payload |
| Info disclosure | Reading or hijacking device tokens | Tokens write-only for the owner; invalid tokens removed; sign-out deletes this device's token | rules tests written, not run |
| Malicious file | HTML/SVG/executable or mislabelled file as an "image" | Allowlist (JPEG/PNG/WebP/PDF) in rules and client; client sniffs magic bytes, re-encodes images; app never opens PDFs itself, only saves them | partial: a modified client can still mislabel bytes (rules cannot inspect content) |
| DoS / cost | Message or upload flooding | 10 MiB and 2000-char caps, friends-only; no per-user rate limit | open (Phase 8) |
| Info disclosure | Notification contents on lock screen | Only sender name, no text | by design |

## Phases 6-8 additions (notes, rooms, goals, leaderboard, account)

| Threat | Scenario | Mitigation | Status |
|---|---|---|---|
| Info disclosure | Reading someone's notes or goals | Owner-only rules; sharing copies a snapshot via a function that checks friendship both ways and blocks | rules tests written, not run; decisions unit-tested |
| Tampering | Forging a "shared with me" note | Recipients can't create/update shared copies; only the function writes them | rules tests written, not run |
| Harassment | Adding someone to a room, spam invites | Friends only, owner only, 20 cap, 60 invites/hour, member can leave, report + block | partial (no accept step, decision 48) |
| Info disclosure | Non-members seeing who studies in a room | Room and presence reads require membership | rules tests written, not run |
| Spoofing | Writing another member's presence | Only own presence doc, server timestamp, fixed keys | rules tests written, not run |
| Info disclosure | Leaderboard exposing people | Friends only; friend appears only after opting in (fail closed); validated durations only | unit-tested |
| Abuse / cost | Hammering callables | Per-user rate limits; App Check; `maxInstances` | unit-tested limiter; direct writes unlimited (open) |
| Account takeover | Stolen unlocked phone deletes the account | Password re-confirmation + sign-in within 5 min + typed DELETE | unit-tested rule; flow untested on device |
| Data remanence | Data left after deletion | Idempotent deletion of profile, username, sessions, notes, goals, friendships, rooms, chats, attachments, avatar, tokens; reports kept | emulator test written, not run |
| Info disclosure | Export used to exfiltrate | Export returns only the caller's own data, rate-limited 5/day | by design |

Open items for Phase 8: per-user rate limiting, account deletion/export, abuse reporting, App Check
enforcement review, minors' data review (DPDP), security-rules audit as features are added.
