package com.livephoto.viewer.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.livephoto.viewer.model.AlertSoundType
import com.livephoto.viewer.model.UserSettings
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Plays synthesized alert sounds with adjustable volume and haptic vibration with adjustable intensity.
 */
class AlertFeedbackManager(private val context: Context) {

    companion object {
        private const val SAMPLE_RATE = 44100
    }

    fun triggerNewPhotoAlert(settings: UserSettings) {
        if (settings.soundEnabled && settings.soundVolume > 0.01f) {
            playSound(settings.soundType, settings.soundVolume)
        }
        if (settings.vibrationEnabled && settings.vibrationIntensity > 0.01f) {
            vibrate(settings.vibrationIntensity)
        }
    }

    fun playSound(soundType: AlertSoundType, volume: Float) {
        val clampedVol = volume.coerceIn(0f, 1f)
        if (clampedVol <= 0.01f) return

        thread(isDaemon = true) {
            runCatching {
                val samples = synthesizeSound(soundType, clampedVol)
                val byteCount = samples.size * 2

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                val durationMs = (samples.size * 1000L) / SAMPLE_RATE
                Thread.sleep(durationMs + 80L)
                track.stop()
                track.release()
            }
        }
    }

    fun vibrate(intensity: Float) {
        val clamped = intensity.coerceIn(0.1f, 1f)
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            val durationMs = (50L + (clamped * 210L)).toLong()
            val amplitude = (clamped * 255f).toInt().coerceIn(1, 255)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = if (vibrator.hasAmplitudeControl()) {
                    VibrationEffect.createOneShot(durationMs, amplitude)
                } else {
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }

    private fun synthesizeSound(type: AlertSoundType, volume: Float): ShortArray {
        return when (type) {
            AlertSoundType.SOFT_CHIME -> {
                // Two-note warm chime: C5 (523Hz) -> E5 (659Hz)
                concat(
                    tone(523.25, 130, volume * 0.8f, decay = 8.0),
                    tone(659.25, 220, volume * 0.85f, decay = 6.5)
                )
            }
            AlertSoundType.WATER_DROP -> {
                // Crisp rising frequency sweep (450Hz -> 1250Hz)
                sweep(450.0, 1250.0, 140, volume * 0.85f)
            }
            AlertSoundType.CAMERA_SHUTTER -> {
                // Crisp double-click shutter feel
                concat(
                    noiseBurst(32, volume * 0.75f),
                    silence(45),
                    noiseBurst(28, volume * 0.9f)
                )
            }
            AlertSoundType.BELL_DING -> {
                // Clear single bell ding at G5 (784Hz) with harmonic
                bellTone(783.99, 280, volume * 0.85f)
            }
            AlertSoundType.TRIPLE_ARPEGGIO -> {
                // Pleasant 3-note ascending arpeggio: C5 -> E5 -> G5
                concat(
                    tone(523.25, 95, volume * 0.7f, decay = 9.0),
                    tone(659.25, 95, volume * 0.78f, decay = 9.0),
                    tone(783.99, 210, volume * 0.88f, decay = 6.0)
                )
            }
        }
    }

    private fun tone(freqHz: Double, durationMs: Int, volume: Float, decay: Double = 7.0): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = (1.0 - exp(-t * 140.0)) * exp(-t * decay)
            val sample = sin(2.0 * PI * freqHz * t) * env * volume
            (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun bellTone(freqHz: Double, durationMs: Int, volume: Float): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = (1.0 - exp(-t * 180.0)) * exp(-t * 8.0)
            val fundamental = sin(2.0 * PI * freqHz * t)
            val harmonic = 0.35 * sin(2.0 * PI * (freqHz * 2.0) * t) * exp(-t * 14.0)
            val sample = (fundamental + harmonic) * 0.75 * env * volume
            (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun sweep(startHz: Double, endHz: Double, durationMs: Int, volume: Float): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        var phase = 0.0
        return ShortArray(count) { i ->
            val progress = i.toDouble() / count
            val freq = startHz + (endHz - startHz) * progress * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = sin(PI * progress)
            val sample = sin(phase) * env * volume
            (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun noiseBurst(durationMs: Int, volume: Float): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        var seed = 1337
        return ShortArray(count) { i ->
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val white = (seed / 1073741824.0) - 1.0
            val t = i.toDouble() / count
            val env = exp(-t * 5.0)
            val sample = white * env * volume * 0.65
            (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun silence(durationMs: Int): ShortArray {
        return ShortArray((SAMPLE_RATE * durationMs) / 1000)
    }

    private fun concat(vararg parts: ShortArray): ShortArray {
        val total = parts.sumOf { it.size }
        val result = ShortArray(total)
        var offset = 0
        for (part in parts) {
            part.copyInto(result, offset)
            offset += part.size
        }
        return result
    }
}
