package com.falasyam.leiwa.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.floor

data class CubeLut(
    val size: Int,
    val data: FloatArray // size * size * size * 3 (RGB)
) {
    fun lookup(r: Float, g: Float, b: Float): Int {
        val maxIdx = (size - 1).toFloat()
        val rf = (r.coerceIn(0f, 1f) * maxIdx)
        val gf = (g.coerceIn(0f, 1f) * maxIdx)
        val bf = (b.coerceIn(0f, 1f) * maxIdx)

        val ri = floor(rf).toInt().coerceIn(0, size - 1)
        val gi = floor(gf).toInt().coerceIn(0, size - 1)
        val bi = floor(bf).toInt().coerceIn(0, size - 1)

        val idx = (bi * size * size + gi * size + ri) * 3
        val outR = (data[idx] * 255f).toInt().coerceIn(0, 255)
        val outG = (data[idx + 1] * 255f).toInt().coerceIn(0, 255)
        val outB = (data[idx + 2] * 255f).toInt().coerceIn(0, 255)
        return Color.rgb(outR, outG, outB)
    }

    /**
     * Packs this 3D LUT into a GLES 2.0 compatible 2D horizontal strip atlas
     * of dimensions (size * size) x size so fragment shaders can sample it with
     * blue-slice linear interpolation.
     */
    fun to2DAtlasBitmap(): Bitmap {
        val w = size * size
        val h = size
        val pixels = IntArray(w * h)
        for (b in 0 until size) {
            for (g in 0 until size) {
                for (r in 0 until size) {
                    val idx = (b * size * size + g * size + r) * 3
                    val outR = (data[idx].coerceIn(0f, 1f) * 255f).toInt()
                    val outG = (data[idx + 1].coerceIn(0f, 1f) * 255f).toInt()
                    val outB = (data[idx + 2].coerceIn(0f, 1f) * 255f).toInt()
                    pixels[g * w + b * size + r] = Color.rgb(outR, outG, outB)
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}

object CubeLutParser {
    fun parseFromUri(context: Context, uriString: String): CubeLut? {
        return try {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val reader = BufferedReader(InputStreamReader(stream))
                var size = 0
                val values = mutableListOf<Float>()
                reader.forEachLine { rawLine ->
                    val line = rawLine.trim()
                    if (line.isEmpty() || line.startsWith("#") || line.startsWith("TITLE") || line.startsWith("DOMAIN_")) {
                        return@forEachLine
                    }
                    if (line.startsWith("LUT_3D_SIZE")) {
                        size = line.split(Regex("\\s+")).lastOrNull()?.toIntOrNull() ?: 0
                        return@forEachLine
                    }
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null) {
                            values.add(r)
                            values.add(g)
                            values.add(b)
                        }
                    }
                }
                if (size > 1 && values.size >= size * size * size * 3) {
                    CubeLut(size, values.toFloatArray())
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun applyLutToBitmap(source: Bitmap, lut: CubeLut): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            pixels[i] = lut.lookup(r, g, b)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
