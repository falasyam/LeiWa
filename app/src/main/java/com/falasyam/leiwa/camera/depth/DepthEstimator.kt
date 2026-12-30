package com.falasyam.leiwa.camera.depth

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

data class DepthMap(
    val width: Int,
    val height: Int,
    val data: FloatArray // normalized 0.0 (far) .. 1.0 (near)
)

/**
 * On-device MiDaS v2.1 Small monocular depth estimator powered by TensorFlow Lite.
 * Loads `midas_small_256_fp16.tflite` from assets or filesDir/models/ with safe fallback.
 */
class DepthEstimator(private val context: Context) {
    private var interpreter: Interpreter? = null
    private var inputHeight: Int = 256
    private var inputWidth: Int = 256
    private var isNchw: Boolean = false
    private var outputHeight: Int = 256
    private var outputWidth: Int = 256
    private var initAttempted: Boolean = false

    val isAvailable: Boolean
        get() {
            ensureInitialized()
            return interpreter != null
        }

    @Synchronized
    private fun ensureInitialized() {
        if (initAttempted) return
        initAttempted = true
        try {
            val modelBuffer = loadModelBuffer() ?: run {
                Log.i(TAG, "MiDaS model not found; depth fallback enabled.")
                return
            }
            val options = Interpreter.Options().apply {
                setNumThreads(4)
            }
            val interp = Interpreter(modelBuffer, options)
            val inShape = interp.getInputTensor(0).shape() // [1, H, W, 3] or [1, 3, H, W]
            if (inShape.size == 4) {
                if (inShape[1] == 3) {
                    isNchw = true
                    inputHeight = inShape[2]
                    inputWidth = inShape[3]
                } else {
                    isNchw = false
                    inputHeight = inShape[1]
                    inputWidth = inShape[2]
                }
            }
            val outShape = interp.getOutputTensor(0).shape()
            when (outShape.size) {
                4 -> {
                    if (outShape[3] == 1) {
                        outputHeight = outShape[1]
                        outputWidth = outShape[2]
                    } else {
                        outputHeight = outShape[2]
                        outputWidth = outShape[3]
                    }
                }
                3 -> {
                    outputHeight = outShape[1]
                    outputWidth = outShape[2]
                }
            }
            interpreter = interp
            Log.i(TAG, "MiDaS initialized: in=${inputWidth}x${inputHeight} nchw=$isNchw out=${outputWidth}x${outputHeight}")
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to initialize MiDaS TFLite model", e)
            interpreter = null
        }
    }

    private fun loadModelBuffer(): MappedByteBuffer? {
        val localFile = File(context.filesDir, "models/$MODEL_FILE_NAME")
        if (localFile.exists() && localFile.length() > 1024 * 1024) {
            FileInputStream(localFile).use { fis ->
                val ch = fis.channel
                return ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size())
            }
        }
        return try {
            context.assets.openFd(MODEL_FILE_NAME).use { afd ->
                FileInputStream(afd.fileDescriptor).use { fis ->
                    val ch = fis.channel
                    ch.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun estimateDepth(source: Bitmap): DepthMap? {
        ensureInitialized()
        val interp = interpreter ?: return null
        return try {
            val scaled = Bitmap.createScaledBitmap(source, inputWidth, inputHeight, true)
            val pixels = IntArray(inputWidth * inputHeight)
            scaled.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
            if (scaled !== source) scaled.recycle()

            val inputBuffer = ByteBuffer.allocateDirect(4 * inputWidth * inputHeight * 3).apply {
                order(ByteOrder.nativeOrder())
            }
            val meanR = 0.485f
            val meanG = 0.456f
            val meanB = 0.406f
            val stdR = 0.229f
            val stdG = 0.224f
            val stdB = 0.225f

            if (isNchw) {
                for (i in pixels.indices) {
                    val r = ((pixels[i] shr 16) and 0xFF) / 255f
                    inputBuffer.putFloat((r - meanR) / stdR)
                }
                for (i in pixels.indices) {
                    val g = ((pixels[i] shr 8) and 0xFF) / 255f
                    inputBuffer.putFloat((g - meanG) / stdG)
                }
                for (i in pixels.indices) {
                    val b = (pixels[i] and 0xFF) / 255f
                    inputBuffer.putFloat((b - meanB) / stdB)
                }
            } else {
                for (i in pixels.indices) {
                    val p = pixels[i]
                    val r = ((p shr 16) and 0xFF) / 255f
                    val g = ((p shr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    inputBuffer.putFloat((r - meanR) / stdR)
                    inputBuffer.putFloat((g - meanG) / stdG)
                    inputBuffer.putFloat((b - meanB) / stdB)
                }
            }
            inputBuffer.rewind()

            val outCount = outputWidth * outputHeight
            val outBuffer = ByteBuffer.allocateDirect(4 * outCount).apply {
                order(ByteOrder.nativeOrder())
            }
            synchronized(this) {
                interp.run(inputBuffer, outBuffer)
            }
            outBuffer.rewind()

            val raw = FloatArray(outCount)
            var minVal = Float.POSITIVE_INFINITY
            var maxVal = Float.NEGATIVE_INFINITY
            for (i in 0 until outCount) {
                val v = outBuffer.float
                raw[i] = v
                if (v.isFinite()) {
                    if (v < minVal) minVal = v
                    if (v > maxVal) maxVal = v
                }
            }
            val span = (maxVal - minVal).coerceAtLeast(1e-5f)
            val norm = FloatArray(outCount) { i ->
                val v = if (raw[i].isFinite()) raw[i] else minVal
                ((v - minVal) / span).coerceIn(0f, 1f)
            }
            DepthMap(outputWidth, outputHeight, norm)
        } catch (e: Throwable) {
            Log.w(TAG, "Depth inference failed", e)
            null
        }
    }

    fun close() {
        try {
            interpreter?.close()
        } catch (_: Exception) {}
        interpreter = null
    }

    companion object {
        private const val TAG = "DepthEstimator"
        const val MODEL_FILE_NAME = "midas_small_256_fp16.tflite"
    }
}
