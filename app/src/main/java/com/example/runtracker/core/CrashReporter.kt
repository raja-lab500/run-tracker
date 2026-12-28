package com.example.runtracker.core

import android.app.Application
import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the first uncaught crash to a file in app-private storage so the next launch can show it.
 * Installed first thing in Application.onCreate. The reporter never hides the original crash.
 */
object CrashReporter {
    private const val FILE_NAME = "last-crash.txt"
    private const val TAG = "RunTracker"

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                Log.e(TAG, "Uncaught exception on ${thread.name}", error)
                File(app.filesDir, FILE_NAME).writeText(buildReport(thread.name, error))
            } catch (ignored: Throwable) {
                // Saving the report must never block the original crash from reaching the system.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The saved report from the last crash, or null when there is none. */
    fun pending(context: Context): String? = try {
        File(context.filesDir, FILE_NAME).takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
    } catch (ignored: Throwable) {
        null
    }

    fun clear(context: Context) {
        try {
            File(context.filesDir, FILE_NAME).delete()
        } catch (ignored: Throwable) {
            // Nothing else to do; the report will show once more at worst.
        }
    }

    private fun buildReport(threadName: String, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val mapCheck = MapDiagnostics.current()?.let { "\n\nMap check\n$it" } ?: ""
        return "Run Tracker crash report\nTime: $stamp\nThread: $threadName\n\n$trace$mapCheck"
    }
}
