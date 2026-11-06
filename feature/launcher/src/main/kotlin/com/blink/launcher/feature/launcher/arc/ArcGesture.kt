package com.blink.launcher.feature.launcher.arc

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.AlphabetRail
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.RailEntry
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.feature.launcher.drawer.DrawerSection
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

    data class Rail(
        val app: App,
        val center: Offset,
    ) : ArcResult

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
    val sections: ImmutableList<DrawerSection>,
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
    var highlighted by mutableStateOf(-1)
        private set

    var railActive by mutableStateOf(false)
        private set
    var sections: ImmutableList<DrawerSection> by mutableStateOf(persistentListOf())
        private set

    /** The full alphabet shown on the rail; each entry points at a section. */
    var railEntries: List<RailEntry> by mutableStateOf(emptyList())
        private set
    var railLetter by mutableStateOf(-1)
        private set
    var railLocked by mutableStateOf(false)
        private set
    var railApp by mutableStateOf(-1)
        private set
    var railLetterY by mutableStateOf(0f)
        private set

    var pinned: Set<Int> by mutableStateOf(emptySet())
        private set

    /** Settings → Launch → Haptics: a tick per slot and letter. */
    var haptics: Boolean = true

    /** Arc and rail mirrored for RTL or left-handed use; rail on the left edge. */
    var mirrored by mutableStateOf(false)
        internal set

    /** Slot showing the pin badge (after resting on it for 1 s), or -1. */
    var pinBadge by mutableStateOf(-1)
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
        sections = snapshot.sections
        railEntries = AlphabetRail.build(snapshot.sections.map { it.index })
        pinned = snapshot.pinned
        pinBadge = -1
        pinBadgeHot = false
        slotCenters = centers
        highlighted = -1
        railActive = false
        railLetter = -1
        railLocked = false
        railApp = -1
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

    internal fun setRail(
        active: Boolean,
        letter: Int = railLetter,
        letterY: Float = railLetterY,
        locked: Boolean = railLocked,
        app: Int = railApp,
    ) {
        railActive = active
        railLetter = letter
        railLetterY = letterY
        railLocked = locked
        railApp = app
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
    val railWidthPx: Float,
    val railItemPx: Float,
    val railColumnWidthPx: Float,
    val edgeInsetPx: Float,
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
        val RailWidth: Dp = 36.dp
        val RailItem: Dp = 56.dp
        val RailColumnWidth: Dp = 220.dp
        val EdgeInset: Dp = 24.dp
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
 * and a pin badge appears above it; release on the badge to pin or unpin. Gliding to the end edge
 * switches to the letter rail: slide along it to pick a letter, then off it toward the app column
 * and release on an app. Releasing anywhere else cancels.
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
            if (snap.slots.isEmpty() && snap.sections.isEmpty()) return@awaitEachGesture
            state.mirrored = rtl
            state.open(snap, slotCenters(down.position, snap.slots.size, size, g, rtl), down.position, g.radiusPx)
            tick(view, state.haptics)

            var result: ArcResult? = null
            var highlightSince = 0L
            while (true) {
                val waitBadge =
                    if (state.highlighted >= 0 && state.pinBadge < 0 && !state.railActive) {
                        (highlightSince + PIN_REST_MS - SystemClock.uptimeMillis()).coerceAtLeast(1)
                    } else {
                        Long.MAX_VALUE
                    }
                val event = withTimeoutOrNull(waitBadge) { awaitPointerEvent(PointerEventPass.Initial) }
                if (event == null) {
                    state.setPinBadge(state.highlighted)
                    tick(view, state.haptics)
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                event.changes.forEach { it.consume() }
                val pos = change.position
                if (!change.pressed) break

                val railLeft = if (rtl) 0f else size.width - g.railWidthPx
                val atEdge = if (rtl) pos.x <= g.railWidthPx else pos.x >= railLeft
                if (snap.sections.isNotEmpty() && (atEdge || state.railActive)) {
                    state.setPinBadge(-1)
                    result = trackRail(state, pos, size, g, rtl, view)
                    continue
                }

                val badge = state.pinBadgeCenter(g)
                if (badge != null && hypot(badge.x - pos.x, badge.y - pos.y) <= g.slotRadiusPx) {
                    if (!state.pinBadgeHot) tick(view, state.haptics)
                    state.setPinBadge(state.pinBadge, hot = true)
                    result = ArcResult.Pin(state.pinBadge, snap.slots[state.pinBadge])
                    continue
                }
                if (state.pinBadgeHot) state.setPinBadge(state.pinBadge, hot = false)

                val glided = (pos - down.position).getDistance() >= g.minGlidePx
                val hit = if (glided) pickSlot(state.slotCenters, state.arcCenter, pos, g) else -1
                if (hit != state.highlighted) {
                    state.setHighlight(hit)
                    highlightSince = SystemClock.uptimeMillis()
                    if (badge != null && hit >= 0) state.setPinBadge(-1)
                    if (hit >= 0) tick(view, state.haptics)
                }
                result = if (hit >= 0) ArcResult.Slot(snap.slots[hit], state.slotCenters[hit]) else null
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

private fun trackRail(
    state: ArcGestureState,
    pos: Offset,
    size: IntSize,
    g: ArcGeometry,
    rtl: Boolean,
    view: View,
): ArcResult? {
    val sections = state.sections
    val entries = state.railEntries
    val onRail = if (rtl) pos.x <= g.railWidthPx else pos.x >= size.width - g.railWidthPx
    val top = g.edgeInsetPx
    val usable = (size.height - 2 * g.edgeInsetPx).coerceAtLeast(1f)

    if (!state.railLocked && onRail) {
        val letter = (((pos.y - top) / usable) * entries.size).toInt().coerceIn(0, entries.lastIndex)
        if (letter != state.railLetter) tick(view, state.haptics)
        state.setRail(active = true, letter = letter, letterY = pos.y, app = -1)
        return null
    }
    if (state.railLetter < 0) return null
    // Finger left the rail toward the app column: lock the letter, pick apps by height.
    val apps = sections[entries[state.railLetter].section].apps
    val columnTop = railColumnTop(state.railLetterY, apps.size, size, g)
    val itemPx = railItemHeight(apps.size, size, g)
    val index = ((pos.y - columnTop) / itemPx).toInt()
    val inColumn = index in apps.indices
    val app = if (inColumn) index else -1
    if (app != state.railApp && app >= 0) tick(view, state.haptics)
    state.setRail(active = true, locked = true, app = app)
    if (!inColumn) return null
    val railInner = if (rtl) g.railWidthPx else size.width - g.railWidthPx
    val cx = if (rtl) railInner + g.railColumnWidthPx / 2 else railInner - g.railColumnWidthPx / 2
    return ArcResult.Rail(apps[index], Offset(cx, columnTop + (index + 0.5f) * itemPx))
}

/** Row height in the rail's app column: full size, or shrunk so a long letter still fits on screen. */
internal fun railItemHeight(
    count: Int,
    size: IntSize,
    g: ArcGeometry,
): Float {
    if (count <= 0) return g.railItemPx
    val usable = (size.height - 2 * g.edgeInsetPx).coerceAtLeast(1f)
    return minOf(g.railItemPx, usable / count)
}

/** The app column is centred on the chosen letter, clamped to the screen. */
internal fun railColumnTop(
    letterY: Float,
    count: Int,
    size: IntSize,
    g: ArcGeometry,
): Float {
    val height = count * railItemHeight(count, size, g)
    return (letterY - height / 2).coerceIn(
        g.edgeInsetPx,
        (size.height - g.edgeInsetPx - height).coerceAtLeast(g.edgeInsetPx),
    )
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
