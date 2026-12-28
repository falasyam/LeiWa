package com.falasyam.leiwa.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/**
 * Combines multiple selected photos into a single analog-style 35mm contact sheet
 * with frame numbers, dark film base, and LeiWa branding.
 */
object ContactSheetGenerator {
    fun generateAndSave(context: Context, uris: List<Uri>): String? {
        if (uris.isEmpty()) return null
        val cols = if (uris.size <= 2) uris.size else 3
        val rows = ceil(uris.size / cols.toDouble()).toInt()
        val cellW = 540
        val cellH = 380
        val pad = 32
        val headerH = 110
        val totalW = cols * cellW + (cols + 1) * pad
        val totalH = headerH + rows * (cellH + 46) + (rows + 1) * pad

        val sheet = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(14, 14, 14))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(228, 168, 52)
            textSize = 22f
            typeface = Typeface.MONOSPACE
        }
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        canvas.drawText("LEIWA CONTACT SHEET", pad.toFloat(), 58f, titlePaint)
        canvas.drawText("${uris.size} FRAMES  •  $dateStr", pad.toFloat(), 92f, subPaint)

        val borderPaint = Paint().apply {
            color = Color.rgb(45, 45, 45)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(228, 168, 52)
            textSize = 20f
            typeface = Typeface.MONOSPACE
        }

        uris.forEachIndexed { idx, uri ->
            val r = idx / cols
            val c = idx % cols
            val x = pad + c * (cellW + pad)
            val y = headerH + pad + r * (cellH + 46 + pad)

            val bmp = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } catch (_: Exception) { null }

            if (bmp != null) {
                val dest = Rect(x, y, x + cellW, y + cellH)
                canvas.drawBitmap(bmp, null, dest, null)
                canvas.drawRect(dest, borderPaint)
                bmp.recycle()
            } else {
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + cellW).toFloat(), (y + cellH).toFloat(), borderPaint)
            }
            canvas.drawText(String.format(Locale.US, "%02dA", idx + 1), x.toFloat(), (y + cellH + 28).toFloat(), numPaint)
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "LEIWA_CONTACT_${timestamp}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
            }
        }
        val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(outUri)?.use { out ->
            sheet.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        sheet.recycle()
        return name
    }
}
