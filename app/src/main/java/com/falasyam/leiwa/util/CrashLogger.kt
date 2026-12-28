package com.falasyam.leiwa.util

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local crash logger that writes uncaught exceptions (Camera2/OpenGL/Audio)
 * into DCIM/LeicaCam/logs/leiwa_crash_YYYYMMDD_HHmmss.txt for easy debugging.
 */
object CrashLogger {
    fun install(context: Context) {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashLog(context, thread.name, throwable)
            } catch (_: Exception) {
                // Ignore logging errors during crash
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrashLog(context: Context, threadName: String, throwable: Throwable) {
        val dir = File(context.getExternalFilesDir(null), "logs")
        if (!dir.exists()) dir.mkdirs()
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "leiwa_crash_${timestamp}.txt")

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val content = buildString {
            appendLine("=== LeiWa Crash Report ===")
            appendLine("Time: $timestamp")
            appendLine("Thread: $threadName")
            appendLine("Message: ${throwable.message}")
            appendLine()
            appendLine(sw.toString())
        }
        file.writeText(content)
    }
}
