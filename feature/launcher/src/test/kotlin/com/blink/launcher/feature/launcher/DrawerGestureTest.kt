package com.blink.launcher.feature.launcher

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DrawerGestureTest {
    @Test fun shortDeliberateSwipeOpensWithoutCrossingHalfTheScreen() {
        assertTrue(shouldOpenDrawer(false, -160f, 0f, 144f))
        assertFalse(shouldOpenDrawer(false, -40f, 0f, 144f))
    }

    @Test fun downwardSwipeClosesAndSmallMovementKeepsOpen() {
        assertFalse(shouldOpenDrawer(true, 160f, 0f, 144f))
        assertTrue(shouldOpenDrawer(true, 40f, 0f, 144f))
    }

    @Test fun flingDirectionWinsOverTravel() {
        assertTrue(shouldOpenDrawer(false, 0f, -1500f, 144f))
        assertFalse(shouldOpenDrawer(true, -160f, 1500f, 144f))
    }
}
