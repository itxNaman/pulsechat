# Study timer: design, recovery policy, sync

## Principles
1. **Time is derived, not counted.** Duration is a pure function of persisted state and
   `SystemClock.elapsedRealtime()` (monotonic, keeps counting in sleep, immune to wall-clock edits).
   There is no per-second background loop. The UI ticker runs only while a running session's screen
   is visible; the notification uses the system chronometer.
2. **Persist before you start.** The session row is written to Room (with a client UUID) *before* the
   foreground service is started. The service is optional for correctness: it only keeps the
   notification current.
3. **One writer.** `TimerController` is the only thing that changes the active session (UI, service and
   notification actions all go through it). Every change is an atomic Room transaction keyed by session id.

## State machine

```
            start()                    pause()                  resume()
  Idle ───────────────► Running ◄──────────────► Paused ───────────────► Running
                          │  │                      │
        finish() / auto   │  │ reboot while running │ finish()
        complete at end   │  ▼                      │
                          │ Recovered (closed at    │
                          │ last checkpoint)        │
                          ▼                         ▼
                       Completed ───────────► Saved (PENDING) ──► Synced | Rejected
        discard() or < 1 min ─► Discarded (nothing saved)
```
`Interrupted` from the brief is realised as **Recovered** (reboot) and **Continue** (process death in the
same boot: nothing is lost because time is derived).

## Modes
- **Stopwatch**: studied = running time, capped at 12 h (auto-completes at the cap).
- **Countdown**: 1 min to 12 h; completes at the target; studied never exceeds the target.
- **Pomodoro**: focus / short break / long break, N rounds, long break every M rounds, optional "no breaks".
  The schedule is a deterministic list of segments over a "timeline" = running time + skipped break time.
  Only focus segments count as studied time. Skipping a break adds its remaining length to the timeline.
  Phase changes are announced by one inexact alarm to the service (no loop).

## Persisted fields (Room `active_session`)
`sessionId` (UUID), `uid`, metadata, mode + config, `startWallMs`, `bootCount`, `status`,
`accumulatedActiveMs`, `segmentStartElapsedMs`, `skippedBreakMs`, `checkpointWallMs`, `checkpointStudiedMs`.
A unique index on `uid` guarantees at most one active session per user.

## Recovery policy (documented, as required)
| Situation | Outcome |
|---|---|
| App/process killed, same boot, session running | Nothing lost. On next launch `reconcile()` continues it; the service is restarted while the app is visible. |
| Countdown/Pomodoro/12 h cap reached while app was closed | Completed with the real end time (`now - overrun`), saved, user is told. |
| **Device rebooted while running** | `elapsedRealtime` resets, so unobserved time is never invented. The session is closed at the **last checkpoint** (written every 60 s while running by the service, and at pause/resume), marked `recovered`, saved, and the user is told. Worst-case loss is about one checkpoint interval (more if the service was not running). |
| Device rebooted while **paused** | Nothing lost: paused sessions stay paused and can be resumed (boot count is re-stamped on resume). |
| Recovered / finished with < 1 minute studied | Removed, not saved. |
| User signs out while a session runs | The session is finished and saved to *that* account first. |
| Wall clock changed by the user | Durations are unaffected (monotonic). The saved end time is clamped so `end - start >= studied`. |

Reboot detection uses `Settings.Global.BOOT_COUNT` when available, and falls back to
`elapsedRealtime < segmentStart`.

## Duplicate / double-count prevention
- Start: unique index on `uid` -> a second `start()` fails with `SessionAlreadyActive`.
- Finish: `complete()` deletes the active row and inserts the saved session in **one transaction**; a second
  call finds no active session and does nothing. Saved sessions use the session id as primary key
  (`INSERT OR IGNORE`).
- Upload: the session id is the Firestore document id; `submitSession` is idempotent and returns the
  original result for a repeat.

## Foreground service (Android 14/15 rules)
- Type `specialUse` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, permissions `FOREGROUND_SERVICE` and
  `FOREGROUND_SERVICE_SPECIAL_USE`. **Play Console requires a foreground-service declaration for
  `specialUse`**; describe it as the user-initiated study timer notification. (`specialUse` has no
  system timeout, so there is no `onTimeout` handling.)
- Started only while the app is visible (`startForegroundService`) and calls `startForeground` immediately.
  Returns `START_NOT_STICKY`: restarting from the background is restricted, so after a kill the next launch
  restarts it. If a background start is refused, the exception is caught and the session stays correct.
- Notification: "STUDORA - <subject>", chronometer, Pause/Resume, Skip break (Pomodoro breaks), Stop.
- `POST_NOTIFICATIONS` is requested when the user taps **Start studying**. Without it the timer still
  works; only the notification is hidden.
- Alarms are **inexact** (`setAndAllowWhileIdle`): exact alarms need a permission a study timer is not
  entitled to. In Doze a break alert can arrive late; timer accuracy is unaffected.

## Offline-first sync
Room is the source of truth. A saved session starts `PENDING` (this is the outbox). `SessionSyncWorker`
(WorkManager, network constraint, exponential backoff, unique work with APPEND_OR_REPLACE) calls
`submitSession` for each pending row:
- accepted -> `SYNCED` (+ `validatedSec` from the server)
- `invalid-argument` / `failed-precondition` (implausible or overlapping) -> `REJECTED` (kept locally, shown as
  "Not counted", excluded from local stats)
- anything else (offline, server busy, App Check hiccup) -> stays `PENDING`, retried.
The UI states how many sessions are waiting to sync and never claims "synced" while any are pending.

## Server validation (`submitSession`)
Clients submit a **claim**, never totals. The function validates with `validateClaim`: end after start, span
<= 7 days, studied >= 60 s and <= 12 h, studied <= wall-clock span (+5 s rounding), end not in the future
(+5 min skew), start not older than 30 days, and no overlap with the user's other sessions. It writes
`validatedDurationSec`; only that field may feed aggregates, streaks and leaderboards (Phase 3 and 7).
Known limit: wall-clock start/end are client-supplied, so a determined user could fabricate plausible,
non-overlapping sessions. Defences added later: per-day caps, rate limits, anomaly checks (Phase 7/8).

## Deliberately not in Phase 2
Server-side streaks/aggregates, subjects/topics management (subject is free text for now), the break-nudge
after long sessions, shared room timers, per-user rate limiting.
