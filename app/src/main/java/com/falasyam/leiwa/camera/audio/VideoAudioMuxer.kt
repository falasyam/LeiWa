package com.falasyam.leiwa.camera.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Muxes a silent MP4 video file with an AAC audio file recorded by AudioGainRecorder
 * so digital Audio Gain (0.5x - 2.0x) is baked into the final MP4 output.
 */
object VideoAudioMuxer {
    fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        orientationHint: Int = 0
    ): Boolean {
        return try {
            val videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            val audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
            val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (orientationHint != 0) {
                muxer.setOrientationHint(orientationHint)
            }

            val videoTrackIdx = findTrack(videoExtractor, "video/")
            val audioTrackIdx = findTrack(audioExtractor, "audio/")
            if (videoTrackIdx < 0) return false

            videoExtractor.selectTrack(videoTrackIdx)
            val muxVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(videoTrackIdx))

            var muxAudioTrack = -1
            if (audioTrackIdx >= 0) {
                audioExtractor.selectTrack(audioTrackIdx)
                muxAudioTrack = muxer.addTrack(audioExtractor.getTrackFormat(audioTrackIdx))
            }

            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            // Copy video samples
            while (true) {
                val size = videoExtractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = videoExtractor.sampleFlags
                muxer.writeSampleData(muxVideoTrack, buffer, info)
                videoExtractor.advance()
            }

            // Copy gained audio samples
            if (muxAudioTrack >= 0) {
                while (true) {
                    val size = audioExtractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = audioExtractor.sampleTime
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(muxAudioTrack, buffer, info)
                    audioExtractor.advance()
                }
            }

            muxer.stop()
            muxer.release()
            videoExtractor.release()
            audioExtractor.release()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }
}
