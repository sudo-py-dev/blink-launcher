package com.blink.launcher.feature.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.slotCenters
import org.junit.Test
import kotlin.test.assertTrue

/** Every arc icon must be fully on screen and clear of the system bars, wherever the thumb lands. */
class ArcGeometryTest {
    private val size = IntSize(1080, 2400)
    private val g =
        ArcGeometry(
            radiusPx = 336f,
            slotRadiusPx = 84f,
            minGlidePx = 72f,
            railWidthPx = 108f,
            railItemPx = 168f,
            railColumnWidthPx = 660f,
            edgeInsetPx = 72f,
            safeTop = 120f,
            safeBottom = 144f,
        )

    private fun assertInside(origin: Offset) {
        for (rtl in listOf(false, true)) {
            slotCenters(origin, 5, size, g, rtl).forEach { c ->
                assertTrue(c.x - g.slotRadiusPx * 1.25f >= 0 && c.x + g.slotRadiusPx * 1.25f <= size.width, "x off-screen at $origin: $c")
                assertTrue(c.y - g.slotRadiusPx * 1.25f >= g.safeTop, "under the status bar at $origin: $c")
                assertTrue(c.y + g.slotRadiusPx * 1.25f <= size.height - g.safeBottom, "under the navigation bar at $origin: $c")
            }
        }
    }

    @Test fun bottomEdge() = assertInside(Offset(540f, 2399f))

    @Test fun bottomCorners() {
        assertInside(Offset(0f, 2399f))
        assertInside(Offset(1079f, 2399f))
    }

    @Test fun topCorners() {
        assertInside(Offset(0f, 0f))
        assertInside(Offset(1079f, 0f))
    }

    @Test fun middleStaysUnderTheThumb() {
        val centers = slotCenters(Offset(540f, 1400f), 5, size, g, rtl = false)
        assertTrue(centers.first().y < 1400f && centers.first().x == 540f)
    }
}
