package com.blink.launcher.feature.launcher.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.FolderEntry
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppShortcutItems
import com.blink.launcher.feature.launcher.common.BlinkMotion
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.coroutines.launch

/** An open folder: rename inline, launch, or take apps out. Expands from the folder with a spring. */
@Composable
fun FolderOverlay(
    folder: HomeItem.Folder,
    dots: Set<String>,
    shortcutsFor: suspend (App) -> List<AppShortcut>,
    onAction: (HomeAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(folder.id) { mutableStateOf(folder.title) }
    val scale = remember { Animatable(FROM_SCALE) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium))
    }

    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    // Shrinks back and fades before it goes, instead of vanishing.
    fun close() {
        if (closing) return
        closing = true
        if (title.isNotBlank() && title != folder.title) onAction(HomeAction.RenameFolder(folder.id, title))
        scope.launch {
            scale.animateTo(FROM_SCALE, tween(CLOSE_MS, easing = BlinkMotion.Accelerate))
            onDismiss()
        }
    }
    BackHandler { close() }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = ((scale.value - FROM_SCALE) / (1 - FROM_SCALE)).coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::close,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            Modifier
                .padding(BlinkTheme.tokens.spaceXl)
                .widthIn(max = 360.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = ((scale.value - FROM_SCALE) / (1 - FROM_SCALE)).coerceIn(0f, 1f)
                }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        ) {
            Column(Modifier.padding(BlinkTheme.tokens.spaceL)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(onDone = {
                            if (title.isNotBlank()) onAction(HomeAction.RenameFolder(folder.id, title))
                        }),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(COLUMNS),
                    modifier = Modifier.heightIn(max = 420.dp).padding(top = BlinkTheme.tokens.spaceS),
                ) {
                    items(folder.apps, key = { it.id }) { entry -> FolderApp(entry, dots, shortcutsFor, onAction) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderApp(
    entry: FolderEntry,
    dots: Set<String>,
    shortcutsFor: suspend (App) -> List<AppShortcut>,
    onAction: (HomeAction) -> Unit,
) {
    val tracker = rememberLaunchOriginTracker()
    val haptics = rememberBlinkHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    Box(Modifier.aspectRatio(0.85f).trackLaunchOrigin(tracker)) {
        Box(
            Modifier
                .fillMaxSize()
                .combinedClickable(
                    onClick = { onAction(HomeAction.Launch(entry.app, tracker.origin(), LaunchSource.Dock)) },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                ),
        ) {
            AppTile(
                entry.app,
                dot = "${entry.app.key.packageName}#${entry.app.key.userSerial}" in dots,
                iconSize = BlinkTheme.tokens.iconM,
                onSurface = true,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            AppShortcutItems(entry.app.key, { shortcutsFor(entry.app) }) { s ->
                menuOpen = false
                onAction(HomeAction.LaunchShortcut(s, tracker.origin()))
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.menu_remove_from_folder)) }, leadingIcon = {
                Icon(Icons.Rounded.FolderOff, contentDescription = null)
            }, onClick = {
                menuOpen = false
                onAction(HomeAction.RemoveFromFolder(entry.id))
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.menu_app_info)) }, leadingIcon = {
                Icon(Icons.Rounded.Info, contentDescription = null)
            }, onClick = {
                menuOpen = false
                onAction(HomeAction.AppInfo(entry.app, tracker.origin()))
            })
        }
    }
}

private const val COLUMNS = 4
private const val FROM_SCALE = 0.6f
private const val CLOSE_MS = 160
