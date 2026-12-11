package com.blink.launcher.feature.launcher.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.data.apps.IconCache
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.ui.GoogleColors

/** Contact photo loader for person suggestions; null in previews (initials are drawn instead). */
val LocalContactPhotos = staticCompositionLocalOf<(suspend (String) -> androidx.compose.ui.graphics.ImageBitmap?)?> { null }

/** Installed messenger apps, for the badge on a "chat with" person suggestion. */
val LocalMessengerApps = staticCompositionLocalOf<Map<com.blink.launcher.core.model.Messenger, AppKey>> { emptyMap() }

/** Null in previews and tests: icons then render as empty space. */
val LocalIconCache = staticCompositionLocalOf<IconCache?> { null }

/** Decorative: the row or button around it carries the app's name. */
@Composable
fun AppIcon(
    key: AppKey,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val cache = LocalIconCache.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = rememberIconBitmap(cache, key, px, { cache?.peek(key, px) }) { cache?.load(key, px) }
    val image = bitmap
    if (image != null) {
        Image(bitmap = image, contentDescription = null, modifier = modifier.size(size))
    } else if (cache == null) {
        // Previews and screenshot tests have no icon cache: a colored disc stands in for the icon.
        Box(modifier.size(size).clip(CircleShape).background(GoogleColors.accentFor(key.packageName)))
    } else {
        Box(modifier.size(size))
    }
}

/** A shortcut's own icon (pinned or published), drawn with the same shape as app icons. */
@Composable
fun ShortcutIcon(
    key: com.blink.launcher.core.model.ShortcutKey,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val cache = LocalIconCache.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = rememberIconBitmap(cache, key, px, { cache?.peekShortcut(key, px) }) { cache?.loadShortcut(key, px) }
    val image = bitmap
    if (image != null) {
        Image(bitmap = image, contentDescription = null, modifier = modifier.size(size))
    } else {
        Box(modifier.size(size))
    }
}

/** Reused search rows must discard the previous identity's bitmap, including in-flight loads. */
@Composable
internal fun rememberIconBitmap(
    cache: IconCache?,
    identity: Any,
    sizePx: Int,
    peek: () -> ImageBitmap?,
    load: suspend () -> ImageBitmap?,
): ImageBitmap? {
    // While a new size loads (the drawer grid resizing as the keyboard slides in), keep drawing the
    // last bitmap scaled instead of a blank box, so icons never flash.
    val last = remember(cache, identity) { arrayOfNulls<ImageBitmap>(1) }
    // A package update or style change drops cached icons; reload then (a still-cached one is a peek).
    val generation = cache?.generation?.collectAsStateWithLifecycle()?.value ?: 0
    val current =
        key(cache, identity, sizePx, generation) {
            val bitmap by produceState(peek()) {
                if (value == null) value = load()
            }
            bitmap
        }
    if (current != null) last[0] = current
    return current ?: last[0]
}
