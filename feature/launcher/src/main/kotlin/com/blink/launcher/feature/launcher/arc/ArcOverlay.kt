package com.blink.launcher.feature.launcher.arc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.core.ui.GoogleColors
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.BlinkMotion
import com.blink.launcher.feature.launcher.common.LocalContactPhotos
import com.blink.launcher.feature.launcher.common.LocalMessengerApps
import com.blink.launcher.feature.launcher.common.ShortcutIcon
import kotlin.math.roundToInt

/** Draws the arc slots for an active [ArcGestureState]. */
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
        Slots(state, geometry)
        HomeOptionsHint(state, geometry)
    }
}

/** Above the still finger: "release for widgets & wallpaper", once holding still has armed it. */
@Composable
private fun HomeOptionsHint(
    state: ArcGestureState,
    g: ArcGeometry,
) {
    // Where the app name usually shows (nothing is highlighted while the finger is still).
    val first = state.slotCenters.firstOrNull()
    val top = first?.let { it.y - g.slotRadiusPx * (LABEL_BOTTOM + LABEL_HEIGHT) } ?: (state.origin.y - g.radiusPx)
    val band = with(LocalDensity.current) { (g.slotRadiusPx * LABEL_HEIGHT).toDp() }
    AnimatedVisibility(
        visible = state.homeOptions,
        enter = fadeIn(tween(HINT_FADE_MS)) + scaleIn(tween(HINT_FADE_MS), initialScale = 0.9f),
        exit = fadeOut(tween(HINT_FADE_MS)),
        modifier = Modifier.fillMaxWidth().height(band).absoluteOffset { IntOffset(0, top.roundToInt().coerceAtLeast(0)) },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceM),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Widgets, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(BlinkTheme.tokens.spaceS))
                Text(
                    stringResource(R.string.arc_home_options),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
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
                    // Holding still for home options: the apps step back.
                    alpha = t * if (state.homeOptions) DIMMED_SLOT else 1f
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

        is SlotTarget.ContactTarget -> {
            ContactTargetIcon(target, size, modifier)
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

private const val ARC_FADE_OUT_MS = 150

/** A person: their photo (or a colored initial) with a small badge saying call, text or which messenger. */
@Composable
private fun ContactTargetIcon(
    target: SlotTarget.ContactTarget,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val loader = LocalContactPhotos.current
    val photo by produceState<ImageBitmap?>(null, target.photoUri, loader) {
        value = target.photoUri?.let { uri -> loader?.invoke(uri) }
    }
    Box(modifier.size(size)) {
        val image = photo
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
        } else {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).background(GoogleColors.accentFor(target.lookupKey)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    target.name.take(1).uppercase(),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        val badge = size / 2.6f
        val badgeModifier = Modifier.align(Alignment.BottomEnd).size(badge)
        val messengerApp = target.messenger?.let { m -> LocalMessengerApps.current[m] }
        if (target.action == ContactAction.Messenger && messengerApp != null) {
            AppIcon(messengerApp, badge, badgeModifier)
        } else {
            Box(
                badgeModifier.clip(CircleShape).background(
                    if (target.action ==
                        ContactAction.Call
                    ) {
                        GoogleColors.Green
                    } else {
                        GoogleColors.Blue
                    },
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (target.action == ContactAction.Call) Icons.Rounded.Call else Icons.Rounded.Sms,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.fillMaxSize().padding(badge / 6),
                )
            }
        }
    }
}

private const val HINT_FADE_MS = 150
private const val DIMMED_SLOT = 0.3f
