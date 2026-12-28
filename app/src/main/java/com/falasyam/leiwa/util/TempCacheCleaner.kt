package com.falasyam.leiwa.util

import android.content.Context
import java.io.File

/**
 * Deletes temporary recorded video/audio files, cache entries, and old crash logs.
 */
object TempCacheCleaner {
    data class CleanupResult(val filesDeleted: Int, val bytesFreed: Long)

    fun cleanAll(context: Context): CleanupResult {
        var count = 0
        var bytes = 0L

        fun purgeDir(dir: File?) {
            if (dir == null || !dir.exists()) return
            dir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    bytes += f.length()
                    if (f.delete()) count++
                }
            }
        }

        purgeDir(context.cacheDir)
        purgeDir(context.externalCacheDir)
        purgeDir(File(context.getExternalFilesDir(null), "logs"))
        return CleanupResult(count, bytes)
    }
}
