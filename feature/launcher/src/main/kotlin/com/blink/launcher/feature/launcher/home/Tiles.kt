package com.blink.launcher.feature.launcher.home

import android.appwidget.AppWidgetHostView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.ShortcutIcon

/** White label with a soft shadow, readable on any wallpaper. */
@Composable
fun wallpaperLabelStyle(): TextStyle =
    MaterialTheme.typography.labelMedium.copy(
        color = Color.White,
        shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f),
        textAlign = TextAlign.Center,
    )

@Composable
fun NotificationDot(modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
}

@Composable
fun AppTile(
    app: App,
    dot: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    /** On a surface (an open folder) instead of the wallpaper: plain on-surface text, no shadow. */
    onSurface: Boolean = false,
) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            AppIcon(app.key, iconSize)
            if (dot) NotificationDot(Modifier.align(Alignment.TopEnd))
        }
        if (showLabel) {
            Text(
                app.label,
                style =
                    if (onSurface) {
                        MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        wallpaperLabelStyle()
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
fun ShortcutTile(
    item: HomeItem.Shortcut,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            ShortcutIcon(item.shortcut.key, iconSize)
            item.shortcut.appKey?.let { AppIcon(it, iconSize / 2.6f, Modifier.align(Alignment.BottomEnd)) }
        }
        Text(
            item.shortcut.shortLabel,
            style = wallpaperLabelStyle(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A folder as a 2×2 preview of its first apps. */
@Composable
fun FolderTile(
    folder: HomeItem.Folder,
    dots: Set<String>,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val tokens = BlinkTheme.tokens
    val hasDot = folder.apps.any { "${it.app.key.packageName}#${it.app.key.userSerial}" in dots }
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Column(
                Modifier
                    .size(iconSize)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f))
                    .padding(tokens.spaceXs),
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                folder.apps.take(4).chunked(2).forEach { row ->
                    Row(
                        Modifier.fillMaxSize().weight(1f),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        row.forEach { entry -> key(entry.id) { AppIcon(entry.app.key, iconSize / 2.6f) } }
                    }
                }
            }
            if (hasDot) NotificationDot(Modifier.align(Alignment.TopEnd))
        }
        Text(
            folder.title,
            style = wallpaperLabelStyle(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A hosted app widget; its views keep their own touch handling. */
@Composable
fun WidgetTile(
    item: HomeItem.Widget,
    widthDp: Float,
    heightDp: Float,
    modifier: Modifier = Modifier,
) {
    val bridge = LocalWidgetBridge.current ?: return
    key(item.appWidgetId) {
        AndroidView(
            factory = { context -> bridge.create(context, item.appWidgetId) ?: FrameLayout(context) },
            update = { view ->
                // Only when the size really changed: every report makes the widget's app redraw it,
                // and reporting on each recomposition made widgets flash.
                val size = widthDp to heightDp
                if (view is AppWidgetHostView && view.tag != size) {
                    view.tag = size
                    bridge.report(view, widthDp, heightDp)
                }
            },
            modifier = modifier.fillMaxSize(),
        )
    }
}
