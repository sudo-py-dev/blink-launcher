package com.blink.launcher.core.data.apps

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.iconpack.IconPackRepository
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.ShortcutKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private data class IconStyle(
    val shape: IconShape,
    val themed: Boolean,
    val pack: String? = null,
)

/**
 * Icons rendered once to bitmaps: adaptive icon → shape mask → themed monochrome (if on) →
 * work badge. LRU capped at 24 MB by byte size; cleared when the icon style changes.
 */
@Singleton
class IconCache
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val apps: AppsRepository,
        private val shortcuts: ShortcutsRepository,
        private val iconPacks: IconPackRepository,
        settings: SettingsRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val packageManager = context.packageManager
        private val densityDpi = context.resources.displayMetrics.densityDpi

        @Volatile
        private var style = IconStyle(IconShape.Squircle, themed = false)

        private val cache =
            object : LruCache<String, ImageBitmap>(MAX_BYTES) {
                override fun sizeOf(
                    key: String,
                    value: ImageBitmap,
                ) = value.width * value.height * BYTES_PER_PIXEL
            }

        init {
            scope.launch { apps.packageChanges.collect(::evict) }
            scope.launch {
                settings.settings
                    .map {
                        IconStyle(
                            it.iconShape,
                            it.themedIcons,
                            it.iconPack,
                        )
                    }.distinctUntilChanged()
                    .collect {
                        style = it
                        cache.evictAll()
                    }
            }
        }

        fun peek(
            key: AppKey,
            sizePx: Int,
        ): ImageBitmap? = cache.get(appKey(key, sizePx))

        suspend fun load(
            key: AppKey,
            sizePx: Int,
        ): ImageBitmap? =
            peek(key, sizePx) ?: withContext(Dispatchers.Default) {
                val info = apps.activityInfo(key) ?: return@withContext null
                val packIcon = style.pack?.let { iconPacks.drawableFor(it, info.componentName, densityDpi) }
                val icon =
                    if (packIcon !=
                        null
                    ) {
                        renderPack(packIcon, sizePx, info.user)
                    } else {
                        render(info.getIcon(densityDpi), sizePx, info.user)
                    }
                icon.also { cache.put(appKey(key, sizePx), it) }
            }

        fun peekShortcut(
            key: ShortcutKey,
            sizePx: Int,
        ): ImageBitmap? = cache.get(shortcutKey(key, sizePx))

        suspend fun loadShortcut(
            key: ShortcutKey,
            sizePx: Int,
        ): ImageBitmap? =
            peekShortcut(key, sizePx) ?: withContext(Dispatchers.Default) {
                val info = shortcuts.info(key) ?: shortcuts.resolvePinned(key) ?: return@withContext null
                val launcherApps = context.getSystemService(android.content.pm.LauncherApps::class.java)
                val drawable =
                    runCatching { launcherApps.getShortcutIconDrawable(info, densityDpi) }.getOrNull()
                        ?: return@withContext null
                render(drawable, sizePx, info.userHandle).also { cache.put(shortcutKey(key, sizePx), it) }
            }

        private fun render(
            drawable: Drawable,
            px: Int,
            user: UserHandle,
        ): ImageBitmap {
            val bitmap = createBitmap(px, px)
            val canvas = Canvas(bitmap)
            val mask = shapePath(style.shape, px.toFloat())
            canvas.clipPath(mask)
            if (drawable is AdaptiveIconDrawable) {
                // Layers are 108dp with the visible 72dp in the middle: draw them 50% larger, centred.
                val bleed = Rect(-px / 4, -px / 4, px + px / 4, px + px / 4)
                val mono = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) drawable.monochrome else null
                if (style.themed && mono != null) {
                    val (bg, fg) = themedColors()
                    canvas.drawColor(bg)
                    mono.mutate().setTint(fg)
                    mono.bounds = bleed
                    mono.draw(canvas)
                } else {
                    drawable.background?.let {
                        it.bounds = bleed
                        it.draw(canvas)
                    }
                    drawable.foreground?.let {
                        it.bounds = bleed
                        it.draw(canvas)
                    }
                }
            } else {
                // Legacy icon: on a light plate inside the shape.
                canvas.drawColor(android.graphics.Color.WHITE)
                val inset = (px * LEGACY_INSET).toInt()
                drawable.setBounds(inset, inset, px - inset, px - inset)
                drawable.draw(canvas)
            }
            val badged = packageManager.getUserBadgedIcon(bitmap.toDrawable(context.resources), user)
            val result =
                if (badged is BitmapDrawable &&
                    badged.bitmap === bitmap
                ) {
                    bitmap
                } else {
                    badged.toBitmap(px, px, Bitmap.Config.ARGB_8888)
                }
            return result.asImageBitmap()
        }

        /** Icon-pack icons come pre-shaped: drawn as they are, only badged for work. */
        private fun renderPack(
            drawable: Drawable,
            px: Int,
            user: UserHandle,
        ): ImageBitmap {
            val bitmap = drawable.toBitmap(px, px, Bitmap.Config.ARGB_8888)
            val badged = packageManager.getUserBadgedIcon(bitmap.toDrawable(context.resources), user)
            return (
                if (badged is BitmapDrawable &&
                    badged.bitmap === bitmap
                ) {
                    bitmap
                } else {
                    badged.toBitmap(px, px, Bitmap.Config.ARGB_8888)
                }
            ).asImageBitmap()
        }

        private fun themedColors(): Pair<Int, Int> {
            val night =
                context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
            return if (night) {
                context.getColor(android.R.color.system_neutral1_800) to
                    context.getColor(android.R.color.system_accent1_100)
            } else {
                context.getColor(android.R.color.system_accent1_100) to
                    context.getColor(android.R.color.system_accent1_700)
            }
        }

        private fun evict(packageName: String) {
            val prefixes = listOf("a:$packageName/", "s:$packageName:")
            cache
                .snapshot()
                .keys
                .filter { k -> prefixes.any(k::startsWith) }
                .forEach(cache::remove)
        }

        private fun appKey(
            key: AppKey,
            sizePx: Int,
        ) = "a:${key.flatten()}@$sizePx"

        private fun shortcutKey(
            key: ShortcutKey,
            sizePx: Int,
        ) = "s:${key.flatten()}@$sizePx"

        private companion object {
            const val MAX_BYTES = 24 * 1024 * 1024
            const val BYTES_PER_PIXEL = 4
            const val LEGACY_INSET = 0.18f
        }
    }

/** The three icon shapes. Squircle is a superellipse approximated with four cubics. */
internal fun shapePath(
    shape: IconShape,
    size: Float,
): Path =
    Path().apply {
        when (shape) {
            IconShape.Circle -> {
                addCircle(size / 2, size / 2, size / 2, Path.Direction.CW)
            }

            IconShape.RoundedSquare -> {
                addRoundRect(0f, 0f, size, size, size * 0.22f, size * 0.22f, Path.Direction.CW)
            }

            IconShape.Squircle -> {
                val c = size / 2
                val k = size * 0.5f * 0.92f // control-point pull: 1 = square, ~0.55 = circle
                moveTo(c, 0f)
                cubicTo(c + k, 0f, size, c - k, size, c)
                cubicTo(size, c + k, c + k, size, c, size)
                cubicTo(c - k, size, 0f, c + k, 0f, c)
                cubicTo(0f, c - k, c - k, 0f, c, 0f)
                close()
            }
        }
    }
