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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.sharedAxisByDepth
import com.blink.launcher.feature.launcher.settings.Choice
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import com.blink.launcher.feature.launcher.settings.labelRes
import kotlinx.collections.immutable.ImmutableList

/** Five steps: default home, usage access and digital assistant (both optional), app drawer, layout preset — then a try of the arc. */
@Composable
fun OnboardingScreen(vm: SettingsViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var preset by rememberSaveable { mutableStateOf(GridPreset.Standard) }
    var drawer by rememberSaveable(stateSaver = DrawerChoices.Saver) { mutableStateOf(DrawerChoices()) }
    var isDefault by rememberSaveable { mutableStateOf(vm.isDefaultHome()) }
    var usageOn by rememberSaveable { mutableStateOf(vm.usageAccessGranted()) }
    var assistantOn by rememberSaveable { mutableStateOf(vm.isDefaultAssistant()) }
    val context = LocalContext.current
    val roleLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isDefault = vm.isDefaultHome()
        }
    LifecycleResumeEffect(Unit) {
        isDefault = vm.isDefaultHome()
        usageOn = vm.usageAccessGranted()
        assistantOn = vm.isDefaultAssistant()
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
        assistantOn = assistantOn,
        onOpenAssistant = {
            // The phone's "Digital assistant app" page; the default apps list where it has none.
            vm.assistantSettingsIntents().firstNotNullOfOrNull { intent ->
                runCatching { context.startActivity(intent) }.getOrNull()
            }
        },
        onFinish = { vm.completeOnboarding(preset, drawer.layout, drawer.keyboard, drawer.suggestions) },
        drawer = drawer,
        onDrawer = { drawer = it },
    )
}

/** The app drawer choices asked during onboarding; the same switches live in Settings → Home. */
data class DrawerChoices(
    val layout: DrawerLayout = DrawerLayout.List,
    val keyboard: Boolean = true,
    val suggestions: Boolean = true,
) {
    companion object {
        val Saver =
            listSaver<DrawerChoices, Any>(
                save = { listOf(it.layout.name, it.keyboard, it.suggestions) },
                restore = { DrawerChoices(DrawerLayout.valueOf(it[0] as String), it[1] as Boolean, it[2] as Boolean) },
            )
    }
}

/** Stateless onboarding, one step at a time: the step starts at the top, its buttons sit at the bottom. */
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
    drawer: DrawerChoices = DrawerChoices(),
    onDrawer: (DrawerChoices) -> Unit = {},
    assistantOn: Boolean = false,
    onOpenAssistant: () -> Unit = {},
) {
    val tokens = BlinkTheme.tokens
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Surface(Modifier.fillMaxSize()) {
        // Edge to edge and scrollable on small screens; the actions stay at the bottom for one-hand reach.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .safeDrawingPadding()
                    .padding(tokens.spaceXl),
                verticalArrangement = Arrangement.SpaceBetween,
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
                                    2 -> Icons.Rounded.Mic
                                    3 -> Icons.Rounded.Apps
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

                            2 -> {
                                Title(R.string.onboarding_assistant_title)
                                Body(R.string.onboarding_assistant_body)
                                Spacer(Modifier.height(tokens.spaceXl))
                                if (assistantOn) {
                                    Body(R.string.onboarding_assistant_done)
                                } else {
                                    Body(R.string.onboarding_assistant_how)
                                    Spacer(Modifier.height(tokens.spaceL))
                                    OutlinedButton(onClick = onOpenAssistant, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.onboarding_assistant_action))
                                    }
                                }
                            }

                            3 -> {
                                Title(R.string.onboarding_drawer_title)
                                Body(R.string.onboarding_drawer_body)
                                Spacer(Modifier.height(tokens.spaceL))
                                Choice(
                                    R.string.settings_drawer_layout,
                                    DrawerLayout.entries,
                                    drawer.layout,
                                    label = { stringResource(it.drawerLabelRes()) },
                                    onSelect = { onDrawer(drawer.copy(layout = it)) },
                                )
                                SwitchLine(R.string.settings_keyboard_on_open, R.string.settings_keyboard_on_open_hint, drawer.keyboard) {
                                    onDrawer(drawer.copy(keyboard = it))
                                }
                                SwitchLine(
                                    R.string.settings_drawer_suggestions,
                                    R.string.settings_drawer_suggestions_hint,
                                    drawer.suggestions,
                                ) { onDrawer(drawer.copy(suggestions = it)) }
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
                Row(Modifier.fillMaxWidth().padding(top = tokens.spaceXl), verticalAlignment = Alignment.CenterVertically) {
                    // Google setup style: no Back on the first step, primary action at the end.
                    if (step > 0) TextButton(onClick = { onStep(step - 1) }) { Text(stringResource(R.string.onboarding_back)) }
                    Spacer(Modifier.weight(1f))
                    val next = { if (step < STEPS - 1) onStep(step + 1) else onFinish() }
                    // While the step's own button is still waiting, it stays the only filled one: "Skip" is secondary.
                    val pending = (step == 0 && !isDefault) || (step == 1 && !usageOn) || (step == 2 && !assistantOn)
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

@Composable
private fun SwitchLine(
    title: Int,
    hint: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = BlinkTheme.tokens.spaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = BlinkTheme.tokens.spaceM))
    }
}

private fun DrawerLayout.drawerLabelRes(): Int =
    when (this) {
        DrawerLayout.List -> R.string.layout_list
        DrawerLayout.Grid -> R.string.layout_grid
        DrawerLayout.Pages -> R.string.layout_pages
    }

private const val STEPS = 5
