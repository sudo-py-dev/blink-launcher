package com.blink.launcher.core.data.flow

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ThrottleTest {
    @Test fun firstValuePassesAtOnceAndABurstCollapsesToItsLatest() =
        runTest {
            val seen = mutableListOf<Pair<Int, Long>>()
            flow {
                emit(0)
                repeat(10) {
                    delay(10)
                    emit(it + 1)
                }
            }.throttleLatest(1_000)
                .onEach { seen += it to currentTime }
                .toList()
            assertEquals(listOf(0 to 0L, 10 to 1_000L), seen)
        }

    @Test fun aSteadyStreamStillGetsThrough() =
        runTest {
            // A change every 300 ms forever would starve a 1 s debounce; a throttle keeps delivering.
            val seen =
                flow {
                    repeat(20) {
                        emit(it)
                        delay(300)
                    }
                }.throttleLatest(1_000).toList()
            assertEquals(0, seen.first())
            assertEquals(19, seen.last())
            assertEquals(true, seen.size in 6..8, "got $seen")
        }
}
