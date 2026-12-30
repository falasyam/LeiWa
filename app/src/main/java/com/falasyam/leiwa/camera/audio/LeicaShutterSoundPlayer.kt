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
 * using AudioTrack with dynamic curtain timing that responds to the active shutter speed.
 */
object LeicaShutterSoundPlayer {
    fun play(
        type: LeicaShutterSoundType,
        shutterSpeedDenominator: Int = 250,
        longExposureSeconds: Float = 0f
    ) {
        if (type == LeicaShutterSoundType.STANDARD) return
        thread(name = "LeicaShutterSound") {
            try {
                val sampleRate = 44100
                // Compute realistic curtain gap from shutter speed (1/1000s tight snick .. 1s+ escapement whir)
                val rawExposureSec = when {
                    longExposureSeconds > 0f -> longExposureSeconds.toDouble()
                    shutterSpeedDenominator > 0 -> 1.0 / shutterSpeedDenominator.toDouble()
                    else -> 0.004
                }
                val curtainGapSec = when {
                    rawExposureSec <= 0.002 -> 0.011
                    rawExposureSec <= 0.004 -> 0.016
                    rawExposureSec <= 0.008 -> 0.022
                    rawExposureSec <= 0.017 -> 0.032
                    rawExposureSec <= 0.034 -> 0.046
                    else -> rawExposureSec.coerceIn(0.050, 0.900)
                }
                val tailMs = when (type) {
                    LeicaShutterSoundType.M3_CLOTH -> 72
                    LeicaShutterSoundType.M6_CLASSIC -> 58
                    LeicaShutterSoundType.M11_BRASS -> 48
                    else -> 40
                }
                val durationMs = ((curtainGapSec * 1000.0).toInt() + tailMs).coerceIn(65, 1050)
                val numSamples = (sampleRate * durationMs) / 1000
                val pcm = ShortArray(numSamples)

                val baseFreq = when (type) {
                    LeicaShutterSoundType.M3_CLOTH -> 190.0
                    LeicaShutterSoundType.M6_CLASSIC -> 260.0
                    LeicaShutterSoundType.M11_BRASS -> 340.0
                    else -> 240.0
                }
                val hasEscapement = curtainGapSec >= 0.045

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    // Curtain 1 release transient + damped body resonance
                    val click1 = exp(-t * 155.0) * (
                        0.50 * sin(2.0 * PI * baseFreq * t) +
                        0.28 * sin(2.0 * PI * (baseFreq * 2.15) * t) +
                        0.22 * (Random.nextDouble() * 2.0 - 1.0)
                    )
                    // Cloth / shutter travel rustle or mechanical escapement gear ticks for slow speeds
                    val travel = if (t in 0.008..(curtainGapSec - 0.004)) {
                        if (hasEscapement) {
                            val phase = ((t - 0.008) / 0.014) % 1.0
                            val tickEnv = exp(-phase * 22.0)
                            tickEnv * 0.055 * (
                                0.55 * sin(2.0 * PI * (baseFreq * 4.2) * t) +
                                0.45 * (Random.nextDouble() * 2.0 - 1.0)
                            )
                        } else {
                            val mid = curtainGapSec * 0.5
                            val travelEnv = exp(-((t - mid) * 70.0) * ((t - mid) * 70.0))
                            travelEnv * 0.08 * (Random.nextDouble() * 2.0 - 1.0)
                        }
                    } else 0.0
                    // Curtain 2 dampened closing thump + brass body ring
                    val t2 = (t - curtainGapSec).coerceAtLeast(0.0)
                    val click2 = if (t >= curtainGapSec) {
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
