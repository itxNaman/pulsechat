package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.example.data.music.SongSearchService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Collections

data class MusicPlaybackState(
    val activeUrl: String? = null,
    val trackTitle: String = "",
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 30_000L,
    val errorMessage: String? = null
)

object MusicClipPlayer {

    private const val MAX_CACHED_CLIPS = 18
    private const val MIN_VALID_AUDIO_BYTES = 4096L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val inFlightPrefetches = Collections.synchronizedSet(HashSet<String>())
    private var mediaPlayer: MediaPlayer? = null
    private var prepared: Boolean = false
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(MusicPlaybackState())
    val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    fun prefetchClip(context: Context, previewUrl: String) {
        val cleanUrl = previewUrl.trim()
        if (!cleanUrl.startsWith("https://")) return
        val appContext = context.applicationContext
        val cacheFile = cacheFileFor(appContext, cleanUrl)
        if (cacheFile.exists() && cacheFile.length() >= MIN_VALID_AUDIO_BYTES) return
        if (!inFlightPrefetches.add(cleanUrl)) return

        scope.launch(Dispatchers.IO) {
            try {
                cacheFile.parentFile?.mkdirs()
                val request = Request.Builder()
                    .url(cleanUrl)
                    .header("User-Agent", "PulseChat/1.0")
                    .build()
                SongSearchService.httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val bytes = response.body?.bytes() ?: return@use
                    if (bytes.size < MIN_VALID_AUDIO_BYTES) return@use
                    val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                    tmpFile.writeBytes(bytes)
                    if (!tmpFile.renameTo(cacheFile)) {
                        cacheFile.writeBytes(bytes)
                        tmpFile.delete()
                    }
                    trimCacheDir(cacheFile.parentFile)
                }
            } catch (_: Exception) {
                // Silent prefetch failure; live HTTPS streaming remains available
            } finally {
                inFlightPrefetches.remove(cleanUrl)
            }
        }
    }

    fun togglePlay(
        previewUrl: String,
        trackTitle: String = "",
        loop: Boolean = true,
        context: Context? = null
    ) {
        val cleanUrl = previewUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            _state.value = MusicPlaybackState(errorMessage = "Audio preview unavailable for this song.")
            return
        }

        val current = _state.value
        if (current.activeUrl == cleanUrl && mediaPlayer != null) {
            if (current.isLoading) return
            if (prepared) {
                try {
                    val mp = mediaPlayer ?: return
                    if (mp.isPlaying) {
                        mp.pause()
                        stopProgressTicker()
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L),
                            errorMessage = null
                        )
                    } else {
                        VoiceNotePlayer.stop()
                        FocusSoundscapePlayer.pause()
                        mp.start()
                        _state.value = _state.value.copy(
                            isPlaying = true,
                            errorMessage = null
                        )
                        startProgressTicker()
                    }
                    return
                } catch (_: Exception) {
                    stop()
                }
            }
        }

        stop()
        VoiceNotePlayer.stop()
        FocusSoundscapePlayer.pause()

        val cachedFile = context?.applicationContext?.let { cacheFileFor(it, cleanUrl) }
            ?.takeIf { it.exists() && it.length() >= MIN_VALID_AUDIO_BYTES }

        if (cachedFile == null && context != null) {
            prefetchClip(context, cleanUrl)
        }

        _state.value = MusicPlaybackState(
            activeUrl = cleanUrl,
            trackTitle = trackTitle,
            isLoading = cachedFile == null,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 30_000L,
            errorMessage = null
        )

        val dataSource = cachedFile?.absolutePath ?: cleanUrl

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                isLooping = loop
                setDataSource(dataSource)
                setOnPreparedListener { player ->
                    if (mediaPlayer !== player) return@setOnPreparedListener
                    prepared = true
                    val actualDuration = runCatching { player.duration.toLong() }
                        .getOrDefault(30_000L)
                        .takeIf { it > 0L } ?: 30_000L
                    runCatching { player.start() }
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isPlaying = true,
                        positionMs = 0L,
                        durationMs = actualDuration,
                        errorMessage = null
                    )
                    startProgressTicker()
                }
                setOnCompletionListener { player ->
                    if (mediaPlayer !== player) return@setOnCompletionListener
                    if (!loop) {
                        stop()
                    }
                }
                setOnErrorListener { player, _, _ ->
                    if (mediaPlayer === player) {
                        if (cachedFile != null) {
                            runCatching { cachedFile.delete() }
                        }
                        releaseInternal()
                        _state.value = MusicPlaybackState(
                            errorMessage = "Unable to stream this clip right now."
                        )
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            releaseInternal()
            _state.value = MusicPlaybackState(
                errorMessage = "Unable to start audio playback."
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        if (!prepared) return
        val maxDur = _state.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, maxDur).toInt()
        runCatching {
            mp.seekTo(clamped)
            _state.value = _state.value.copy(positionMs = clamped.toLong())
        }
    }

    fun stop() {
        releaseInternal()
        _state.value = MusicPlaybackState()
    }

    private fun cacheFileFor(context: Context, url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val hash = digest.take(12).joinToString("") { "%02x".format(it) }
        return File(File(context.cacheDir, "music_cache"), "$hash.m4a")
    }

    private fun trimCacheDir(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        if (files.size <= MAX_CACHED_CLIPS) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_CLIPS)
            .forEach { runCatching { it.delete() } }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && prepared) {
                    val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    if (_state.value.isPlaying != playing || _state.value.positionMs != pos) {
                        _state.value = _state.value.copy(
                            isPlaying = playing,
                            positionMs = pos
                        )
                    }
                    if (!playing) break
                } else {
                    break
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun releaseInternal() {
        stopProgressTicker()
        prepared = false
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
    }
}
