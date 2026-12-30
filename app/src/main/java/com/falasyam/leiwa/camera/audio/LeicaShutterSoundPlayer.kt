package com.falasyam.leiwa.camera.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.falasyam.leiwa.model.LeicaShutterSoundType
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizes authentic mechanical Leica M shutter sounds (M3 cloth, M6 classic, M11 brass)
 * using AudioTrack without relying on bundled MP3/WAV assets.
 */
object LeicaShutterSoundPlayer {
    fun play(type: LeicaShutterSoundType) {
        if (type == LeicaShutterSoundType.STANDARD) return
        thread(name = "LeicaShutterSound") {
            try {
                val sampleRate = 44100
                val durationMs = when (type) {
                    LeicaShutterSoundType.M3_CLOTH -> 115
                    LeicaShutterSoundType.M6_CLASSIC -> 95
                    LeicaShutterSoundType.M11_BRASS -> 80
                    else -> 60
                }
                val numSamples = (sampleRate * durationMs) / 1000
                val pcm = ShortArray(numSamples)

                val baseFreq = when (type) {
                    LeicaShutterSoundType.M3_CLOTH -> 190.0
                    LeicaShutterSoundType.M6_CLASSIC -> 260.0
                    LeicaShutterSoundType.M11_BRASS -> 340.0
                    else -> 240.0
                }

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    // Curtain 1 release transient + damped body resonance
                    val click1 = exp(-t * 155.0) * (
                        0.50 * sin(2.0 * PI * baseFreq * t) +
                        0.28 * sin(2.0 * PI * (baseFreq * 2.15) * t) +
                        0.22 * (Random.nextDouble() * 2.0 - 1.0)
                    )
                    // Cloth / shutter travel rustle (subtle band-like noise)
                    val travelEnv = if (t in 0.012..0.044) exp(-((t - 0.028) * 70.0) * ((t - 0.028) * 70.0)) else 0.0
                    val travel = travelEnv * 0.08 * (Random.nextDouble() * 2.0 - 1.0)
                    // Curtain 2 dampened closing thump + brass body ring
                    val t2 = (t - 0.044).coerceAtLeast(0.0)
                    val click2 = if (t >= 0.044) {
                        val ringFreq = if (type == LeicaShutterSoundType.M11_BRASS) baseFreq * 1.6 else baseFreq * 0.78
                        exp(-t2 * 105.0) * (
                            0.52 * sin(2.0 * PI * (baseFreq * 0.70) * t2) +
                            0.20 * exp(-t2 * 65.0) * sin(2.0 * PI * ringFreq * t2) +
                            0.28 * (Random.nextDouble() * 2.0 - 1.0)
                        )
                    } else 0.0
                    val sample = ((click1 + travel + click2) * 0.92).coerceIn(-1.0, 1.0)
                    pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((durationMs + 40).toLong())
                track.release()
            } catch (_: Exception) {}
        }
    }
}
