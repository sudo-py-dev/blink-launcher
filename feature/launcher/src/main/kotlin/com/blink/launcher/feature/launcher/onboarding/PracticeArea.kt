package com.blink.launcher.feature.launcher.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.ArcGestureState
import com.blink.launcher.feature.launcher.arc.ArcOverlay
import com.blink.launcher.feature.launcher.arc.ArcResult
import com.blink.launcher.feature.launcher.arc.ArcSnapshot
import com.blink.launcher.feature.launcher.arc.blinkGesture
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The interactive try: the real gesture on the dock apps, launching nothing. */
@Composable
fun PracticeArea(
    slots: ImmutableList<SlotTarget>,
    onSuccess: () -> Unit,
) {
    val state = remember { ArcGestureState() }
    val density = LocalDensity.current
    val view = LocalView.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var done by remember { mutableStateOf(false) }
    val geometry =
        remember(density) {
            with(density) {
                ArcGeometry(
                    radiusPx = ArcGeometry.Radius.toPx(),
                    slotRadiusPx = ArcGeometry.SlotSize.toPx() / 2,
                    minGlidePx = ArcGeometry.MinGlide.toPx(),
                    railWidthPx = 0f,
                    railItemPx = 1f,
                    railColumnWidthPx = 0f,
                    edgeInsetPx = 0f,
                )
            }
        }
    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .onSizeChanged { size = it }
            .blinkGesture(
                state = state,
                geometry = { geometry },
                mirrored = false,
                view = view,
                holdMillis = 120,
                enabled = { slots.isNotEmpty() },
                blocked = { false },
                snapshot = { ArcSnapshot(slots, emptySet(), persistentListOf()) },
                onResult = { result ->
                    if (result is ArcResult.Slot) {
                        done = true
                        onSuccess()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (done) R.string.onboarding_practice_done else R.string.onboarding_practice),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        ArcOverlay(state = state, geometry = geometry, size = size)
    }
}
