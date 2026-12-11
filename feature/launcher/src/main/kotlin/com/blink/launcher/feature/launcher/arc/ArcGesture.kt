package com.blink.launcher.feature.launcher.arc

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.SlotTarget
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What the finger released on. */
sealed interface ArcResult {
    data class Slot(
        val target: SlotTarget,
        val center: Offset,
    ) : ArcResult

    /** Held still, then released: open home options (widgets, wallpaper, pages, settings). */
    data object HomeOptions : ArcResult

    /** Released on the pin badge: pin (or unpin) [app] in [slot]. */
    data class Pin(
        val slot: Int,
        val target: SlotTarget,
    ) : ArcResult
}

/** What the arc shows, captured when it opens. */
class ArcSnapshot(
    val slots: ImmutableList<SlotTarget>,
    val pinned: Set<Int>,
)

/**
 * State of one press-hold-glide-release gesture. Slots and sections are snapshotted when the
 * arc opens, so nothing reorders while it is visible.
 */
@Stable
class ArcGestureState {
    var visible by mutableStateOf(false)
        private set
    var slots: ImmutableList<SlotTarget> by mutableStateOf(persistentListOf())
        private set
    var slotCenters: List<Offset> by mutableStateOf(emptyList())
        private set

    /** Middle of the arc (slot 1 sits straight above it); slots are chosen by direction from here. */
    var arcCenter: Offset by mutableStateOf(Offset.Zero)
        private set

    /** Where the finger went down: slots scale in from here. */
    var origin: Offset by mutableStateOf(Offset.Zero)
        private set
    var highlighted by mutableIntStateOf(-1)
        private set

    var pinned: Set<Int> by mutableStateOf(emptySet())
        private set

    /** Settings → Launch → Haptics: a tick per slot. */
    var haptics: Boolean = true

    /** Arc mirrored for RTL or left-handed use. */
    var mirrored by mutableStateOf(false)
        internal set

    /** Held still long enough: releasing now opens home options instead of cancelling. */
    var homeOptions by mutableStateOf(false)
        private set

    internal fun setHomeOptions(ready: Boolean) {
        homeOptions = ready
    }

    /** Slot showing the pin badge (after resting on it for 1 s), or -1. */
    var pinBadge by mutableIntStateOf(-1)
        private set
    var pinBadgeHot by mutableStateOf(false)
        private set

    internal fun open(
        snapshot: ArcSnapshot,
        centers: List<Offset>,
        touch: Offset,
        radius: Float,
    ) {
        origin = touch
        // Slot 1 sits straight above the arc's middle, one radius away.
        arcCenter = centers.firstOrNull()?.let { Offset(it.x, it.y + radius) } ?: touch
        slots = snapshot.slots
        pinned = snapshot.pinned
        pinBadge = -1
        pinBadgeHot = false
        homeOptions = false
        slotCenters = centers
        highlighted = -1
        visible = true
    }

    internal fun setHighlight(i: Int) {
        highlighted = i
    }

    internal fun setPinBadge(
        slot: Int,
        hot: Boolean = false,
    ) {
        pinBadge = slot
        pinBadgeHot = hot
    }

    /** Where the pin badge sits: just outside its slot, away from the other slots. */
    fun pinBadgeCenter(geometry: ArcGeometry): Offset? {
        val slot = slotCenters.getOrNull(pinBadge) ?: return null
        return slot + badgeOffset(slot - arcCenter, geometry.slotRadiusPx)
    }

    internal fun close() {
        visible = false
    }
}

/** Geometry shared by the gesture and the overlay, in pixels. */
class ArcGeometry(
    val radiusPx: Float,
    val slotRadiusPx: Float,
    val minGlidePx: Float,
    /** System bars and display cutouts, in pixels: nothing of the arc may go under them. */
    val safeLeft: Float = 0f,
    val safeTop: Float = 0f,
    val safeRight: Float = 0f,
    val safeBottom: Float = 0f,
) {
    companion object {
        val Radius: Dp = 112.dp
        val SlotSize: Dp = 56.dp
        val MinGlide: Dp = 24.dp
    }
}

/** Clamp that tolerates a screen too small for the arc (centres it instead of crashing). */
private fun fit(
    value: Float,
    low: Float,
    high: Float,
): Float = if (low <= high) value.coerceIn(low, high) else (low + high) / 2

private const val EDGE_PAD = 8f

/** Slot directions in order of thumb reach for a right hand: up, up-left, up-right, left, right. */
private val SlotAnglesDeg = listOf(-90.0, -132.0, -48.0, -172.0, -8.0)

