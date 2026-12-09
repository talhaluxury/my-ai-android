package com.myai.app

import android.content.Context
import com.myai.core.common.safeSummary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only crash capture. When the app dies from an uncaught exception, a short report (class names
 * and stack frames, never exception messages or chat text) is written to app-private storage. On the next
 * launch the user is offered the report and can copy or dismiss it. Nothing is sent anywhere.
 */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_CHARS = 6_000

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val report = "MY AI crash report\n$stamp\nthread: ${thread.name}\n\n${error.safeSummary()}"
                file(app).writeText(report.take(MAX_CHARS))
            } catch (_: Throwable) {
                // Never let reporting hide the original crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report from the last crash, or null if there is none. */
    fun read(context: Context): String? = try {
        file(context).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (_: Exception) {
        }
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)
}
