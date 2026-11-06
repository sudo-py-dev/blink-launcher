package com.blink.launcher.core.data

import com.blink.launcher.core.data.system.onSystemCallFailed
import com.blink.launcher.core.data.system.systemCall
import org.junit.After
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class SystemCallsTest {
    @After fun reset() {
        onSystemCallFailed = null
    }

    @Test fun returnsSuccessfulResult() {
        assertEquals(42, systemCall(0) { 42 })
    }

    @Test fun reportsServiceFailureAndReturnsFallback() {
        val failure = SecurityException("profile removed")
        var reported: Exception? = null
        onSystemCallFailed = { reported = it }
        assertEquals(7, systemCall(7) { throw failure })
        assertSame(failure, reported)
    }

    @Test fun cancellationPropagatesWithoutReporting() {
        val cancellation = CancellationException("cancelled")
        var reports = 0
        onSystemCallFailed = { reports++ }
        assertSame(cancellation, assertFailsWith<CancellationException> { systemCall(0) { throw cancellation } })
        assertEquals(0, reports)
    }

    @Test fun fatalErrorsPropagate() {
        assertFailsWith<AssertionError> { systemCall(0) { throw AssertionError("fatal") } }
    }
}
