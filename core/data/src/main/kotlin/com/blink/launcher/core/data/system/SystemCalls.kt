package com.blink.launcher.core.data.system

import kotlin.coroutines.cancellation.CancellationException

/**
 * Every call into an Android system service (LauncherApps, AppWidgetManager, UsageStatsManager,
 * the contacts provider…) crosses into another process and can fail at any moment: the service
 * restarts, the Binder buffer overflows on a big reply (DeadObjectException, BadParcelableException),
 * a profile disappears (SecurityException, IllegalArgumentException). A launcher must not die for
 * that, so such calls go through here and fall back to [fallback].
 *
 * Unlike runCatching, coroutine cancellation still propagates, so cancelled work stops.
 * The SystemCallGuardTest fails the build when a risky system API is called without a guard.
 */
inline fun <T> systemCall(
    fallback: T,
    block: () -> T,
): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        onSystemCallFailed?.invoke(e)
        fallback
    }

/** Observes swallowed failures (the app logs them; tests count them). */
@Volatile
var onSystemCallFailed: ((Exception) -> Unit)? = null
