package com.example.util

import android.media.AudioAttributes
import android.media.MediaPlayer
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var prepared: Boolean = false
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(MusicPlaybackState())
    val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    fun togglePlay(
        previewUrl: String,
        trackTitle: String = "",
        loop: Boolean = true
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

        _state.value = MusicPlaybackState(
            activeUrl = cleanUrl,
            trackTitle = trackTitle,
            isLoading = true,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 30_000L,
            errorMessage = null
        )

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                isLooping = loop
                setDataSource(cleanUrl)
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
