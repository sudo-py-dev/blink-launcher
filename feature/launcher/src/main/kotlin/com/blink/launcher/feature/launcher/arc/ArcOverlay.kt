package com.blink.launcher.feature.launcher.arc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.BlinkMotion
import com.blink.launcher.feature.launcher.common.ShortcutIcon
import kotlin.math.roundToInt

/** Draws the arc slots, or the letter rail with its app column, for an active [ArcGestureState]. */
@Composable
fun ArcOverlay(
    state: ArcGestureState,
    geometry: ArcGeometry,
    size: IntSize,
) {
    // Appears at once (the gesture must feel instant) and fades out on release.
    AnimatedVisibility(
        visible = state.visible,
        enter = EnterTransition.None,
        exit = fadeOut(tween(ARC_FADE_OUT_MS, easing = BlinkMotion.Accelerate)),
    ) {
        ArcContent(state, geometry, size)
    }
}

@Composable
private fun ArcContent(
    state: ArcGestureState,
    geometry: ArcGeometry,
    size: IntSize,
) {
    // Slot positions are absolute (left-based) pixels: anchor to the absolute top-left, or in RTL
    // every slot would start from the right edge and be pushed off screen.
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.25f) },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        if (state.railActive) {
            Rail(state, geometry, size)
        } else {
            Slots(state, geometry)
            if (state.sections.isNotEmpty()) RailHint(state.mirrored)
        }
    }
}

/** A small A–Z tab on the rail's edge while the arc is open: glide there for every app. */
@Composable
private fun BoxScope.RailHint(mirrored: Boolean) {
    Column(
        Modifier
            .align(if (mirrored) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
            .padding(horizontal = 4.dp)
            .width(ArcGeometry.RailWidth - 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f))
            .padding(vertical = BlinkTheme.tokens.spaceM),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(R.string.rail_hint_first), style = MaterialTheme.typography.labelMedium, color = color)
        Text("⋮", style = MaterialTheme.typography.labelMedium, color = color)
        Text(stringResource(R.string.rail_hint_last), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun Slots(
    state: ArcGestureState,
    g: ArcGeometry,
) {
    val density = LocalDensity.current
    val slotSize = ArcGeometry.SlotSize
    state.slots.forEachIndexed { i, app ->
        val center = state.slotCenters.getOrNull(i) ?: return@forEachIndexed
        // Scale in from the touch point, staggered by 15 ms; the slot under the finger grows 15%.
        val appear = remember(app.id) { Animatable(0f) }
        LaunchedEffect(app.id) { appear.animateTo(1f, tween(durationMillis = 120, delayMillis = 15 * i)) }
        val grow by animateFloatAsState(
            if (state.highlighted == i) 1.15f else 1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
            label = "slot-grow",
        )
        val half = with(density) { slotSize.toPx() / 2 }
        val origin = state.origin
        Box(
            Modifier
                .absoluteOffset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
                .size(slotSize)
                .graphicsLayer {
                    val t = appear.value
                    val s = t * grow
                    scaleX = s
                    scaleY = s
                    alpha = t
                    // Grow out of the finger: start at the touch point, travel to the slot.
                    translationX = (origin.x - center.x) * (1f - t)
                    translationY = (origin.y - center.y) * (1f - t)
                },
        ) {
            TargetIcon(app, slotSize)
        }
    }
    PinBadge(state, g)
    val label = state.slots.getOrNull(state.highlighted)?.label
    if (label != null) {
        // Above slot 1 and clear of its pin badge; slotCenters keeps this band on screen.
        val first = state.slotCenters.first()
        val top = first.y - g.slotRadiusPx * (LABEL_BOTTOM + LABEL_HEIGHT)
        val bandHeight = with(density) { (g.slotRadiusPx * LABEL_HEIGHT).toDp() }
        // A dark pill, like the system's own tooltips: readable over any wallpaper.
        Box(
            Modifier
                .fillMaxWidth()
                .height(bandHeight)
                .absoluteOffset { IntOffset(0, top.roundToInt().coerceAtLeast(0)) },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.inverseSurface)
                        .padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
            )
        }
    }
}

/** An app's icon, or a shortcut's icon with its app's icon as a small badge. */
@Composable
fun TargetIcon(
    target: SlotTarget,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    when (target) {
        is SlotTarget.AppTarget -> {
            AppIcon(target.app.key, size, modifier)
        }

        is SlotTarget.ShortcutTarget -> {
            Box(modifier) {
                ShortcutIcon(target.shortcut.key, size)
                target.shortcut.appKey?.let { AppIcon(it, size / 2.6f, Modifier.align(Alignment.BottomEnd)) }
            }
        }
    }
}

@Composable
private fun PinBadge(
    state: ArcGestureState,
    g: ArcGeometry,
) {
    val center = state.pinBadgeCenter(g) ?: return
    val density = LocalDensity.current
    val half = with(density) { (ArcGeometry.SlotSize / 2).toPx() }
    val pinned = state.pinBadge in state.pinned
    Box(
        Modifier
            .absoluteOffset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
            .size(ArcGeometry.SlotSize)
            .clip(CircleShape)
            .background(if (state.pinBadgeHot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            contentDescription = stringResource(if (pinned) R.string.arc_unpin else R.string.arc_pin),
            tint = if (state.pinBadgeHot) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun Rail(
    state: ArcGestureState,
    g: ArcGeometry,
    size: IntSize,
) {
    val rtl = state.mirrored
    val tokens = BlinkTheme.tokens
    Box(Modifier.fillMaxSize()) {
        // The rail itself.
        Column(
            Modifier
                .align(if (rtl) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                .width(ArcGeometry.RailWidth)
                .padding(vertical = ArcGeometry.EdgeInset)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            state.railEntries.forEachIndexed { i, entry ->
                Text(
                    entry.letter,
                    fontSize = if (i == state.railLetter) 16.sp else 10.sp,
                    lineHeight = 10.sp,
                    color =
                        when {
                            i == state.railLetter -> MaterialTheme.colorScheme.primary
                            entry.hasApps -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                )
            }
        }
        // Apps of the chosen letter, centred on it.
        val entry = state.railEntries.getOrNull(state.railLetter) ?: return@Box
        val section = state.sections.getOrNull(entry.section) ?: return@Box
        val top = railColumnTop(state.railLetterY, section.apps.size, size, g)
        val itemHeight = with(LocalDensity.current) { railItemHeight(section.apps.size, size, g).toDp() }
        val compact = itemHeight < ArcGeometry.RailItem
        Column(
            Modifier
                .align(if (rtl) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
                .absoluteOffset { IntOffset(0, top.roundToInt()) }
                .absolutePadding(left = if (rtl) ArcGeometry.RailWidth else 0.dp, right = if (rtl) 0.dp else ArcGeometry.RailWidth)
                .width(ArcGeometry.RailColumnWidth),
        ) {
            section.apps.forEachIndexed { i, app ->
                val selected = i == state.railApp
                Row(
                    Modifier
                        .height(itemHeight)
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        ).padding(horizontal = tokens.spaceM),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.key, if (compact) itemHeight * 0.7f else tokens.iconS, Modifier.clip(CircleShape))
                    Spacer(Modifier.width(tokens.spaceM))
                    Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

private const val ARC_FADE_OUT_MS = 150
