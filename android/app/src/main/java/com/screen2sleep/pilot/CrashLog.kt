package com.screen2sleep.pilot

import android.content.Context
import com.screen2sleep.BuildConfig
import java.io.File

/**
 * Crashes kept on the phone only, so the pilot team can see them in the export without anything being sent.
 * Only the exception types and code lines are kept: never the message, which could name an app or hold other
 * personal text, and never a date. The file is capped; the oldest crashes go first.
 */
object CrashLog {
    private const val FILE = "crashes.txt"
    private const val SEPARATOR = "\n----\n"
    private const val MAX_CRASHES = 20
    private const val MAX_FRAMES = 25

    /** Records uncaught exceptions, then lets Android handle them as before. */
    fun install(context: Context) {
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { record(file, e) }
            previous?.uncaughtException(thread, e)
        }
    }

    fun read(context: Context): List<String> {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return emptyList()
        return file.readText().split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }

    /** Exception types and stack frames only, causes included; no messages. */
    fun describe(e: Throwable): String =
        buildString {
            append("version ").append(BuildConfig.VERSION_NAME)
            var t: Throwable? = e
            var depth = 0
            while (t != null && depth < 5) {
                append(if (depth == 0) "\n" else "\ncaused by ").append(t.javaClass.name)
                t.stackTrace.take(MAX_FRAMES).forEach { append("\n  at ").append(it.toString()) }
                t = t.cause.takeIf { it !== t }
                depth++
            }
        }

    private fun record(
        file: File,
        e: Throwable,
    ) {
        val old = if (file.exists()) file.readText().split(SEPARATOR).filter { it.isNotBlank() } else emptyList()
        file.writeText((old + describe(e)).takeLast(MAX_CRASHES).joinToString(SEPARATOR))
    }
}
