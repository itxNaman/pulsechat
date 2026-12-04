package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.PomodoroConfig
import com.example.data.model.StudyTimerMode
import com.example.data.prefs.ActiveTimerState
import com.example.data.prefs.AppPreferences
import com.example.data.repository.ChatRepository
import com.example.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object StudyTimerController {
    private val _timerState = MutableStateFlow(ActiveTimerState())
    val timerState: StateFlow<ActiveTimerState> = _timerState.asStateFlow()

    fun syncFromPrefs(context: Context) {
        val state = AppPreferences(context).loadTimerState()
        _timerState.value = state
    }

    fun startTimer(
        context: Context,
        subjectName: String,
        category: String,
        note: String,
        friendUids: List<String>,
        mode: StudyTimerMode = StudyTimerMode.STOPWATCH,
        topicName: String = "",
        chapter: String = "",
        objective: String = "",
        targetSeconds: Long = 1500L,
        pomodoroConfig: PomodoroConfig = PomodoroConfig()
    ) {
        val now = System.currentTimeMillis()
        val state = ActiveTimerState(
            isActive = true,
            isRunning = true,
            subjectName = subjectName.trim(),
            category = category,
            note = note.trim(),
            effectiveStartEpochMs = now,
            accumulatedElapsedMs = 0L,
            mode = mode.key,
            topicName = topicName.trim().take(100),
            chapter = chapter.trim().take(100),
            objective = objective.trim().take(120),
            targetSeconds = targetSeconds.coerceIn(60L, 12L * 3600L),
            focusMinutes = pomodoroConfig.focusMinutes.coerceIn(1, 180),
            shortBreakMinutes = pomodoroConfig.shortBreakMinutes.coerceIn(1, 60),
            longBreakMinutes = pomodoroConfig.longBreakMinutes.coerceIn(1, 90),
            totalRounds = pomodoroConfig.rounds.coerceIn(1, 12),
            noBreaks = pomodoroConfig.noBreaks,
            skippedBreakSeconds = 0L,
            sessionStartWallMs = now
        )
        AppPreferences(context).saveTimerState(state)
        _timerState.value = state

        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_START
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun pauseTimer(context: Context, friendUids: List<String>) {
        val current = _timerState.value
        if (!current.isActive || !current.isRunning) return
        val elapsedMs = (System.currentTimeMillis() - current.effectiveStartEpochMs).coerceAtLeast(0L)
        val paused = current.copy(
            isRunning = false,
            accumulatedElapsedMs = elapsedMs
        )
        AppPreferences(context).saveTimerState(paused)
        _timerState.value = paused

        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_PAUSE
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun resumeTimer(context: Context, friendUids: List<String>) {
        val current = _timerState.value
        if (!current.isActive || current.isRunning) return
        val effectiveStart = System.currentTimeMillis() - current.accumulatedElapsedMs
        val resumed = current.copy(
            isRunning = true,
            effectiveStartEpochMs = effectiveStart
        )
        AppPreferences(context).saveTimerState(resumed)
        _timerState.value = resumed

        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_RESUME
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun skipBreak(context: Context, friendUids: List<String>) {
        val current = _timerState.value
        if (!current.isActive || current.timerMode != StudyTimerMode.POMODORO) return
        val now = System.currentTimeMillis()
        val snap = current.currentPomodoroSnapshot(now) ?: return
        if (!snap.isBreak) return
        val updated = current.copy(
            skippedBreakSeconds = current.skippedBreakSeconds + snap.remainingInPhaseSec.coerceAtLeast(1L)
        )
        AppPreferences(context).saveTimerState(updated)
        _timerState.value = updated

        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_REFRESH
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun stopAndSave(context: Context, friendUids: List<String>) {
        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_STOP_AND_SAVE
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { context.startService(intent) }
    }

    fun discard(context: Context, friendUids: List<String>) {
        AppPreferences(context).clearTimerState()
        _timerState.value = ActiveTimerState()
        val intent = Intent(context, StudyTimerService::class.java).apply {
            action = StudyTimerService.ACTION_DISCARD
            putStringArrayListExtra(StudyTimerService.EXTRA_FRIEND_UIDS, ArrayList(friendUids))
        }
        runCatching { context.startService(intent) }
    }

    internal fun clearState(context: Context) {
        AppPreferences(context).clearTimerState()
        _timerState.value = ActiveTimerState()
    }
}

class StudyTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var cachedFriendUids: List<String> = emptyList()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationHelper.ensureChannels(this)
        intent?.getStringArrayListExtra(EXTRA_FRIEND_UIDS)?.let {
            cachedFriendUids = it
        }

        val prefs = AppPreferences(this)
        val timerState = prefs.loadTimerState()

        when (intent?.action) {
            ACTION_START, ACTION_RESUME, ACTION_REFRESH -> {
                if (!timerState.isActive) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                promoteToForeground(buildNotification(timerState))
                serviceScope.launch {
                    val repo = ChatRepository(applicationContext)
                    if (repo.currentUserId() != null) {
                        repo.updateLiveStudyPresence(
                            studying = true,
                            subjectName = timerState.subjectName,
                            category = timerState.category,
                            note = timerState.note,
                            sessionStartedAtMs = timerState.effectiveStartEpochMs,
                            friendUids = cachedFriendUids
                        )
                    }
                }
            }
            ACTION_PAUSE -> {
                if (!timerState.isActive) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                promoteToForeground(buildNotification(timerState))
                serviceScope.launch {
                    val repo = ChatRepository(applicationContext)
                    if (repo.currentUserId() != null) {
                        repo.updateLiveStudyPresence(
                            studying = false,
                            subjectName = timerState.subjectName,
                            category = timerState.category,
                            note = "Paused",
                            sessionStartedAtMs = 0L,
                            friendUids = cachedFriendUids
                        )
                    }
                }
            }
            ACTION_SKIP_BREAK -> {
                StudyTimerController.skipBreak(this, cachedFriendUids)
            }
            ACTION_STOP_AND_SAVE -> {
                val now = System.currentTimeMillis()
                val studiedSec = timerState.currentStudiedFocusSeconds(now).coerceAtLeast(1L)
                val startWall = timerState.sessionStartWallMs.takeIf { it > 0L } ?: timerState.effectiveStartEpochMs
                StudyTimerController.clearState(this)
                serviceScope.launch {
                    try {
                        val repo = ChatRepository(applicationContext)
                        if (repo.currentUserId() != null && timerState.subjectName.isNotBlank()) {
                            repo.logCompletedStudySession(
                                subjectName = timerState.subjectName,
                                category = timerState.category,
                                note = timerState.note,
                                durationSeconds = studiedSec,
                                friendUids = cachedFriendUids,
                                mode = timerState.mode,
                                topicName = timerState.topicName,
                                chapter = timerState.chapter,
                                objective = timerState.objective,
                                startAtMs = startWall,
                                endAtMs = now
                            )
                        }
                    } finally {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        NotificationManagerCompat.from(this@StudyTimerService).cancel(NOTIFICATION_ID)
                        stopSelf()
                    }
                }
            }
            ACTION_DISCARD -> {
                StudyTimerController.clearState(this)
                serviceScope.launch {
                    try {
                        val repo = ChatRepository(applicationContext)
                        if (repo.currentUserId() != null) {
                            repo.updateLiveStudyPresence(
                                studying = false,
                                subjectName = "",
                                category = "study",
                                note = "",
                                sessionStartedAtMs = 0L,
                                friendUids = cachedFriendUids
                            )
                        }
                    } finally {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        NotificationManagerCompat.from(this@StudyTimerService).cancel(NOTIFICATION_ID)
                        stopSelf()
                    }
                }
            }
            else -> {
                if (!timerState.isActive) {
                    stopSelf()
                } else {
                    promoteToForeground(buildNotification(timerState))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(state: ActiveTimerState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, "library")
        }
        val openPending = PendingIntent.getActivity(
            this,
            901,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, StudyTimerService::class.java).apply {
            action = ACTION_STOP_AND_SAVE
            putStringArrayListExtra(EXTRA_FRIEND_UIDS, ArrayList(cachedFriendUids))
        }
        val stopPending = PendingIntent.getService(
            this,
            902,
            stopIntent,
            serviceFlags()
        )

        val pauseResumeIntent = Intent(this, StudyTimerService::class.java).apply {
            action = if (state.isRunning) ACTION_PAUSE else ACTION_RESUME
            putStringArrayListExtra(EXTRA_FRIEND_UIDS, ArrayList(cachedFriendUids))
        }
        val pauseResumePending = PendingIntent.getService(
            this,
            903,
            pauseResumeIntent,
            serviceFlags()
        )

        val pomoSnap = state.currentPomodoroSnapshot()
        val actionLabel = when {
            state.timerMode == StudyTimerMode.POMODORO && pomoSnap != null -> {
                "Pomodoro ${pomoSnap.phase.label} (${pomoSnap.roundIndex}/${pomoSnap.totalRounds})"
            }
            state.timerMode == StudyTimerMode.COUNTDOWN -> "Timer"
            state.category == "fitness" -> "Fitness"
            state.category == "project" -> "Project"
            else -> "Studying"
        }

        val topicSuffix = if (state.topicName.isNotBlank()) " · ${state.topicName}" else ""
        val builder = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_STUDY_TIMER)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$actionLabel: ${state.subjectName}$topicSuffix")
            .setContentText(
                if (state.isRunning) state.note.ifBlank { state.objective.ifBlank { "Focus session active" } }
                else "Paused • Tap to resume or finish"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, if (state.isRunning) "Pause" else "Resume", pauseResumePending)
            .addAction(0, "Finish & Save", stopPending)

        if (pomoSnap?.isBreak == true && state.isRunning) {
            val skipIntent = Intent(this, StudyTimerService::class.java).apply {
                action = ACTION_SKIP_BREAK
                putStringArrayListExtra(EXTRA_FRIEND_UIDS, ArrayList(cachedFriendUids))
            }
            val skipPending = PendingIntent.getService(this, 904, skipIntent, serviceFlags())
            builder.addAction(0, "Skip Break", skipPending)
        }

        if (state.isRunning && state.effectiveStartEpochMs > 0L) {
            builder.setUsesChronometer(true)
            builder.setWhen(state.effectiveStartEpochMs)
        } else {
            builder.setUsesChronometer(false)
        }

        return builder.build()
    }

    private fun serviceFlags(): Int {
        return PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.action.STUDY_START"
        const val ACTION_PAUSE = "com.example.action.STUDY_PAUSE"
        const val ACTION_RESUME = "com.example.action.STUDY_RESUME"
        const val ACTION_REFRESH = "com.example.action.STUDY_REFRESH"
        const val ACTION_SKIP_BREAK = "com.example.action.STUDY_SKIP_BREAK"
        const val ACTION_STOP_AND_SAVE = "com.example.action.STUDY_STOP_AND_SAVE"
        const val ACTION_DISCARD = "com.example.action.STUDY_DISCARD"
        const val EXTRA_FRIEND_UIDS = "extra_friend_uids"
        private const val NOTIFICATION_ID = 4041
    }
}
