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
    ) {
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

    /** Where the pin badge sits: above its slot. */
    fun pinBadgeCenter(geometry: ArcGeometry): Offset? =
        slotCenters.getOrNull(pinBadge)?.let { it.copy(y = it.y - geometry.slotRadiusPx * PIN_BADGE_LIFT) }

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

/** Slot directions in order of thumb reach for a right hand: up, up-left, up-right, left, right. */
private val SlotAnglesDeg = listOf(-90.0, -132.0, -48.0, -172.0, -8.0)

internal fun slotCenters(
    origin: Offset,
    count: Int,
    size: IntSize,
    g: ArcGeometry,
    rtl: Boolean,
): List<Offset> {
    val margin = g.radiusPx + g.slotRadiusPx
    // Keep the whole arc on screen: shift the centre, never the shape.
    val cx = origin.x.coerceIn(margin, (size.width - margin).coerceAtLeast(margin))
    val cy = origin.y.coerceIn(margin + g.slotRadiusPx, size.height.toFloat().coerceAtLeast(margin))
    return SlotAnglesDeg.take(count).map { deg ->
        val rad = Math.toRadians(deg)
        val dx = (cos(rad) * g.radiusPx).toFloat()
        Offset(cx + if (rtl) -dx else dx, cy + (sin(rad) * g.radiusPx).toFloat())
    }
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
    pointerInput(state, mirrored) {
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
            state.open(snap, slotCenters(down.position, snap.slots.size, size, g, rtl))
            tick(view)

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
                    tick(view)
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
                    if (!state.pinBadgeHot) tick(view)
                    state.setPinBadge(state.pinBadge, hot = true)
                    result = ArcResult.Pin(state.pinBadge, snap.slots[state.pinBadge])
                    continue
                }
                if (state.pinBadgeHot) state.setPinBadge(state.pinBadge, hot = false)

                val glided = (pos - down.position).getDistance() >= g.minGlidePx
                val hit =
                    if (!glided) {
                        -1
                    } else {
                        state.slotCenters.indexOfFirst {
                            hypot(it.x - pos.x, it.y - pos.y) <=
                                g.slotRadiusPx * SLOT_HIT_SCALE
                        }
                    }
                if (hit != state.highlighted) {
                    state.setHighlight(hit)
                    highlightSince = SystemClock.uptimeMillis()
                    if (badge != null && hit >= 0) state.setPinBadge(-1)
                    if (hit >= 0) tick(view)
                }
                result = if (hit >= 0) ArcResult.Slot(snap.slots[hit], state.slotCenters[hit]) else null
            }
            state.close()
            result?.let(onResult)
        }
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
        if (letter != state.railLetter) tick(view)
        state.setRail(active = true, letter = letter, letterY = pos.y, app = -1)
        return null
    }
    if (state.railLetter < 0) return null
    // Finger left the rail toward the app column: lock the letter, pick apps by height.
    val apps = sections[entries[state.railLetter].section].apps
    val columnTop = railColumnTop(state.railLetterY, apps.size, size, g)
    val index = ((pos.y - columnTop) / g.railItemPx).toInt()
    val inColumn = index in apps.indices
    val app = if (inColumn) index else -1
    if (app != state.railApp && app >= 0) tick(view)
    state.setRail(active = true, locked = true, app = app)
    if (!inColumn) return null
    val railInner = if (rtl) g.railWidthPx else size.width - g.railWidthPx
    val cx = if (rtl) railInner + g.railColumnWidthPx / 2 else railInner - g.railColumnWidthPx / 2
    return ArcResult.Rail(apps[index], Offset(cx, columnTop + (index + 0.5f) * g.railItemPx))
}

/** The app column is centred on the chosen letter, clamped to the screen. */
internal fun railColumnTop(
    letterY: Float,
    count: Int,
    size: IntSize,
    g: ArcGeometry,
): Float {
    val height = count * g.railItemPx
    return (letterY - height / 2).coerceIn(
        g.edgeInsetPx,
        (size.height - g.edgeInsetPx - height).coerceAtLeast(g.edgeInsetPx),
    )
}

private fun tick(view: View) {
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
private const val PIN_BADGE_LIFT = 2.6f
