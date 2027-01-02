package com.meowmelody.music.core

import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import com.meowmelody.music.BuildConfig
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-overhead timing hooks for important, non-frame-critical application work.
 *
 * Synchronous sections use thread-local Trace sections. Suspend operations use async
 * Trace sections on Android 10+ so a coroutine may safely resume on another dispatcher.
 * Debug builds also emit elapsed wall-time to Logcat under the MeowPerformance tag.
 */
object PerformanceTiming {
    private const val TAG = "MeowPerformance"
    private const val MAX_TRACE_NAME_LENGTH = 127
    private val nextCookie = AtomicInteger(1)

    class Token internal constructor(
        internal val name: String,
        internal val startedAtNanos: Long,
        internal val cookie: Int,
        internal val traceKind: TraceKind
    )

    internal enum class TraceKind {
        NONE,
        SYNC,
        ASYNC
    }

    fun start(name: String): Token {
        val safeName = name.take(MAX_TRACE_NAME_LENGTH)
        Trace.beginSection(safeName)
        return Token(
            name = safeName,
            startedAtNanos = SystemClock.elapsedRealtimeNanos(),
            cookie = 0,
            traceKind = TraceKind.SYNC
        )
    }

    fun startAsync(name: String): Token {
        val safeName = name.take(MAX_TRACE_NAME_LENGTH)
        val cookie = nextCookie.getAndIncrement()
        val tracingEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
        if (tracingEnabled) {
            Trace.beginAsyncSection(safeName, cookie)
        }
        return Token(
            name = safeName,
            startedAtNanos = SystemClock.elapsedRealtimeNanos(),
            cookie = cookie,
            traceKind = if (tracingEnabled) TraceKind.ASYNC else TraceKind.NONE
        )
    }

    fun finish(token: Token, outcome: String = "ok") {
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - token.startedAtNanos)
            .coerceAtLeast(0L) / 1_000_000.0
        when (token.traceKind) {
            TraceKind.SYNC -> Trace.endSection()
            TraceKind.ASYNC -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Trace.endAsyncSection(token.name, token.cookie)
                }
            }
            TraceKind.NONE -> Unit
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, String.format(Locale.US, "%s %.2fms [%s]", token.name, elapsedMs, outcome))
        }
    }

    inline fun <T> measure(name: String, block: () -> T): T {
        val token = start(name)
        var outcome = "ok"
        return try {
            block()
        } catch (error: Throwable) {
            outcome = if (error is kotlinx.coroutines.CancellationException) "cancelled" else "failed"
            throw error
        } finally {
            finish(token, outcome)
        }
    }

    suspend inline fun <T> measureSuspend(
        name: String,
        crossinline block: suspend () -> T
    ): T {
        val token = startAsync(name)
        var outcome = "ok"
        return try {
            block()
        } catch (error: Throwable) {
            outcome = if (error is kotlinx.coroutines.CancellationException) "cancelled" else "failed"
            throw error
        } finally {
            finish(token, outcome)
        }
    }
}
