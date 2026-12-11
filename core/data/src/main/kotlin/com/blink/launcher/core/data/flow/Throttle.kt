package com.blink.launcher.core.data.flow

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform

/**
 * Passes the first value at once, then at most one value per [periodMs]: whatever arrived
 * meanwhile collapses into the latest one, which is delivered when the period ends. Unlike a
 * debounce, a steady stream of changes still gets through.
 */
fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> =
    conflate().transform {
        emit(it)
        delay(periodMs)
    }
