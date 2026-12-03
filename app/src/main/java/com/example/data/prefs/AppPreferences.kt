package com.example.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.util.FocusSoundscape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System Default"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.find { it.key == key } ?: SYSTEM
    }
}

enum class ChatWallpaper(val key: String, val label: String) {
    DEFAULT("default", "Default"),
    AURORA_MINT("aurora_mint", "Aurora"),
    MIDNIGHT_COSMOS("midnight_cosmos", "Cosmos"),
    WARM_SAND("warm_sand", "Sandstone"),
    BOTANICAL_GRID("botanical_grid", "Calm Grid"),
    CUSTOM_PHOTO("custom_photo", "Photo");

    companion object {
        fun fromKey(key: String?): ChatWallpaper = entries.find { it.key == key } ?: DEFAULT
    }
}

data class UserSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notifyMessages: Boolean = true,
    val notifyFriendRequests: Boolean = true,
    val notifyCalls: Boolean = true,
    val backgroundSyncEnabled: Boolean = true,
    val hideNotificationSender: Boolean = true,
    val chatWallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    val customWallpaperPath: String = "",
    val focusSoundscape: FocusSoundscape = FocusSoundscape.OFF,
    val focusSoundscapeVolume: Float = 0.45f,
    val circadianLightingEnabled: Boolean = true,
    val ambientHapticsEnabled: Boolean = true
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
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettingsState> = _settings.asStateFlow()

    private fun loadSettings(): UserSettingsState {
        val wallpaper = ChatWallpaper.fromKey(prefs.getString(KEY_CHAT_WALLPAPER, ChatWallpaper.DEFAULT.key))
        val savedPath = prefs.getString(KEY_CUSTOM_WALLPAPER_PATH, "") ?: ""
        val validPath = if (savedPath.isNotBlank() && File(savedPath).exists()) savedPath else ""
        val effectiveWallpaper = if (wallpaper == ChatWallpaper.CUSTOM_PHOTO && validPath.isBlank()) {
            ChatWallpaper.DEFAULT
        } else {
            wallpaper
        }
        return UserSettingsState(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key)),
            notifyMessages = prefs.getBoolean(KEY_NOTIFY_MESSAGES, true),
            notifyFriendRequests = prefs.getBoolean(KEY_NOTIFY_REQUESTS, true),
            notifyCalls = prefs.getBoolean(KEY_NOTIFY_CALLS, true),
            backgroundSyncEnabled = prefs.getBoolean(KEY_BG_SYNC, true),
            hideNotificationSender = prefs.getBoolean(KEY_HIDE_NOTIF_SENDER, true),
            chatWallpaper = effectiveWallpaper,
            customWallpaperPath = validPath,
            focusSoundscape = FocusSoundscape.fromKey(prefs.getString(KEY_FOCUS_SOUNDSCAPE, FocusSoundscape.OFF.key)),
            focusSoundscapeVolume = prefs.getFloat(KEY_FOCUS_SOUNDSCAPE_VOLUME, 0.45f).coerceIn(0.1f, 1.0f),
            circadianLightingEnabled = prefs.getBoolean(KEY_CIRCADIAN_LIGHTING, true),
            ambientHapticsEnabled = prefs.getBoolean(KEY_AMBIENT_HAPTICS, true)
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

    fun setChatWallpaper(wallpaper: ChatWallpaper) {
        prefs.edit().putString(KEY_CHAT_WALLPAPER, wallpaper.key).apply()
        _settings.value = _settings.value.copy(chatWallpaper = wallpaper)
    }

    fun setFocusSoundscape(soundscape: FocusSoundscape) {
        prefs.edit().putString(KEY_FOCUS_SOUNDSCAPE, soundscape.key).apply()
        _settings.value = _settings.value.copy(focusSoundscape = soundscape)
    }

    fun setFocusSoundscapeVolume(volume: Float) {
        val clamped = volume.coerceIn(0.1f, 1.0f)
        prefs.edit().putFloat(KEY_FOCUS_SOUNDSCAPE_VOLUME, clamped).apply()
        _settings.value = _settings.value.copy(focusSoundscapeVolume = clamped)
    }

    fun setCircadianLightingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CIRCADIAN_LIGHTING, enabled).apply()
        _settings.value = _settings.value.copy(circadianLightingEnabled = enabled)
    }

    fun setAmbientHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AMBIENT_HAPTICS, enabled).apply()
        _settings.value = _settings.value.copy(ambientHapticsEnabled = enabled)
    }

    suspend fun setCustomWallpaperImage(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxDim = 1600
            var sampleSize = 1
            while ((boundsOpts.outWidth / sampleSize) > maxDim || (boundsOpts.outHeight / sampleSize) > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: error("Could not read selected image")

            val destFile = File(appContext.filesDir, "chat_wallpaper.jpg")
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            bitmap.recycle()

            val path = destFile.absolutePath
            prefs.edit()
                .putString(KEY_CHAT_WALLPAPER, ChatWallpaper.CUSTOM_PHOTO.key)
                .putString(KEY_CUSTOM_WALLPAPER_PATH, path)
                .apply()
            _settings.value = _settings.value.copy(
                chatWallpaper = ChatWallpaper.CUSTOM_PHOTO,
                customWallpaperPath = path
            )
            path
        }
    }

    fun resetChatWallpaper() {
        val oldPath = prefs.getString(KEY_CUSTOM_WALLPAPER_PATH, "").orEmpty()
        if (oldPath.isNotBlank()) {
            runCatching { File(oldPath).delete() }
        }
        prefs.edit()
            .putString(KEY_CHAT_WALLPAPER, ChatWallpaper.DEFAULT.key)
            .remove(KEY_CUSTOM_WALLPAPER_PATH)
            .apply()
        _settings.value = _settings.value.copy(
            chatWallpaper = ChatWallpaper.DEFAULT,
            customWallpaperPath = ""
        )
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
        const val KEY_CHAT_WALLPAPER = "chat_wallpaper"
        const val KEY_CUSTOM_WALLPAPER_PATH = "custom_wallpaper_path"
        const val KEY_FOCUS_SOUNDSCAPE = "focus_soundscape"
        const val KEY_FOCUS_SOUNDSCAPE_VOLUME = "focus_soundscape_volume"
        const val KEY_CIRCADIAN_LIGHTING = "circadian_lighting_enabled"
        const val KEY_AMBIENT_HAPTICS = "ambient_haptics_enabled"

        const val KEY_TIMER_ACTIVE = "timer_active"
        const val KEY_TIMER_RUNNING = "timer_running"
        const val KEY_TIMER_SUBJECT = "timer_subject"
        const val KEY_TIMER_CATEGORY = "timer_category"
        const val KEY_TIMER_NOTE = "timer_note"
        const val KEY_TIMER_START_MS = "timer_start_ms"
        const val KEY_TIMER_ACCUM_MS = "timer_accum_ms"
    }
}
