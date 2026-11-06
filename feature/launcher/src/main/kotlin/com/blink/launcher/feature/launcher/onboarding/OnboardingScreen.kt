package com.blink.launcher.feature.launcher.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.sharedAxisByDepth
import com.blink.launcher.feature.launcher.settings.Choice
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import com.blink.launcher.feature.launcher.settings.labelRes
import kotlinx.collections.immutable.ImmutableList

/** Three steps: default home, usage access (optional), layout preset — then a try of the arc. */
@Composable
fun OnboardingScreen(vm: SettingsViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var preset by rememberSaveable { mutableStateOf(GridPreset.Standard) }
    var isDefault by rememberSaveable { mutableStateOf(vm.isDefaultHome()) }
    var usageOn by rememberSaveable { mutableStateOf(vm.usageAccessGranted()) }
    val context = LocalContext.current
    val roleLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isDefault = vm.isDefaultHome()
        }
    LifecycleResumeEffect(Unit) {
        isDefault = vm.isDefaultHome()
        usageOn = vm.usageAccessGranted()
        onPauseOrDispose { }
    }
    val practice by vm.practiceSlots.collectAsStateWithLifecycle()
    OnboardingContent(
        step = step,
        onStep = { step = it },
        preset = preset,
        onPreset = { preset = it },
        isDefault = isDefault,
        usageOn = usageOn,
        practice = practice,
        onSetDefault = { vm.requestDefaultHomeIntent()?.let(roleLauncher::launch) },
        onOpenUsage = {
            // Blink's own row when the device supports it, the full list otherwise.
            runCatching { context.startActivity(vm.usageAccessIntent()) }
                .recoverCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        },
        onFinish = { vm.completeOnboarding(preset) },
    )
}

/** Stateless onboarding, one step at a time, content at the bottom for one-hand reach. */
@Composable
fun OnboardingContent(
    step: Int,
    onStep: (Int) -> Unit,
    preset: GridPreset,
    onPreset: (GridPreset) -> Unit,
    isDefault: Boolean,
    usageOn: Boolean,
    practice: ImmutableList<SlotTarget>,
    onSetDefault: () -> Unit,
    onOpenUsage: () -> Unit,
    onFinish: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Surface(Modifier.fillMaxSize()) {
        // Edge to edge and scrollable on small screens, content still at the bottom for one-hand reach.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .safeDrawingPadding()
                    .padding(tokens.spaceXl),
                verticalArrangement = Arrangement.Bottom,
            ) {
                // Steps slide along one axis: forward to the next step, back to the previous one.
                AnimatedContent(
                    targetState = step,
                    transitionSpec = { sharedAxisByDepth(rtl) { it } },
                    label = "onboarding-step",
                ) { shown ->
                    Column {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                when (shown) {
                                    0 -> Icons.Rounded.Home
                                    1 -> Icons.Rounded.Insights
                                    else -> Icons.Rounded.GridView
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Spacer(Modifier.height(tokens.spaceL))
                        Text(
                            stringResource(R.string.onboarding_step, shown + 1, STEPS),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(tokens.spaceS))
                        when (shown) {
                            0 -> {
                                Title(R.string.onboarding_home_title)
                                Body(R.string.onboarding_home_body)
                                Spacer(Modifier.height(tokens.spaceXl))
                                if (isDefault) {
                                    Body(R.string.onboarding_home_done)
                                } else {
                                    Button(onClick = onSetDefault, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.home_default_action))
                                    }
                                }
                            }

                            1 -> {
                                Title(R.string.onboarding_usage_title)
                                Body(R.string.onboarding_usage_body)
                                Spacer(Modifier.height(tokens.spaceXl))
                                if (usageOn) {
                                    Body(R.string.onboarding_usage_done)
                                } else {
                                    OutlinedButton(onClick = onOpenUsage, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.onboarding_usage_action))
                                    }
                                }
                            }

                            else -> {
                                Title(R.string.onboarding_layout_title)
                                Body(R.string.onboarding_layout_body)
                                Choice(
                                    R.string.settings_grid,
                                    GridPreset.entries,
                                    preset,
                                    label = { stringResource(it.labelRes()) },
                                    onSelect = onPreset,
                                )
                                Spacer(Modifier.height(tokens.spaceL))
                                Body(R.string.onboarding_arc_hint)
                                Spacer(Modifier.height(tokens.spaceM))
                                PracticeArea(practice) { }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(tokens.spaceXl))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // Google setup style: no Back on the first step, primary action at the end.
                    if (step > 0) TextButton(onClick = { onStep(step - 1) }) { Text(stringResource(R.string.onboarding_back)) }
                    Spacer(Modifier.weight(1f))
                    val next = { if (step < STEPS - 1) onStep(step + 1) else onFinish() }
                    // While the step's own button is still waiting, it stays the only filled one: "Skip" is secondary.
                    val pending = (step == 0 && !isDefault) || (step == 1 && !usageOn)
                    if (pending) {
                        TextButton(onClick = next) { Text(stringResource(R.string.onboarding_skip)) }
                    } else {
                        Button(onClick = next) {
                            Text(stringResource(if (step < STEPS - 1) R.string.onboarding_next else R.string.onboarding_start))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.headlineMedium)

@Composable
private fun Body(res: Int) =
    Text(
        stringResource(res),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = BlinkTheme.tokens.spaceS),
    )

private const val STEPS = 3
