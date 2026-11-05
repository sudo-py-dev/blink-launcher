package com.blink.launcher.feature.launcher.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.settings.Choice
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import com.blink.launcher.feature.launcher.settings.labelRes

/** Three steps: default home, usage access (optional), layout preset — then a hint for the arc. */
@Composable
fun OnboardingScreen(vm: SettingsViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var preset by rememberSaveable { mutableStateOf(GridPreset.Standard) }
    var isDefault by rememberSaveable { mutableStateOf(vm.isDefaultHome()) }
    val context = LocalContext.current
    val roleLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isDefault =
                vm.isDefaultHome()
        }
    LifecycleResumeEffect(Unit) {
        isDefault = vm.isDefaultHome()
        onPauseOrDispose { }
    }
    val tokens = BlinkTheme.tokens

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(tokens.spaceXl),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Text(
                stringResource(R.string.onboarding_step, step + 1, STEPS),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(tokens.spaceS))
            when (step) {
                0 -> {
                    Title(R.string.onboarding_home_title)
                    Body(R.string.onboarding_home_body)
                    Spacer(Modifier.height(tokens.spaceXl))
                    if (isDefault) {
                        Body(R.string.onboarding_home_done)
                    } else {
                        Button(
                            onClick = { vm.requestDefaultHomeIntent()?.let(roleLauncher::launch) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.home_default_action))
                        }
                    }
                }

                1 -> {
                    Title(R.string.onboarding_usage_title)
                    Body(R.string.onboarding_usage_body)
                    Spacer(Modifier.height(tokens.spaceXl))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.onboarding_usage_action)) }
                }

                else -> {
                    Title(R.string.onboarding_layout_title)
                    Body(R.string.onboarding_layout_body)
                    Choice(R.string.settings_grid, GridPreset.entries, preset, label = {
                        stringResource(
                            it.labelRes(),
                        )
                    }, onSelect = {
                        preset =
                            it
                    })
                    Spacer(Modifier.height(tokens.spaceL))
                    Body(R.string.onboarding_arc_hint)
                    Spacer(Modifier.height(tokens.spaceM))
                    val practice by vm.practiceSlots.collectAsStateWithLifecycle()
                    PracticeArea(practice) { }
                }
            }
            Spacer(Modifier.height(tokens.spaceXl))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    if (step >
                        0
                    ) {
                        step--
                    }
                }, enabled = step > 0) { Text(stringResource(R.string.onboarding_back)) }
                Button(onClick = { if (step < STEPS - 1) step++ else vm.completeOnboarding(preset) }) {
                    Text(stringResource(if (step < STEPS - 1) R.string.onboarding_next else R.string.onboarding_start))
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
