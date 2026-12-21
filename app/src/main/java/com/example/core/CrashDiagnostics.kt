package com.example.core

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

data class DiagnosticEvent(
    val timestampMs: Long,
    val tag: String,
    val message: String,
) {
    fun formatted(): String {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestampMs))
        return "[$t] $tag: $message"
    }
}

data class ExitReasonSummary(
    val timestampMs: Long,
    val reasonLabel: String,
    val description: String?,
)

/**
 * Privacy-safe, 100% local diagnostic ring buffer and API 30+ ApplicationExitInfo reader.
 * Never transmits logs over the network and never writes personal media metadata.
 */
object CrashDiagnostics {
    private const val MAX_EVENTS = 40
    private val events = CopyOnWriteArrayList<DiagnosticEvent>()

    fun record(tag: String, message: String) {
        events.add(DiagnosticEvent(System.currentTimeMillis(), tag, message.take(240)))
        while (events.size > MAX_EVENTS) {
            events.removeAt(0)
        }
    }

    fun recordThrowable(tag: String, throwable: Throwable) {
        val kind = throwable::class.java.simpleName.ifBlank { "Error" }
        val msg = throwable.localizedMessage ?: throwable.message ?: "no detail"
        record(tag, "$kind — $msg")
    }

    fun recentEvents(): List<DiagnosticEvent> = events.toList().asReversed()

    fun recentExitReasons(context: Context, maxResults: Int = 5): List<ExitReasonSummary> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return emptyList()
            am.getHistoricalProcessExitReasons(context.packageName, 0, maxResults)
                .map { info ->
                    ExitReasonSummary(
                        timestampMs = info.timestamp,
                        reasonLabel = exitReasonLabel(info.reason),
                        description = info.description?.take(120),
                    )
                }
        }.getOrDefault(emptyList())
    }

    private fun exitReasonLabel(reason: Int): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "UNKNOWN"
        return when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (LMK)"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_CLOSED"
            ApplicationExitInfo.REASON_EXIT_SELF -> "SELF_EXIT"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
            else -> "SYSTEM_$reason"
        }
    }
}
