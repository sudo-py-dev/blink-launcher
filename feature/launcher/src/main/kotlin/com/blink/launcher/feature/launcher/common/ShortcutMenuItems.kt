package com.blink.launcher.feature.launcher.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.feature.launcher.R

/**
 * An app's own shortcuts at the top of its long-press menu, then a divider, as on Pixel.
 * Loaded when the menu opens; empty until Blink is the default home (no shortcut host permission).
 */
@Composable
fun ColumnScope.AppShortcutItems(
    key: AppKey,
    load: suspend (AppKey) -> List<AppShortcut>,
    onAddToHome: ((AppShortcut) -> Unit)? = null,
    onLaunch: (AppShortcut) -> Unit,
) {
    val shortcuts by produceState(emptyList<AppShortcut>(), key) { value = runCatching { load(key) }.getOrDefault(emptyList()) }
    shortcuts.forEach { s ->
        DropdownMenuItem(
            text = { Text(s.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { ShortcutIcon(s.key, 24.dp) },
            trailingIcon = {
                if (onAddToHome != null) {
                    IconButton(onClick = { onAddToHome(s) }) {
                        Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, stringResource(R.string.menu_add_to_home))
                    }
                }
            },
            onClick = { onLaunch(s) },
        )
    }
    if (shortcuts.isNotEmpty()) HorizontalDivider()
}
