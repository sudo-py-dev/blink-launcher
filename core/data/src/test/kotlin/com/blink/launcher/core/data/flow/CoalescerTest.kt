package com.blink.launcher.core.data.flow

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class CoalescerTest {
    @Test fun requestsWhileOneWaitsBecomeOneRun() =
        runTest {
            var runs = 0
            val work = Coalescer(this) { runs++ }
            repeat(5) { work.request() }
            advanceUntilIdle()
            assertEquals(1, runs)
        }

    @Test fun aRequestDuringARunQueuesExactlyOneMore() =
        runTest {
            var runs = 0
            val work =
                Coalescer(this) {
                    runs++
                    delay(1_000)
                }
            work.request()
            runCurrent()
            assertEquals(1, runs)
            // Quick home visits while the first run works: one more run, not three.
            repeat(3) { work.request() }
            advanceTimeBy(500)
            assertEquals(1, runs)
            advanceUntilIdle()
            assertEquals(2, runs)
        }
}
