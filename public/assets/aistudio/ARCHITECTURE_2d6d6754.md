# Architecture (Phase 1)

MVVM + Clean Architecture, single module, unidirectional data flow.

```
UI (Compose screens)  ->  ViewModel (StateFlow<UiState>)  ->  UseCase  ->  Repository interface
                                                                              ^ implemented in data/
                                                                    Firebase (Auth, Firestore, Functions, Storage)
```

- **domain/**: pure Kotlin. Models, validators, repository interfaces, use cases. Unit-tested on the JVM.
- **data/**: Firebase-backed repository implementations. `FirebaseErrors.kt` maps all SDK exceptions to
  `AppException`; no Firebase type leaks above this layer. Cancellation is always rethrown.
- **features/**: one package per feature; each screen has a ViewModel exposing one immutable `UiState`
  (`StateFlow`) and, where needed, a `Channel` for one-shot events.
- **core/**: Hilt modules, navigation shell, shared helpers. **ui/**: theme and reusable components.

## App shell

`SessionViewModel` combines Auth state with the profile document and emits:
`Loading | SignedOut | NeedsProfile | Ready(profile) | ProfileUnavailable(error)`.
`StudoraRoot` renders the matching graph. No screen navigates manually after login/registration: the
session state change does it, so there is a single source of truth.

## Registration / username flow

1. Client validates input (same rules as server) and creates the Auth account.
2. Client calls `claimUsername` (callable, App Check enforced). In one Firestore transaction the function
   checks the reservation and profile, then creates `usernames/{lower}`, `users/{uid}` and
   `users/{uid}/private/settings`. Retrying with the same name is a no-op (idempotent).
3. The profile snapshot listener fires; the shell moves to the app.
4. If the name is taken, the account still exists and the user lands on username setup.

## Backend

`firebase/functions/src`: `validation.ts` (zod schemas, reserved names, timezone check),
`claimUsername.ts` (transaction logic, injectable Firestore for testing), `index.ts` (callable wrapper,
auth + App Check, error-code mapping). Rules live in `firebase/firestore.rules` and `storage.rules`.

## Timer, persistence and sync (Phase 2)

`domain/timer` holds the pure state machine (`TimerEngine`) and `TimerController`, the single entry point that
changes the active session. Room (`data/local`) stores the active session and finished sessions; saving is one
transaction. `StudyTimerService` only renders the notification, arms one alarm and writes periodic checkpoints.
`SessionSyncWorker` uploads PENDING sessions to the `submitSession` function. Full design and recovery policy:
`docs/TIMER.md`.

## Subjects, history, analytics (Phase 3)

`domain/subjects` (`SubjectManager`: validation, uniqueness, archive, create-on-use), `domain/history`
(`HistoryQuery`: filters and day grouping; `RemoteSessionParser`) and `domain/analytics` (`AnalyticsCalculator`) are pure
Kotlin and unit-tested. Room holds subjects/topics (v2 migration). `SessionSyncWorker` uploads pending sessions, then
once per account downloads the server history. ViewModels combine Room flows with these pure functions on
`Dispatchers.Default`. Decisions 25-31 explain the trade-offs.

## Social (Phase 4)

`domain/social` holds the models, `RelationshipResolver`, `SearchQuery`, defensive parsers and `PrivacySettings`, all pure and
tested. `FirestoreSocialRepository` reads friends, requests and blocks as live Firestore listeners (owner-read rules) and sends
every change to a Cloud Function. `firebase/functions/src/social.ts` keeps the decisions (`decideSend`, `decideRespond`,
feed shaping) pure and unit-tested, with thin transactional wrappers tested on the emulator. Decisions 32-38.

## Chat and push (Phase 5)

`domain/chat` (pure, tested): `ChatId`, `MessageValidator`, `AttachmentPolicy` (types, 10 MiB, file-name sanitising, magic-byte sniffing),
`ChatLogic` (unread, day headers), `ChatPush` (push parsing). `FirestoreChatRepository` listens to the chat list and messages, creates
chats through `openChat`, writes messages with client ids, uploads files before their message, and keeps a per-chat read-marker cache.
`AttachmentReader` re-encodes photos. `StudoraMessagingService` receives data-only FCM, builds the notification (`ChatNotifications`),
skips it when that chat is open (`ActiveChat`), and `NotificationRouter` carries a tapped notification's chat id to navigation.
`FirebasePushRegistrar` stores this device's token (registered when the shell opens and on token refresh, removed on sign-out).
Server: `functions/src/chat.ts` (pure decisions + `openChatCore`, `messageCreatedCore`), trigger `onMessageCreated`. Decisions 39-45.

## Notes, rooms, goals, leaderboard, account (Phases 6-8)

`domain/{notes,rooms,goals,achievements,leaderboard,account}` are pure and tested (validators mirroring the rules, presence staleness,
goal period maths in the device time zone, achievement engine, response parsing). `data/repository/FirestoreLibraryRepositories.kt`
implements them: direct Firestore listeners and writes for notes, goals and presence; callable functions for sharing, rooms,
leaderboard, export, deletion and reports. Writes use `awaitOrQueued` so offline edits don't freeze the UI. Server modules:
`notes.ts`, `rooms.ts`, `leaderboard.ts`, `account.ts`, `rateLimit.ts` (pure decisions + thin Firestore wrappers, as in earlier phases).
Decisions 46-54.

## Planned / not built

Group chat, room chat/shared timers, server-side aggregates, admin moderation tools, scheduled cleanup, iOS.