internal fun slotCenters(
    origin: Offset,
    count: Int,
    size: IntSize,
    g: ArcGeometry,
    rtl: Boolean,
): List<Offset> {
    val raw =
        SlotAnglesDeg.take(count).map { deg ->
            val rad = Math.toRadians(deg)
            val dx = (cos(rad) * g.radiusPx).toFloat()
            Offset(if (rtl) -dx else dx, (sin(rad) * g.radiusPx).toFloat())
        }
    if (raw.isEmpty()) return raw
    // Fit every icon, every pin badge and the name label inside the safe area: shift the whole
    // arc, never the shape, so slots stay where the thumb expects them relative to each other.
    val pad = g.slotRadiusPx * 1.25f + EDGE_PAD
    val badges = raw.map { it + badgeOffset(it, g.slotRadiusPx) }
    val labelTop = raw.first().y - g.slotRadiusPx * (LABEL_BOTTOM + LABEL_HEIGHT)
    val minX = minOf(raw.minOf { it.x } - pad, badges.minOf { it.x } - g.slotRadiusPx - EDGE_PAD)
    val maxX = maxOf(raw.maxOf { it.x } + pad, badges.maxOf { it.x } + g.slotRadiusPx + EDGE_PAD)
    val minY = minOf(raw.minOf { it.y } - pad, badges.minOf { it.y } - g.slotRadiusPx - EDGE_PAD, labelTop - EDGE_PAD)
    val maxY = raw.maxOf { it.y } + pad
    val left = g.safeLeft
    val right = size.width - g.safeRight
    val top = g.safeTop
    val bottom = size.height - g.safeBottom
    val cx = fit(origin.x, left - minX, right - maxX)
    val cy = fit(origin.y, top - minY, bottom - maxY)
    return raw.map { Offset(cx + it.x, cy + it.y) }
}

/**
 * Press and hold empty home for [holdMillis], glide onto a slot, release. Rest on a slot for 1 s
 * and a pin badge appears beside it; release on the badge to pin or unpin. Hold still instead and,
 * after a moment, releasing opens home options (widgets, wallpaper). Releasing anywhere else cancels. (The A–Z letter list lives in the app drawer, not on home.)
 *
 * Once the arc is open it consumes the touch in the Initial pass, so pages never scroll under it.
 */
fun Modifier.blinkGesture(
    state: ArcGestureState,
    geometry: () -> ArcGeometry,
    mirrored: Boolean,
    view: View,
    holdMillis: Long,
    enabled: () -> Boolean,
    blocked: (Offset) -> Boolean,
    snapshot: () -> ArcSnapshot,
    onResult: (ArcResult) -> Unit,
): Modifier =
    pointerInput(state, mirrored, holdMillis) {
        val rtl = mirrored
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            if (!enabled() || blocked(down.position)) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            // Abort if the finger lifts or moves before the hold threshold: that is a tap or a swipe.
            val interrupted =
                withTimeoutOrNull(holdMillis) {
                    while (true) {
                        val change =
                            awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                ?: return@withTimeoutOrNull true
                        if (!change.pressed || change.isConsumed) return@withTimeoutOrNull true
                        if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                    }
                    @Suppress("UNREACHABLE_CODE")
                    true
                }
            if (interrupted != null) return@awaitEachGesture

            val g = geometry()
            val snap = snapshot()
            state.mirrored = rtl
            state.open(snap, slotCenters(down.position, snap.slots.size, size, g, rtl), down.position, g.radiusPx)
            tick(view, state.haptics)

            var result: ArcResult? = null
            var highlightSince = 0L
            val openedAt = SystemClock.uptimeMillis()
            // Gliding away even once means "I want an app": home options stay off for this touch.
            var movedAway = false
            while (true) {
                val now = SystemClock.uptimeMillis()
                val badgeAt = if (state.highlighted >= 0 && state.pinBadge < 0) highlightSince + PIN_REST_MS else Long.MAX_VALUE
                val homeAt = if (!movedAway && !state.homeOptions) openedAt + HOME_OPTIONS_MS else Long.MAX_VALUE
                val deadline = minOf(badgeAt, homeAt)
                val event =
                    if (deadline == Long.MAX_VALUE) {
                        awaitPointerEvent(PointerEventPass.Initial)
                    } else {
                        withTimeoutOrNull((deadline - now).coerceAtLeast(1)) { awaitPointerEvent(PointerEventPass.Initial) }
                    }
                if (event == null) {
                    if (homeAt <= badgeAt) {
                        state.setHomeOptions(true)
                        result = ArcResult.HomeOptions
                    } else {
                        state.setPinBadge(state.highlighted)
                    }
                    tick(view, state.haptics)
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                event.changes.forEach { it.consume() }
                val pos = change.position
                if (!change.pressed) break

                val badge = state.pinBadgeCenter(g)
                if (badge != null && hypot(badge.x - pos.x, badge.y - pos.y) <= g.slotRadiusPx) {
                    if (!state.pinBadgeHot) tick(view, state.haptics)
                    state.setPinBadge(state.pinBadge, hot = true)
                    result = ArcResult.Pin(state.pinBadge, snap.slots[state.pinBadge])
                    continue
                }
                if (state.pinBadgeHot) state.setPinBadge(state.pinBadge, hot = false)

                val glided = (pos - down.position).getDistance() >= g.minGlidePx
                if (glided) {
                    movedAway = true
                    if (state.homeOptions) state.setHomeOptions(false)
                }
                val hit = if (glided) pickSlot(state.slotCenters, state.arcCenter, pos, g) else -1
                if (hit != state.highlighted) {
                    state.setHighlight(hit)
                    highlightSince = SystemClock.uptimeMillis()
                    if (badge != null && hit >= 0) state.setPinBadge(-1)
                    if (hit >= 0) tick(view, state.haptics)
                }
                result =
                    when {
                        hit >= 0 -> ArcResult.Slot(snap.slots[hit], state.slotCenters[hit])
                        state.homeOptions -> ArcResult.HomeOptions
                        else -> null
                    }
            }
            state.close()
            result?.let(onResult)
        }
    }

