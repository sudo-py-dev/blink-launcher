package com.blink.launcher.feature.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.LABEL_BOTTOM
import com.blink.launcher.feature.launcher.arc.LABEL_HEIGHT
import com.blink.launcher.feature.launcher.arc.badgeOffset
import com.blink.launcher.feature.launcher.arc.pickSlot
import com.blink.launcher.feature.launcher.arc.slotCenters
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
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

    private val origin = Offset(540f, 1400f)
    private val centers = slotCenters(origin, 5, size, g, rtl = false)
    private val center = Offset(centers[0].x, centers[0].y + g.radiusPx)

    private fun towards(
        deg: Double,
        reach: Float,
    ) = center + Offset((cos(Math.toRadians(deg)) * reach).toFloat(), (sin(Math.toRadians(deg)) * reach).toFloat())

    @Test fun flickPicksTheSlotInThatDirection() {
        assertEquals(0, pickSlot(centers, center, towards(-90.0, g.radiusPx * 0.6f), g))
        assertEquals(1, pickSlot(centers, center, towards(-125.0, g.radiusPx * 0.7f), g))
        assertEquals(2, pickSlot(centers, center, towards(-55.0, g.radiusPx * 1.3f), g))
        assertEquals(4, pickSlot(centers, center, towards(-5.0, g.radiusPx * 0.8f), g))
    }

    @Test fun tooShortOrWrongWayPicksNothing() {
        assertEquals(-1, pickSlot(centers, center, towards(-90.0, g.radiusPx * 0.3f), g))
        assertEquals(-1, pickSlot(centers, center, towards(90.0, g.radiusPx), g))
        assertEquals(-1, pickSlot(centers, center, towards(-90.0, g.radiusPx * 3f), g))
    }

    @Test fun pinBadgesNeverCoverAnotherSlot() {
        centers.forEachIndexed { i, c ->
            val badge = c + badgeOffset(c - center, g.slotRadiusPx)
            centers.forEachIndexed { j, other ->
                if (i != j) assertTrue((badge - other).getDistance() >= 2 * g.slotRadiusPx, "badge of $i covers slot $j")
            }
        }
    }

    @Test fun badgesAndLabelStayOnScreenAtTheTop() {
        for (o in listOf(Offset(0f, 0f), Offset(540f, 0f), Offset(1079f, 0f))) {
            val cs = slotCenters(o, 5, size, g, rtl = false)
            val mid = Offset(cs[0].x, cs[0].y + g.radiusPx)
            cs.forEach { c ->
                val b = c + badgeOffset(c - mid, g.slotRadiusPx)
                assertTrue(
                    b.y - g.slotRadiusPx >= g.safeTop && b.x - g.slotRadiusPx >= 0 && b.x + g.slotRadiusPx <= size.width,
                    "badge off-screen: $b",
                )
            }
            assertTrue(cs[0].y - g.slotRadiusPx * (LABEL_BOTTOM + LABEL_HEIGHT) >= g.safeTop, "label under the status bar")
        }
    }
}
