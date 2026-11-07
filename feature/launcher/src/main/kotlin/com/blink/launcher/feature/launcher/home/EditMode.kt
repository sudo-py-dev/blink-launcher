package com.blink.launcher.feature.launcher.home

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.WidgetProvider
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R

/** Edit mode's bar: widgets, wallpaper, theme, settings, done. Replaces the dock while editing, keeping home calm. */
@Composable
fun EditToolbar(
    onWidgets: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onTheme: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val wallpaperTitle = stringResource(R.string.edit_wallpaper)
    Row(
        modifier.fillMaxWidth().padding(vertical = BlinkTheme.tokens.spaceM),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        ToolbarButton(Icons.Rounded.Widgets, stringResource(R.string.edit_widgets), onWidgets)
        ToolbarButton(Icons.Rounded.Wallpaper, wallpaperTitle) {
            runCatching {
                context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), wallpaperTitle),
                )
            }
        }
        if (onTheme != null) ToolbarButton(Icons.Rounded.Palette, stringResource(R.string.edit_theme), onTheme)
        ToolbarButton(Icons.Rounded.Settings, stringResource(R.string.edit_settings), onSettings)
        ToolbarButton(Icons.Rounded.Check, stringResource(R.string.edit_done), onDone)
    }
}

/** Icon over a short label, so four actions fit on a phone-width bar. */
@Composable
private fun ToolbarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp),
        ) { Icon(icon, contentDescription = label) }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Every widget installed apps offer, grouped by app, with previews. Tap one to add it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPicker(
    providers: suspend () -> List<WidgetProvider>,
    preview: suspend (WidgetProvider, Int) -> ImageBitmap?,
    onPick: (WidgetProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list by produceState<List<WidgetProvider>?>(null) { value = providers() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Text(
            stringResource(R.string.edit_widgets),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL),
        )
        val groups = list.orEmpty().groupBy { it.appLabel }
        LazyColumn(Modifier.fillMaxWidth().padding(bottom = BlinkTheme.tokens.spaceXl)) {
            groups.forEach { (app, widgets) ->
                item(key = "h-$app") {
                    Text(
                        app,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = BlinkTheme.tokens.spaceL, top = BlinkTheme.tokens.spaceL),
                    )
                }
                items(widgets, key = { "${it.provider}#${it.userSerial}" }) { w -> WidgetRow(w, preview) { onPick(w) } }
            }
        }
    }
}

@Composable
private fun WidgetRow(
    provider: WidgetProvider,
    preview: suspend (WidgetProvider, Int) -> ImageBitmap?,
    onClick: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    val px = with(LocalDensity.current) { PREVIEW.roundToPx() }
    val image by produceState<ImageBitmap?>(null, provider) { value = preview(provider, px) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                onClick = onClick,
            ).padding(horizontal = tokens.spaceL, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(PREVIEW).clip(RoundedCornerShape(tokens.radiusS)), contentAlignment = Alignment.Center) {
            image?.let { Image(it, contentDescription = null) }
        }
        Spacer(Modifier.width(tokens.spaceL))
        Column {
            Text(provider.label, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.widget_size, provider.spanX, provider.spanY),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val PREVIEW = 96.dp
