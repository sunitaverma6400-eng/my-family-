package com.stark.family

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M20: if the app crashes, the top of the error is written to a file on THIS phone (time, error type, short message,
 * first stack lines) and shown in the Security Center. It is never sent anywhere and holds no chat text on purpose
 * (the message is cut to 200 characters). The normal Android crash behaviour then continues.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    @Volatile private var installed = false

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val sb = StringBuilder()
                sb.append(SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.US).format(Date())).append(" · ").append(thread.name).append('\n')
                sb.append(e.javaClass.name).append(": ").append((e.message ?: "").take(200)).append('\n')
                e.stackTrace.take(12).forEach { sb.append("  at ").append(it.toString()).append('\n') }
                e.cause?.let { sb.append("कारण: ").append(it.javaClass.name).append('\n') }
                File(app.filesDir, FILE).writeText(sb.toString())
            } catch (_: Throwable) { }
            previous?.uncaughtException(thread, e)
        }
    }

    fun last(ctx: Context): String? = try {
        File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    fun clear(ctx: Context) {
        try { File(ctx.filesDir, FILE).delete() } catch (_: Exception) { }
    }
}
