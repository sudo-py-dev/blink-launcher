package com.blink.launcher.feature.launcher.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.arc.TargetIcon
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.collections.immutable.ImmutableList

/** The 5 suggestions as a tappable row above the dock: off by default, on with TalkBack. */
@Composable
fun PredictionRow(
    slots: ImmutableList<SlotTarget>,
    onAction: (HomeAction) -> Unit,
) {
    if (slots.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = BlinkTheme.tokens.spaceS),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        slots.forEach { target ->
            key(target.id) {
                val tracker = rememberLaunchOriginTracker()
                Column(
                    Modifier
                        .width(72.dp)
                        .semantics { contentDescription = target.label }
                        .clickable {
                            onAction(
                                HomeAction.LaunchTarget(target, tracker.origin(), LaunchSource.PredictionRow),
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TargetIcon(target, BlinkTheme.tokens.iconS, Modifier.trackLaunchOrigin(tracker))
                    Text(target.label, style = wallpaperLabelStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** First days only, until the arc is used once: a softly pulsing reminder that it exists. */
@Composable
fun ArcHint() {
    val pulse by rememberInfiniteTransition(label = "hint").animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "hint-alpha",
    )
    Text(
        stringResource(R.string.home_arc_hint),
        style = wallpaperLabelStyle().copy(textAlign = TextAlign.Center),
        modifier = Modifier.fillMaxWidth().padding(vertical = BlinkTheme.tokens.spaceS).graphicsLayer { alpha = pulse },
    )
}

/** Asked once, a week in: usage access lets Blink learn from launches outside it. */
@Composable
fun UsageReaskCard(onAnswer: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = BlinkTheme.tokens.spaceS)) {
        Column(Modifier.padding(BlinkTheme.tokens.spaceL)) {
            Text(stringResource(R.string.usage_reask_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.usage_reask_body), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.usage_reask_no)) }
                TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.usage_reask_yes)) }
            }
        }
    }
}

private const val PULSE_MS = 1_400
