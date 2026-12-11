package com.blink.launcher.core.data.flow

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs [block] one at a time, never queueing more than one run: requests made while a run is
 * already waiting join it. A request made while [block] is running queues exactly one more run,
 * so a change that arrives mid-run is still picked up.
 */
class Coalescer(
    private val scope: CoroutineScope,
    private val block: suspend () -> Unit,
) {
    private val waiting = AtomicBoolean(false)
    private val mutex = Mutex()

    fun request() {
        if (!waiting.compareAndSet(false, true)) return
        scope.launch {
            mutex.withLock {
                waiting.set(false)
                block()
            }
        }
    }
}
