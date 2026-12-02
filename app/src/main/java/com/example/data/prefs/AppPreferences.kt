package com.example.data.prefs

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System Default"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.find { it.key == key } ?: SYSTEM
    }
}

data class UserSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notifyMessages: Boolean = true,
    val notifyFriendRequests: Boolean = true,
    val notifyCalls: Boolean = true,
    val backgroundSyncEnabled: Boolean = true,
    val hideNotificationSender: Boolean = true
)

data class ActiveTimerState(
    val isActive: Boolean = false,
    val isRunning: Boolean = false,
    val subjectName: String = "",
    val category: String = "study",
    val note: String = "",
    val effectiveStartEpochMs: Long = 0L,
    val accumulatedElapsedMs: Long = 0L
) {
    fun currentElapsedSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        if (!isActive) return 0L
        val totalMs = if (isRunning) {
            (nowMs - effectiveStartEpochMs).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMs.coerceAtLeast(0L)
        }
        return totalMs / 1000L
    }
}

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettingsState> = _settings.asStateFlow()

    private fun loadSettings(): UserSettingsState {
        return UserSettingsState(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key)),
            notifyMessages = prefs.getBoolean(KEY_NOTIFY_MESSAGES, true),
            notifyFriendRequests = prefs.getBoolean(KEY_NOTIFY_REQUESTS, true),
            notifyCalls = prefs.getBoolean(KEY_NOTIFY_CALLS, true),
            backgroundSyncEnabled = prefs.getBoolean(KEY_BG_SYNC, true),
            hideNotificationSender = prefs.getBoolean(KEY_HIDE_NOTIF_SENDER, true)
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.key).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setNotifyMessages(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_MESSAGES, enabled).apply()
        _settings.value = _settings.value.copy(notifyMessages = enabled)
    }

    fun setNotifyFriendRequests(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_REQUESTS, enabled).apply()
        _settings.value = _settings.value.copy(notifyFriendRequests = enabled)
    }

    fun setNotifyCalls(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_CALLS, enabled).apply()
        _settings.value = _settings.value.copy(notifyCalls = enabled)
    }

    fun setBackgroundSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BG_SYNC, enabled).apply()
        _settings.value = _settings.value.copy(backgroundSyncEnabled = enabled)
    }

    fun setHideNotificationSender(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_NOTIF_SENDER, enabled).apply()
        _settings.value = _settings.value.copy(hideNotificationSender = enabled)
    }

    fun loadTimerState(): ActiveTimerState {
        val active = prefs.getBoolean(KEY_TIMER_ACTIVE, false)
        if (!active) return ActiveTimerState()
        return ActiveTimerState(
            isActive = true,
            isRunning = prefs.getBoolean(KEY_TIMER_RUNNING, false),
            subjectName = prefs.getString(KEY_TIMER_SUBJECT, "") ?: "",
            category = prefs.getString(KEY_TIMER_CATEGORY, "study") ?: "study",
            note = prefs.getString(KEY_TIMER_NOTE, "") ?: "",
            effectiveStartEpochMs = prefs.getLong(KEY_TIMER_START_MS, 0L),
            accumulatedElapsedMs = prefs.getLong(KEY_TIMER_ACCUM_MS, 0L)
        )
    }

    fun saveTimerState(state: ActiveTimerState) {
        prefs.edit()
            .putBoolean(KEY_TIMER_ACTIVE, state.isActive)
            .putBoolean(KEY_TIMER_RUNNING, state.isRunning)
            .putString(KEY_TIMER_SUBJECT, state.subjectName)
            .putString(KEY_TIMER_CATEGORY, state.category)
            .putString(KEY_TIMER_NOTE, state.note)
            .putLong(KEY_TIMER_START_MS, state.effectiveStartEpochMs)
            .putLong(KEY_TIMER_ACCUM_MS, state.accumulatedElapsedMs)
            .apply()
    }

    fun clearTimerState() {
        saveTimerState(ActiveTimerState())
    }

    private companion object {
        const val PREFS_NAME = "pulsechat_prefs"
        const val KEY_THEME = "theme_mode"
        const val KEY_NOTIFY_MESSAGES = "notify_messages"
        const val KEY_NOTIFY_REQUESTS = "notify_requests"
        const val KEY_NOTIFY_CALLS = "notify_calls"
        const val KEY_BG_SYNC = "background_sync_enabled"
        const val KEY_HIDE_NOTIF_SENDER = "hide_notification_sender"

        const val KEY_TIMER_ACTIVE = "timer_active"
        const val KEY_TIMER_RUNNING = "timer_running"
        const val KEY_TIMER_SUBJECT = "timer_subject"
        const val KEY_TIMER_CATEGORY = "timer_category"
        const val KEY_TIMER_NOTE = "timer_note"
        const val KEY_TIMER_START_MS = "timer_start_ms"
        const val KEY_TIMER_ACCUM_MS = "timer_accum_ms"
    }
}
