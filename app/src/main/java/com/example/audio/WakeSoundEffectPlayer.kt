package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.example.util.AppPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "WakeSoundEffectPlayer"

enum class WakeSoundCue {
    START_LISTENING,
    STOP_LISTENING,
    WAKE_ACTIVATED
}

data class WakeSoundEvent(
    val cue: WakeSoundCue,
    val timestampMillis: Long = System.currentTimeMillis()
)

/**
 * Synthesizes subtle, low-volume, smooth-envelope earcon chimes when wake-word listening
 * starts, stops, or recognizes the user's custom app nickname.
 */
object WakeSoundEffectPlayer {
    const val SAMPLE_RATE_HZ = 24_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var playbackJob: Job? = null

    private val _lastSoundEvent = MutableStateFlow<WakeSoundEvent?>(null)
    val lastSoundEvent: StateFlow<WakeSoundEvent?> = _lastSoundEvent.asStateFlow()

    private val _recentSoundHistory = MutableStateFlow<List<WakeSoundCue>>(emptyList())
    val recentSoundHistory: StateFlow<List<WakeSoundCue>> = _recentSoundHistory.asStateFlow()

    fun playStartListeningCue(context: Context? = null) {
        playCue(context, WakeSoundCue.START_LISTENING)
    }

    fun playStopListeningCue(context: Context? = null) {
        playCue(context, WakeSoundCue.STOP_LISTENING)
    }

    fun playWakeActivatedCue(context: Context? = null) {
        playCue(context, WakeSoundCue.WAKE_ACTIVATED)
    }

    fun clearHistoryForTesting() {
        _lastSoundEvent.value = null
        _recentSoundHistory.value = emptyList()
    }

    fun playCue(context: Context?, cue: WakeSoundCue) {
        if (!AppPreferencesManager.wakeSoundFeedbackEnabled.value) return
        if (isDeviceSilent(context)) return

        _lastSoundEvent.value = WakeSoundEvent(cue = cue)
        _recentSoundHistory.value = (_recentSoundHistory.value + cue).takeLast(12)

        val pcm = buildCuePcm(cue)
        val durationMs = ((pcm.size.toDouble() / SAMPLE_RATE_HZ) * 1000.0).toLong().coerceAtLeast(80L)

        playbackJob?.cancel()
        playbackJob = scope.launch {
            playPcmBufferSafely(pcm, durationMs)
        }
    }

    private fun isDeviceSilent(context: Context?): Boolean {
        val ctx = context?.applicationContext ?: return false
        return runCatching {
            val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT
        }.getOrDefault(false)
    }

    internal fun buildCuePcm(cue: WakeSoundCue): ShortArray {
        return when (cue) {
            WakeSoundCue.START_LISTENING -> {
                // Soft rising two-note chime (D5 -> A5)
                val note1 = generateTonePcm(freqHz = 587.33, durationMs = 65, gain = 0.15f)
                val gap = ShortArray((SAMPLE_RATE_HZ * 0.012).toInt())
                val note2 = generateTonePcm(freqHz = 880.00, durationMs = 105, gain = 0.17f)
                note1 + gap + note2
            }
            WakeSoundCue.STOP_LISTENING -> {
                // Soft descending two-note chime (E5 -> A4)
                val note1 = generateTonePcm(freqHz = 659.25, durationMs = 60, gain = 0.14f)
                val gap = ShortArray((SAMPLE_RATE_HZ * 0.010).toInt())
                val note2 = generateTonePcm(freqHz = 440.00, durationMs = 95, gain = 0.13f)
                note1 + gap + note2
            }
            WakeSoundCue.WAKE_ACTIVATED -> {
                // Gentle bright two-note confirmation (E5 -> B5)
                val note1 = generateTonePcm(freqHz = 659.25, durationMs = 55, gain = 0.16f)
                val gap = ShortArray((SAMPLE_RATE_HZ * 0.010).toInt())
                val note2 = generateTonePcm(freqHz = 987.77, durationMs = 110, gain = 0.18f)
                note1 + gap + note2
            }
        }
    }

    internal fun generateTonePcm(
        freqHz: Double,
        durationMs: Int,
        gain: Float = 0.15f,
        sampleRateHz: Int = SAMPLE_RATE_HZ
    ): ShortArray {
        val totalSamples = ((sampleRateHz * durationMs) / 1000.0).toInt().coerceAtLeast(1)
        val samples = ShortArray(totalSamples)
        val clampedGain = gain.coerceIn(0.01f, 0.5f)
        val attackSamples = (totalSamples * 0.18).toInt().coerceAtLeast(1)
        val releaseStart = (totalSamples * 0.40).toInt().coerceAtLeast(attackSamples)

        for (i in 0 until totalSamples) {
            val env = when {
                i < attackSamples -> {
                    0.5 * (1.0 - cos(PI * i / attackSamples))
                }
                i >= releaseStart -> {
                    val releaseLen = (totalSamples - releaseStart).coerceAtLeast(1)
                    val progress = (i - releaseStart).toDouble() / releaseLen
                    0.5 * (1.0 + cos(PI * progress))
                }
                else -> 1.0
            }
            // Fundamental sine + very subtle 2nd harmonic warmth (10%)
            val phase = 2.0 * PI * freqHz * i / sampleRateHz
            val wave = 0.90 * sin(phase) + 0.10 * sin(phase * 2.0)
            val scaled = (wave * env * clampedGain * Short.MAX_VALUE).toInt()
            samples[i] = scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return samples
    }

    private suspend fun playPcmBufferSafely(pcm: ShortArray, durationMs: Long) {
        var track: AudioTrack? = null
        try {
            val byteSize = pcm.size * 2
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE_HZ)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return
            }

            val written = track.write(pcm, 0, pcm.size)
            if (written > 0) {
                track.play()
                delay(durationMs + 75L)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "AudioTrack chime skipped on this runtime: ${t.message}")
        } finally {
            runCatching {
                if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track?.release()
            }
        }
    }
}
