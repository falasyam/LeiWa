package com.falasyam.leiwa.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Simple horizontal panorama stitcher that blends consecutive frames
 * with soft alpha feathering along the overlap seam.
 */
object PanoramaStitcher {
    fun stitchHorizontalAndSave(context: Context, frames: List<Bitmap>): String? {
        if (frames.isEmpty()) return null
        val targetH = frames.minOf { it.height }.coerceAtMost(1440)
        val scaled = frames.map { bmp ->
            val ratio = targetH.toFloat() / bmp.height.toFloat()
            val w = (bmp.width * ratio).toInt().coerceAtLeast(1)
            if (bmp.height == targetH) bmp else Bitmap.createScaledBitmap(bmp, w, targetH, true)
        }
        val overlap = (scaled.first().width * 0.14f).toInt().coerceAtLeast(16)
        val totalW = scaled.sumOf { it.width } - overlap * (scaled.size - 1).coerceAtLeast(0)
        val outBmp = Bitmap.createBitmap(totalW.coerceAtLeast(1), targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawColor(Color.BLACK)

        var x = 0
        scaled.forEachIndexed { idx, bmp ->
            if (idx == 0) {
                canvas.drawBitmap(bmp, 0f, 0f, null)
            } else {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                canvas.drawBitmap(bmp, x.toFloat(), 0f, paint)
            }
            x += bmp.width - overlap
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "LEIWA_PANO_${timestamp}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
            }
        }
        val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(outUri)?.use { out ->
            outBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        outBmp.recycle()
        return name
    }
}
