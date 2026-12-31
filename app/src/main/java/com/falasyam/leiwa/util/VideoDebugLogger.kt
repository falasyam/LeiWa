package com.falasyam.leiwa.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostic logger for the EGL14 + MediaCodec video recording pipeline.
 * Saves per-session trace logs to Documents/LeiWa/logs/ so issues on real devices
 * (e.g. Pixel 6a / Mali GPU) can be inspected directly in File Manager.
 */
class VideoDebugLogger(private val context: Context) {
    private val lines = mutableListOf<String>()
    private val startTimeStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    init {
        log("=== LeiWa Video Recording Diagnostic Log ===")
        log("Session: $startTimeStr | Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    }

    @Synchronized
    fun log(msg: String) {
        val ts = timeFmt.format(Date())
        val line = "[$ts] $msg"
        lines.add(line)
        Log.d("LeiWaVideo", msg)
    }

    @Synchronized
    fun error(msg: String, t: Throwable? = null) {
        val detail = if (t != null) "$msg | ${t.javaClass.simpleName}: ${t.message}" else msg
        log("ERROR: $detail")
        if (t != null) Log.e("LeiWaVideo", msg, t)
    }

    @Synchronized
    fun flushToDisk() {
        val content = lines.joinToString("\n") + "\n"
        val fileName = "leiwa_video_${startTimeStr}.txt"

        // 1. App-specific external logs dir
        try {
            val dir = File(context.getExternalFilesDir(null), "logs")
            if (!dir.exists()) dir.mkdirs()
            File(dir, fileName).writeText(content)
        } catch (_: Exception) {}

        // 2. Public Documents/LeiWa/logs/
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/LeiWa/logs")
                }
                val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val publicDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                    "LeiWa/logs"
                )
                if (!publicDir.exists()) publicDir.mkdirs()
                File(publicDir, fileName).writeText(content)
            }
        } catch (_: Exception) {}
    }
}
