package com.example.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tanh

enum class FocusSoundscape(
    val key: String,
    val label: String,
    val subtitle: String
) {
    OFF("off", "Off", "Quiet studio"),
    RAIN("rain", "Rain", "Soft steady rain"),
    BROWN_NOISE("brown_noise", "Brown", "Deep warm hush"),
    LOFI_VINYL("lofi_vinyl", "Vinyl", "Warm lo-fi crackle");

    companion object {
        fun fromKey(key: String?): FocusSoundscape =
            entries.find { it.key == key } ?: OFF
    }
}

data class SoundscapePlaybackState(
    val activeSoundscape: FocusSoundscape = FocusSoundscape.OFF,
    val isPlaying: Boolean = false,
    val volume: Float = 0.45f
)

/**
 * Pure procedural DSP synthesizer for zero-dependency, 100% offline focus soundscapes.
 * Deterministic XorShift64 noise + multi-stage filtering avoids heap allocations inside audio loops.
 */
object FocusSoundscapeSynth {
    const val SAMPLE_RATE = 22050

    class DspState(seed: Long = 0x5EED_CAFE_BABEL) {
        var rngState: Long = if (seed == 0L) 0x9E3779B97F4A7C15UL.toLong() else seed
        var pinkB0 = 0f
        var pinkB1 = 0f
        var pinkB2 = 0f
        var brownAcc = 0f
        var brownDcPrevX = 0f
        var brownDcPrevY = 0f
        var dropEnv = 0f
        var vinylCrackleEnv = 0f
        var vinylPopEnv = 0f
        var lfoPhase = 0.0
        var humPhase = 0.0
        var fadeGain = 0f

        fun nextSignedUnit(): Float {
            var x = rngState
            x = x xor (x shl 13)
            x = x xor (x ushr 7)
            x = x xor (x shl 17)
            rngState = x
            // Map top 24 bits to [-1f, 1f]
            val u = ((x ushr 40).toInt()) / 8388608.0f
            return u - 1.0f
        }

        fun nextUnit(): Float = (nextSignedUnit() + 1f) * 0.5f
    }

    fun fillFrame(
        soundscape: FocusSoundscape,
        buffer: ShortArray,
        count: Int = buffer.size,
        volume: Float = 0.45f,
        dsp: DspState,
        immediateFullGain: Boolean = false
    ) {
        val clampedCount = count.coerceIn(0, buffer.size)
        if (soundscape == FocusSoundscape.OFF || clampedCount == 0) {
            for (i in 0 until clampedCount) buffer[i] = 0
            dsp.fadeGain = 0f
            return
        }

        val targetGain = volume.coerceIn(0.05f, 1.0f)
        if (immediateFullGain) {
            dsp.fadeGain = 1.0f
        }

        val lfoStep = (2.0 * PI * 0.14) / SAMPLE_RATE
        val humStep = (2.0 * PI * 58.0) / SAMPLE_RATE

        for (i in 0 until clampedCount) {
            if (!immediateFullGain && dsp.fadeGain < 1.0f) {
                dsp.fadeGain = (dsp.fadeGain + 0.00018f).coerceAtMost(1.0f)
            }

            val rawSample = when (soundscape) {
                FocusSoundscape.RAIN -> sampleRain(dsp, lfoStep)
                FocusSoundscape.BROWN_NOISE -> sampleBrownNoise(dsp)
                FocusSoundscape.LOFI_VINYL -> sampleLofiVinyl(dsp, humStep)
                FocusSoundscape.OFF -> 0f
            }

            val scaled = (rawSample * targetGain * dsp.fadeGain * 26000f)
                .coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat())
            buffer[i] = scaled.toInt().toShort()
        }
    }

    private fun sampleRain(dsp: DspState, lfoStep: Double): Float {
        val white = dsp.nextSignedUnit()
        // 3-pole gentle pink/band-shaped steady rain bed
        dsp.pinkB0 = 0.996f * dsp.pinkB0 + white * 0.055f
        dsp.pinkB1 = 0.972f * dsp.pinkB1 + white * 0.088f
        dsp.pinkB2 = 0.720f * dsp.pinkB2 + white * 0.210f
        val bed = (dsp.pinkB0 + dsp.pinkB1 * 0.65f + dsp.pinkB2 * 0.35f) * 0.45f

        // Slow natural wind-wash modulation (~0.14 Hz)
        dsp.lfoPhase += lfoStep
        if (dsp.lfoPhase >= 2.0 * PI) dsp.lfoPhase -= 2.0 * PI
        val swell = 0.84f + 0.16f * sin(dsp.lfoPhase).toFloat()

        // Occasional delicate raindrop shimmer
        if (dsp.nextUnit() > 0.9992f) {
            dsp.dropEnv = (dsp.dropEnv + 0.32f).coerceAtMost(0.45f)
        } else {
            dsp.dropEnv *= 0.985f
        }
        val droplet = dsp.dropEnv * white * 0.45f

        return tanh((bed * swell + droplet) * 1.15f)
    }

    private fun sampleBrownNoise(dsp: DspState): Float {
        val white = dsp.nextSignedUnit()
        dsp.brownAcc = (dsp.brownAcc + 0.022f * white) / 1.022f
        // Gentle DC blocker (cutoff ~5 Hz) so deep rumble stays clean without DC offset drift
        val y = dsp.brownAcc - dsp.brownDcPrevX + 0.9985f * dsp.brownDcPrevY
        dsp.brownDcPrevX = dsp.brownAcc
        dsp.brownDcPrevY = y
        return tanh(y * 2.15f) * 0.85f
    }

    private fun sampleLofiVinyl(dsp: DspState, humStep: Double): Float {
        val white = dsp.nextSignedUnit()
        // Soft warm turntable room tone + gentle analog floor
        dsp.brownAcc = (dsp.brownAcc + 0.014f * white) / 1.016f
        dsp.humPhase += humStep
        if (dsp.humPhase >= 2.0 * PI) dsp.humPhase -= 2.0 * PI
        val warmBed = (dsp.brownAcc * 0.7f) + sin(dsp.humPhase).toFloat() * 0.028f +
            sin(dsp.humPhase * 2.0).toFloat() * 0.012f

        // Fine vinyl surface crackle
        if (dsp.nextUnit() > 0.9945f) {
            dsp.vinylCrackleEnv = (dsp.vinylCrackleEnv + 0.28f + dsp.nextUnit() * 0.25f).coerceAtMost(0.65f)
        } else {
            dsp.vinylCrackleEnv *= 0.82f
        }

        // Sparse soft warm vinyl dust ticks
        if (dsp.nextUnit() > 0.99968f) {
            dsp.vinylPopEnv = (dsp.vinylPopEnv + 0.55f).coerceAtMost(0.85f)
        } else {
            dsp.vinylPopEnv *= 0.93f
        }

        val crackle = dsp.vinylCrackleEnv * white * 0.42f + dsp.vinylPopEnv * (0.5f + 0.5f * white) * 0.38f
        return tanh((warmBed + crackle) * 1.1f) * 0.82f
    }
}

object FocusSoundscapePlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playJob: Job? = null

    private val _state = MutableStateFlow(SoundscapePlaybackState())
    val state: StateFlow<SoundscapePlaybackState> = _state.asStateFlow()

    @Volatile
    private var liveVolume: Float = 0.45f

    @Volatile
    private var activeType: FocusSoundscape = FocusSoundscape.OFF

    fun selectSoundscape(
        soundscape: FocusSoundscape,
        volume: Float = _state.value.volume,
        playImmediately: Boolean = true
    ) {
        val cleanVol = volume.coerceIn(0.1f, 1.0f)
        liveVolume = cleanVol
        if (soundscape == FocusSoundscape.OFF) {
            stop()
            return
        }
        val current = _state.value
        if (current.activeSoundscape == soundscape && current.isPlaying && playImmediately) {
            // Tapping already playing soundscape pauses cleanly
            pause()
            return
        }
        activeType = soundscape
        if (playImmediately) {
            startEngine(soundscape, cleanVol)
        } else {
            stopEngineOnly()
            _state.value = SoundscapePlaybackState(
                activeSoundscape = soundscape,
                isPlaying = false,
                volume = cleanVol
            )
        }
    }

    fun syncWithTimer(
        isTimerRunning: Boolean,
        preferredSoundscape: FocusSoundscape,
        volume: Float
    ) {
        val cleanVol = volume.coerceIn(0.1f, 1.0f)
        liveVolume = cleanVol
        if (preferredSoundscape == FocusSoundscape.OFF) {
            if (_state.value.isPlaying) stop()
            return
        }
        if (isTimerRunning) {
            if (!_state.value.isPlaying || _state.value.activeSoundscape != preferredSoundscape) {
                startEngine(preferredSoundscape, cleanVol)
            }
        } else {
            if (_state.value.isPlaying) {
                pause()
            } else {
                _state.value = _state.value.copy(activeSoundscape = preferredSoundscape, volume = cleanVol)
            }
        }
    }

    fun setVolume(volume: Float) {
        val cleanVol = volume.coerceIn(0.1f, 1.0f)
        liveVolume = cleanVol
        _state.value = _state.value.copy(volume = cleanVol)
    }

    fun pause() {
        stopEngineOnly()
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun stop() {
        stopEngineOnly()
        activeType = FocusSoundscape.OFF
        _state.value = SoundscapePlaybackState(
            activeSoundscape = FocusSoundscape.OFF,
            isPlaying = false,
            volume = liveVolume
        )
    }

    private fun startEngine(soundscape: FocusSoundscape, volume: Float) {
        stopEngineOnly()
        // Yield audio stage cleanly when ambient focus sound starts
        MusicClipPlayer.stop()
        VoiceNotePlayer.stop()

        activeType = soundscape
        liveVolume = volume
        _state.value = SoundscapePlaybackState(
            activeSoundscape = soundscape,
            isPlaying = true,
            volume = volume
        )

        playJob = scope.launch {
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    FocusSoundscapeSynth.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val frameSamples = (FocusSoundscapeSynth.SAMPLE_RATE / 10).coerceAtLeast(1024)
                val bufferBytes = maxOf(minBuf, frameSamples * 2)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(FocusSoundscapeSynth.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                val dsp = FocusSoundscapeSynth.DspState()
                val pcmBuffer = ShortArray(frameSamples)

                while (isActive && activeType != FocusSoundscape.OFF) {
                    FocusSoundscapeSynth.fillFrame(
                        soundscape = activeType,
                        buffer = pcmBuffer,
                        count = pcmBuffer.size,
                        volume = liveVolume,
                        dsp = dsp
                    )
                    val written = track.write(pcmBuffer, 0, pcmBuffer.size)
                    if (written < 0) break
                }
            } catch (_: Throwable) {
                // Safe fallback under test runners or devices without audio sink
            } finally {
                runCatching {
                    track?.pause()
                    track?.flush()
                    track?.release()
                }
            }
        }
    }

    private fun stopEngineOnly() {
        val job = playJob
        playJob = null
        job?.cancel()
    }
}
