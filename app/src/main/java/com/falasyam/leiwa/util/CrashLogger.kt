package com.falasyam.leiwa.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local crash logger that writes uncaught exceptions (Camera2/OpenGL/Audio)
 * into app-specific logs AND public internal storage (Documents/LeiWa/logs)
 * so crash logs are easily accessible in File Manager.
 */
object CrashLogger {
    fun install(context: Context) {
        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashLog(appContext, thread.name, throwable)
            } catch (_: Exception) {
                // Ignore logging errors during crash
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrashLog(context: Context, threadName: String, throwable: Throwable) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "leiwa_crash_${timestamp}.txt"

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val versionInfo = try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
            "${pkgInfo.versionName} ($code)"
        } catch (_: Exception) {
            "unknown"
        }

        val content = buildString {
            appendLine("=== LeiWa Crash Report ===")
            appendLine("Time: $timestamp")
            appendLine("App: $versionInfo")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine("Message: ${throwable.message}")
            appendLine()
            appendLine(sw.toString())
        }

        // 1. Save to app-specific external files dir (used by AboutScreen crash log viewer)
        try {
            val dir = File(context.getExternalFilesDir(null), "logs")
            if (!dir.exists()) dir.mkdirs()
            File(dir, fileName).writeText(content)
        } catch (_: Exception) {
        }

        // 2. Save to public internal storage: Documents/LeiWa/logs/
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
        } catch (_: Exception) {
        }
    }
}
