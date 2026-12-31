package com.falasyam.leiwa.camera.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Records audio via AudioRecord, applies real digital PCM gain (0.5x - 2.0x),
 * encodes to AAC with MediaCodec, and writes to an M4A/MP4 file via MediaMuxer.
 */
class AudioGainRecorder(
    private val outputFile: File,
    private val useExternalMic: Boolean,
    private val gainFactor: Float,
    private val onLevelChanged: (Float) -> Unit = {}
) {
    private val sampleRate = 48000
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    @Volatile private var isRecording = false
    @Volatile var currentLevel: Float = 0f
        private set
    private var workerThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRecording) return
        isRecording = true

        val stereoMin = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_STEREO, audioFormat)
        val useStereo = stereoMin > 0
        val channelConfig = if (useStereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val channelCount = if (useStereo) 2 else 1
        val minBufSize = (if (useStereo) stereoMin else AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat))
            .coerceAtLeast(4096)
        val audioSource = if (useExternalMic) {
            MediaRecorder.AudioSource.CAMCORDER
        } else {
            MediaRecorder.AudioSource.MIC
        }

        val recorder = AudioRecord(audioSource, sampleRate, channelConfig, audioFormat, minBufSize * 2)
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, sampleRate, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBufSize * 2)
        }

        val codec = MediaCodec.createEncoderByType(mime).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        recorder.startRecording()

        workerThread = thread(name = "LeiWaAudioGainThread") {
            val pcmBuffer = ByteArray(minBufSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var presentationTimeUs = 0L

            try {
                while (isRecording) {
                    val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read > 0) {
                        val gained = applyPcmGainAndMeasureLevel(pcmBuffer, read, gainFactor)
                        currentLevel = gained
                        onLevelChanged(gained)

                        val inIndex = codec.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val inBuf = codec.getInputBuffer(inIndex)
                            inBuf?.clear()
                            inBuf?.put(pcmBuffer, 0, read)
                            codec.queueInputBuffer(inIndex, 0, read, presentationTimeUs, 0)
                            val frameBytes = (channelCount * 2L).coerceAtLeast(2L)
                            presentationTimeUs += (read / frameBytes) * 1_000_000L / sampleRate
                        }
                    }

                    var outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                    while (outIndex >= 0) {
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted) {
                            val outBuf = codec.getOutputBuffer(outIndex)
                            if (outBuf != null) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                    }
                    if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
            } finally {
                try { recorder.stop() } catch (_: Exception) {}
                recorder.release()
                try { codec.stop() } catch (_: Exception) {}
                codec.release()
                if (muxerStarted) {
                    try { muxer.stop() } catch (_: Exception) {}
                }
                muxer.release()
            }
        }
    }

    fun stop() {
        isRecording = false
        workerThread?.join(1500)
        workerThread = null
    }

    private fun applyPcmGainAndMeasureLevel(bytes: ByteArray, length: Int, gain: Float): Float {
        val sampleCount = length / 2
        val bb = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0f
        for (i in 0 until sampleCount) {
            val raw = bb.getShort(i * 2).toInt()
            val scaled = (raw * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            bb.putShort(i * 2, scaled.toShort())
            val norm = abs(scaled) / 32767f
            if (norm > peak) peak = norm
        }
        return peak.coerceIn(0f, 1f)
    }
}
