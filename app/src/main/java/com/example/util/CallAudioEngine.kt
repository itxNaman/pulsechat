package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Full-duplex 8kHz G.711 u-law audio engine streaming low-bandwidth voice packets
 * over Firestore real-time snapshots plus standard telephony ringback, waiting, and busy tones.
 */
class CallAudioEngine(
    private val context: Context,
    private val onSendAudioChunk: suspend (seq: Int, base64Payload: String) -> Unit
) {
    private val sampleRate = 8000
    private val frameSamples = 1600 // 200ms frames (~1.6 KB encoded) for low latency
    private var captureJob: Job? = null
    private var toneJob: Job? = null
    private var toneGenerator: ToneGenerator? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    @Volatile var isMuted: Boolean = false
    private val playedSeqs = HashSet<Int>()

    fun startRingbackTone(scope: CoroutineScope, isWaitingTone: Boolean = false) {
        stopTone()
        toneJob = scope.launch(Dispatchers.Default) {
            val tg = try {
                ToneGenerator(AudioManager.STREAM_VOICE_CALL, 75)
            } catch (_: Exception) {
                null
            } ?: return@launch
            toneGenerator = tg
            try {
                while (isActive) {
                    val toneType = if (isWaitingTone) {
                        ToneGenerator.TONE_SUP_CALL_WAITING
                    } else {
                        ToneGenerator.TONE_SUP_RINGTONE
                    }
                    tg.startTone(toneType, 1100)
                    delay(3200L)
                }
            } catch (_: Exception) {
            } finally {
                try { tg.stopTone() } catch (_: Exception) {}
                try { tg.release() } catch (_: Exception) {}
            }
        }
    }

    fun playBusyTone(scope: CoroutineScope) {
        stopTone()
        toneJob = scope.launch(Dispatchers.Default) {
            val tg = try {
                ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80)
            } catch (_: Exception) {
                null
            } ?: return@launch
            toneGenerator = tg
            try {
                repeat(3) {
                    if (!isActive) return@repeat
                    tg.startTone(ToneGenerator.TONE_SUP_BUSY, 320)
                    delay(620L)
                }
            } catch (_: Exception) {
            } finally {
                try { tg.stopTone() } catch (_: Exception) {}
                try { tg.release() } catch (_: Exception) {}
            }
        }
    }

    fun stopTone() {
        toneJob?.cancel()
        toneJob = null
        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        stopTone()
        stop()
        (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode =
            AudioManager.MODE_IN_COMMUNICATION

        val trackBufSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 2)

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(trackBufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build().apply {
                play()
            }

        val recBufSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 2)

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            recBufSize
        )

        if (audioRecord?.state == AudioRecord.STATE_INITIALIZED) {
            audioRecord?.startRecording()
            captureJob = scope.launch(Dispatchers.IO) {
                val pcmBuffer = ShortArray(frameSamples)
                var seq = 0
                while (isActive) {
                    val read = audioRecord?.read(pcmBuffer, 0, frameSamples) ?: -1
                    if (read > 0 && !isMuted) {
                        // Simple energy gate to avoid sending pure silence
                        var maxAmp = 0
                        for (i in 0 until read) {
                            val a = abs(pcmBuffer[i].toInt())
                            if (a > maxAmp) maxAmp = a
                        }
                        if (maxAmp > 180) {
                            val encoded = encodeULaw(pcmBuffer, read)
                            val b64 = Base64.encodeToString(encoded, Base64.NO_WRAP)
                            onSendAudioChunk(seq++, b64)
                        }
                    }
                }
            }
        }
    }

    fun playRemoteChunk(seq: Int, base64Payload: String) {
        if (!playedSeqs.add(seq)) return
        try {
            val ulaw = Base64.decode(base64Payload, Base64.DEFAULT)
            val pcm = decodeULaw(ulaw)
            audioTrack?.write(pcm, 0, pcm.size)
        } catch (_: Exception) {
        }
    }

    fun setSpeakerphone(enabled: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = enabled
    }

    fun stop() {
        stopTone()
        captureJob?.cancel()
        captureJob = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            audioTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
        playedSeqs.clear()
        setSpeakerphone(false)
        (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode = AudioManager.MODE_NORMAL
    }

    private fun encodeULaw(pcm: ShortArray, length: Int): ByteArray {
        val out = ByteArray(length)
        for (i in 0 until length) {
            out[i] = linearToULawSample(pcm[i].toInt())
        }
        return out
    }

    private fun decodeULaw(ulaw: ByteArray): ShortArray {
        val out = ShortArray(ulaw.size)
        for (i in ulaw.indices) {
            out[i] = uLawToLinearSample(ulaw[i])
        }
        return out
    }

    private fun linearToULawSample(sample: Int): Byte {
        var s = sample
        val sign = if (s < 0) {
            s = -s
            0x80
        } else 0
        if (s > 32635) s = 32635
        s += 0x84
        var exp = 7
        var expMask = 0x4000
        while ((s and expMask) == 0 && exp > 0) {
            exp--
            expMask = expMask shr 1
        }
        val mantissa = (s shr (exp + 3)) and 0x0F
        return (sign or (exp shl 4) or mantissa).inv().toByte()
    }

    private fun uLawToLinearSample(ulawByte: Byte): Short {
        val u = ulawByte.toInt().inv() and 0xFF
        val sign = u and 0x80
        val exp = (u shr 4) and 0x07
        val mantissa = u and 0x0F
        var sample = ((mantissa shl 3) + 0x84) shl exp
        sample -= 0x84
        return (if (sign != 0) -sample else sample).toShort()
    }
}
