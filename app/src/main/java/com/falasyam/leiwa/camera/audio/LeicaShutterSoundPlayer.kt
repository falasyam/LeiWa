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
                    // Curtain 1 click (t ~ 0.00 - 0.025s)
                    val click1 = exp(-t * 140.0) * (0.65 * sin(2.0 * PI * baseFreq * t) + 0.35 * (Random.nextDouble() * 2.0 - 1.0))
                    // Curtain 2 soft thump (t ~ 0.045s)
                    val t2 = (t - 0.042).coerceAtLeast(0.0)
                    val click2 = if (t >= 0.042) {
                        exp(-t2 * 110.0) * (0.55 * sin(2.0 * PI * (baseFreq * 0.72) * t2) + 0.45 * (Random.nextDouble() * 2.0 - 1.0))
                    } else 0.0
                    val sample = ((click1 + click2) * 0.9).coerceIn(-1.0, 1.0)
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