/**
 * The slot the finger points at. Landing on an icon picks it; otherwise, once the finger is at
 * least half the radius out from the arc's middle, the slot in that direction (within about half
 * the gap to its neighbours) is picked, so a quick flick works without aiming at the icon.
 */
internal fun pickSlot(
    centers: List<Offset>,
    arcCenter: Offset,
    pos: Offset,
    g: ArcGeometry,
): Int {
    val direct = centers.indexOfFirst { hypot(it.x - pos.x, it.y - pos.y) <= g.slotRadiusPx * SLOT_HIT_SCALE }
    if (direct >= 0) return direct
    val d = pos - arcCenter
    val distance = d.getDistance()
    if (distance < g.radiusPx * MIN_REACH || distance > g.radiusPx + g.slotRadiusPx * MAX_REACH) return -1
    val angle = atan2(d.y, d.x)
    var best = -1
    var bestDiff = Float.MAX_VALUE
    centers.forEachIndexed { i, c ->
        val diff = angleBetween(angle, atan2(c.y - arcCenter.y, c.x - arcCenter.x))
        if (diff < bestDiff) {
            bestDiff = diff
            best = i
        }
    }
    return if (bestDiff <= MAX_ANGLE_RAD) best else -1
}

private fun angleBetween(
    a: Float,
    b: Float,
): Float {
    val d = abs(a - b) % (2 * PI.toFloat())
    return if (d > PI) 2 * PI.toFloat() - d else d
}

/**
 * Pin badge offset from its slot: outward along the slot's direction, but tilted up for the side
 * slots (at most 30° from vertical) so it never lands on a neighbouring icon and the arc still fits a 360 dp screen.
 */
internal fun badgeOffset(
    fromCenter: Offset,
    slotRadius: Float,
): Offset {
    val angle = atan2(fromCenter.y, fromCenter.x).coerceIn(-(PI - BADGE_MAX_TILT).toFloat(), -BADGE_MAX_TILT.toFloat())
    val distance = slotRadius * BADGE_DISTANCE
    return Offset(cos(angle) * distance, sin(angle) * distance)
}

private fun tick(
    view: View,
    enabled: Boolean,
) {
    if (!enabled) return
    val constant =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
    view.performHapticFeedback(constant)
}

private const val SLOT_HIT_SCALE = 1.1f
private const val PIN_REST_MS = 1_000L

/** Holding still this long after the arc opens offers home options (about 0.9 s in all). */
private const val HOME_OPTIONS_MS = 800L

/** Direction picking works from half the radius out to a bit past the icons. */
private const val MIN_REACH = 0.5f
private const val MAX_REACH = 1.6f

/** About half the 40–42° gap between neighbouring slots. */
private val MAX_ANGLE_RAD = Math.toRadians(22.0).toFloat()
private const val BADGE_DISTANCE = 2.3f
private val BADGE_MAX_TILT = Math.toRadians(60.0)

/** The highlighted app's name sits above slot 1's pin badge, in slot-radius units. */
internal const val LABEL_BOTTOM = 3.5f
internal const val LABEL_HEIGHT = 1.5f
