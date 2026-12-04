package com.earlln.piano.util

import android.content.Context
import android.os.Build
import com.earlln.piano.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash's details so the next launch can show them.
 *
 * Without this a crash on the phone only says the app stopped; with it the user can copy
 * what went wrong and send it on, and the cause is found from the report rather than guessed.
 */
object CrashLog {

    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA).format(Date())
                File(appContext.filesDir, FILE).writeText(
                    "EarllnPiano ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}\n" +
                        "$time · ${thread.name}\n\n" + trace.take(12_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report from the last crash, if there was one since it was last dismissed. */
    fun last(context: Context): String? =
        File(context.filesDir, FILE).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}
