package com.example.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.BuildConfig
import com.example.data.model.PomodoroConfig
import com.example.data.model.StudyTimerMode
import com.example.data.music.SpotifyItem
import com.example.ui.theme.CircadianMode
import com.example.util.FocusSoundscape
import com.example.util.PomodoroSnapshot
import com.example.util.StudoraEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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
    val circadianMode: CircadianMode = CircadianMode.AUTO,
    val ambientHapticsEnabled: Boolean = true,
    val spotifyClientId: String = "",
    val spotifyAccessToken: String = "",
    val spotifyRefreshToken: String = "",
    val spotifyTokenExpiresAtMs: Long = 0L,
    val spotifyDisplayName: String = "",
    val pinnedSpotifyItems: List<SpotifyItem> = emptyList()
) {
    val isSpotifyConnected: Boolean
        get() = spotifyAccessToken.isNotBlank()
}

data class ActiveTimerState(
    val isActive: Boolean = false,
    val isRunning: Boolean = false,
    val subjectName: String = "",
    val category: String = "study",
    val note: String = "",
    val effectiveStartEpochMs: Long = 0L,
    val accumulatedElapsedMs: Long = 0L,
    val mode: String = StudyTimerMode.STOPWATCH.key,
    val topicName: String = "",
    val chapter: String = "",
    val objective: String = "",
    val targetSeconds: Long = 1500L,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val totalRounds: Int = 4,
    val noBreaks: Boolean = false,
    val skippedBreakSeconds: Long = 0L,
    val sessionStartWallMs: Long = 0L,
    val bootCount: Int = -1
) {
    val timerMode: StudyTimerMode
        get() = StudyTimerMode.fromKey(mode)

    val pomodoroConfig: PomodoroConfig
        get() = PomodoroConfig(
            focusMinutes = focusMinutes,
            shortBreakMinutes = shortBreakMinutes,
            longBreakMinutes = longBreakMinutes,
            rounds = totalRounds,
            noBreaks = noBreaks
        )

    fun currentElapsedSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        if (!isActive) return 0L
        val totalMs = if (isRunning) {
            (nowMs - effectiveStartEpochMs).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMs.coerceAtLeast(0L)
        }
        return (totalMs / 1000L).coerceAtMost(StudoraEngine.MAX_SESSION_SECONDS)
    }

    fun currentPomodoroSnapshot(nowMs: Long = System.currentTimeMillis()): PomodoroSnapshot? {
        if (timerMode != StudyTimerMode.POMODORO) return null
        return StudoraEngine.evaluatePomodoro(
            config = pomodoroConfig,
            activeRunningSec = currentElapsedSeconds(nowMs),
            skippedBreakSec = skippedBreakSeconds
        )
    }

    fun currentDisplaySeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val elapsed = currentElapsedSeconds(nowMs)
        return when (timerMode) {
            StudyTimerMode.STOPWATCH -> elapsed
            StudyTimerMode.COUNTDOWN -> (targetSeconds.coerceAtLeast(60L) - elapsed).coerceAtLeast(0L)
            StudyTimerMode.POMODORO -> currentPomodoroSnapshot(nowMs)?.remainingInPhaseSec ?: 0L
        }
    }

    fun currentStudiedFocusSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        return StudoraEngine.studiedSecondsForSession(
            mode = timerMode,
            elapsedRunningSec = currentElapsedSeconds(nowMs),
            targetSeconds = targetSeconds,
            pomodoroConfig = pomodoroConfig,
            skippedBreakSeconds = skippedBreakSeconds
        )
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
            circadianMode = CircadianMode.fromKey(prefs.getString(KEY_CIRCADIAN_MODE, CircadianMode.AUTO.key)),
            ambientHapticsEnabled = prefs.getBoolean(KEY_AMBIENT_HAPTICS, true),
            spotifyClientId = (prefs.getString(KEY_SPOTIFY_CLIENT_ID, "") ?: "").ifBlank {
                configuredSpotifyClientId()
            },
            spotifyAccessToken = prefs.getString(KEY_SPOTIFY_ACCESS_TOKEN, "") ?: "",
            spotifyRefreshToken = prefs.getString(KEY_SPOTIFY_REFRESH_TOKEN, "") ?: "",
            spotifyTokenExpiresAtMs = prefs.getLong(KEY_SPOTIFY_EXPIRES_MS, 0L),
            spotifyDisplayName = prefs.getString(KEY_SPOTIFY_DISPLAY_NAME, "") ?: "",
            pinnedSpotifyItems = decodeSpotifyPins(prefs.getString(KEY_SPOTIFY_PINS, "") ?: "")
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

    fun setCircadianMode(mode: CircadianMode) {
        prefs.edit()
            .putBoolean(KEY_CIRCADIAN_LIGHTING, true)
            .putString(KEY_CIRCADIAN_MODE, mode.key)
            .apply()
        _settings.value = _settings.value.copy(
            circadianLightingEnabled = true,
            circadianMode = mode
        )
    }

    fun setAmbientHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AMBIENT_HAPTICS, enabled).apply()
        _settings.value = _settings.value.copy(ambientHapticsEnabled = enabled)
    }

    fun setSpotifyClientId(clientId: String) {
        val clean = clientId.trim()
        prefs.edit().putString(KEY_SPOTIFY_CLIENT_ID, clean).apply()
        _settings.value = _settings.value.copy(
            spotifyClientId = clean.ifBlank { configuredSpotifyClientId() }
        )
    }

    fun savePendingSpotifyAuth(clientId: String, codeVerifier: String, state: String) {
        prefs.edit()
            .putString(KEY_SPOTIFY_CLIENT_ID, clientId.trim())
            .putString(KEY_SPOTIFY_PKCE_VERIFIER, codeVerifier)
            .putString(KEY_SPOTIFY_PKCE_STATE, state)
            .apply()
        _settings.value = _settings.value.copy(spotifyClientId = clientId.trim())
    }

    fun consumePendingSpotifyAuth(): Triple<String, String, String> {
        val clientId = (prefs.getString(KEY_SPOTIFY_CLIENT_ID, "") ?: "").ifBlank {
            configuredSpotifyClientId()
        }
        val verifier = prefs.getString(KEY_SPOTIFY_PKCE_VERIFIER, "") ?: ""
        val state = prefs.getString(KEY_SPOTIFY_PKCE_STATE, "") ?: ""
        prefs.edit()
            .remove(KEY_SPOTIFY_PKCE_VERIFIER)
            .remove(KEY_SPOTIFY_PKCE_STATE)
            .apply()
        return Triple(clientId, verifier, state)
    }

    fun saveSpotifySession(
        accessToken: String,
        refreshToken: String,
        expiresAtMs: Long,
        displayName: String
    ) {
        prefs.edit()
            .putString(KEY_SPOTIFY_ACCESS_TOKEN, accessToken)
            .putString(KEY_SPOTIFY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_SPOTIFY_EXPIRES_MS, expiresAtMs)
            .putString(KEY_SPOTIFY_DISPLAY_NAME, displayName)
            .apply()
        _settings.value = _settings.value.copy(
            spotifyAccessToken = accessToken,
            spotifyRefreshToken = refreshToken,
            spotifyTokenExpiresAtMs = expiresAtMs,
            spotifyDisplayName = displayName
        )
    }

    fun clearSpotifySession() {
        prefs.edit()
            .remove(KEY_SPOTIFY_ACCESS_TOKEN)
            .remove(KEY_SPOTIFY_REFRESH_TOKEN)
            .remove(KEY_SPOTIFY_EXPIRES_MS)
            .remove(KEY_SPOTIFY_DISPLAY_NAME)
            .apply()
        _settings.value = _settings.value.copy(
            spotifyAccessToken = "",
            spotifyRefreshToken = "",
            spotifyTokenExpiresAtMs = 0L,
            spotifyDisplayName = ""
        )
    }

    fun addPinnedSpotifyItem(item: SpotifyItem) {
        val updated = (listOf(item) + _settings.value.pinnedSpotifyItems.filterNot { it.uri == item.uri })
            .take(8)
        saveSpotifyPins(updated)
    }

    fun removePinnedSpotifyItem(uri: String) {
        val updated = _settings.value.pinnedSpotifyItems.filterNot { it.uri == uri }
        saveSpotifyPins(updated)
    }

    private fun saveSpotifyPins(items: List<SpotifyItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("uri", item.uri)
                    put("webUrl", item.webUrl)
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("artworkUrl", item.artworkUrl)
                    put("trackCount", item.trackCount)
                    put("itemType", item.itemType)
                }
            )
        }
        prefs.edit().putString(KEY_SPOTIFY_PINS, arr.toString()).apply()
        _settings.value = _settings.value.copy(pinnedSpotifyItems = items)
    }

    private fun decodeSpotifyPins(raw: String): List<SpotifyItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    val uri = obj.optString("uri", "")
                    val title = obj.optString("title", "")
                    if (uri.isBlank() || title.isBlank()) continue
                    add(
                        SpotifyItem(
                            id = id,
                            uri = uri,
                            webUrl = obj.optString("webUrl", ""),
                            title = title,
                            subtitle = obj.optString("subtitle", ""),
                            artworkUrl = obj.optString("artworkUrl", ""),
                            trackCount = obj.optInt("trackCount", 0),
                            itemType = obj.optString("itemType", "playlist")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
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
            accumulatedElapsedMs = prefs.getLong(KEY_TIMER_ACCUM_MS, 0L),
            mode = prefs.getString(KEY_TIMER_MODE, StudyTimerMode.STOPWATCH.key) ?: StudyTimerMode.STOPWATCH.key,
            topicName = prefs.getString(KEY_TIMER_TOPIC, "") ?: "",
            chapter = prefs.getString(KEY_TIMER_CHAPTER, "") ?: "",
            objective = prefs.getString(KEY_TIMER_OBJECTIVE, "") ?: "",
            targetSeconds = prefs.getLong(KEY_TIMER_TARGET_SEC, 1500L),
            focusMinutes = prefs.getInt(KEY_TIMER_POMO_FOCUS, 25),
            shortBreakMinutes = prefs.getInt(KEY_TIMER_POMO_SHORT, 5),
            longBreakMinutes = prefs.getInt(KEY_TIMER_POMO_LONG, 15),
            totalRounds = prefs.getInt(KEY_TIMER_POMO_ROUNDS, 4),
            noBreaks = prefs.getBoolean(KEY_TIMER_POMO_NO_BREAKS, false),
            skippedBreakSeconds = prefs.getLong(KEY_TIMER_SKIPPED_BREAK_SEC, 0L),
            sessionStartWallMs = prefs.getLong(KEY_TIMER_WALL_START_MS, 0L),
            bootCount = prefs.getInt(KEY_TIMER_BOOT_COUNT, -1)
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
            .putString(KEY_TIMER_MODE, state.mode)
            .putString(KEY_TIMER_TOPIC, state.topicName)
            .putString(KEY_TIMER_CHAPTER, state.chapter)
            .putString(KEY_TIMER_OBJECTIVE, state.objective)
            .putLong(KEY_TIMER_TARGET_SEC, state.targetSeconds)
            .putInt(KEY_TIMER_POMO_FOCUS, state.focusMinutes)
            .putInt(KEY_TIMER_POMO_SHORT, state.shortBreakMinutes)
            .putInt(KEY_TIMER_POMO_LONG, state.longBreakMinutes)
            .putInt(KEY_TIMER_POMO_ROUNDS, state.totalRounds)
            .putBoolean(KEY_TIMER_POMO_NO_BREAKS, state.noBreaks)
            .putLong(KEY_TIMER_SKIPPED_BREAK_SEC, state.skippedBreakSeconds)
            .putLong(KEY_TIMER_WALL_START_MS, state.sessionStartWallMs)
            .putInt(KEY_TIMER_BOOT_COUNT, state.bootCount)
            .apply()
    }

    fun clearTimerState() {
        saveTimerState(ActiveTimerState())
    }

    private fun configuredSpotifyClientId(): String {
        val raw = BuildConfig.SPOTIFY_CLIENT_ID.trim()
        return if (raw == "SPOTIFY_CLIENT_ID_PLACEHOLDER") "" else raw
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
        const val KEY_CIRCADIAN_MODE = "circadian_mode"
        const val KEY_AMBIENT_HAPTICS = "ambient_haptics_enabled"
        const val KEY_SPOTIFY_CLIENT_ID = "spotify_client_id"
        const val KEY_SPOTIFY_ACCESS_TOKEN = "spotify_access_token"
        const val KEY_SPOTIFY_REFRESH_TOKEN = "spotify_refresh_token"
        const val KEY_SPOTIFY_EXPIRES_MS = "spotify_expires_ms"
        const val KEY_SPOTIFY_DISPLAY_NAME = "spotify_display_name"
        const val KEY_SPOTIFY_PKCE_VERIFIER = "spotify_pkce_verifier"
        const val KEY_SPOTIFY_PKCE_STATE = "spotify_pkce_state"
        const val KEY_SPOTIFY_PINS = "spotify_pinned_items"

        const val KEY_TIMER_ACTIVE = "timer_active"
        const val KEY_TIMER_RUNNING = "timer_running"
        const val KEY_TIMER_SUBJECT = "timer_subject"
        const val KEY_TIMER_CATEGORY = "timer_category"
        const val KEY_TIMER_NOTE = "timer_note"
        const val KEY_TIMER_START_MS = "timer_start_ms"
        const val KEY_TIMER_ACCUM_MS = "timer_accum_ms"
        const val KEY_TIMER_MODE = "timer_mode"
        const val KEY_TIMER_TOPIC = "timer_topic"
        const val KEY_TIMER_CHAPTER = "timer_chapter"
        const val KEY_TIMER_OBJECTIVE = "timer_objective"
        const val KEY_TIMER_TARGET_SEC = "timer_target_sec"
        const val KEY_TIMER_POMO_FOCUS = "timer_pomo_focus"
        const val KEY_TIMER_POMO_SHORT = "timer_pomo_short"
        const val KEY_TIMER_POMO_LONG = "timer_pomo_long"
        const val KEY_TIMER_POMO_ROUNDS = "timer_pomo_rounds"
        const val KEY_TIMER_POMO_NO_BREAKS = "timer_pomo_no_breaks"
        const val KEY_TIMER_SKIPPED_BREAK_SEC = "timer_skipped_break_sec"
        const val KEY_TIMER_WALL_START_MS = "timer_wall_start_ms"
        const val KEY_TIMER_BOOT_COUNT = "timer_boot_count"
    }
}
