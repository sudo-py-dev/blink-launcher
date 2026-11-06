package com.blink.launcher.core.data.apps

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
import androidx.core.graphics.get
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.iconpack.IconPackRepository
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.IconLook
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
    val look: IconLook,
    val pack: String? = null,
)

/**
 * Icons rendered once to bitmaps: adaptive icon → shape mask → icon style (themed, pastel, dark,
 * grayscale) → work badge. LRU capped at 24 MB by byte size; cleared when the icon style changes.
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
        private var style = IconStyle(IconShape.Squircle, IconLook.Original)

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
                            it.iconStyle,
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
                // An app with broken icon resources (or one uninstalled mid-way) shows no icon, not a crash.
                runCatching {
                    val packIcon = style.pack?.let { iconPacks.drawableFor(it, info.componentName, densityDpi) }
                    if (packIcon != null) renderPack(packIcon, sizePx, info.user) else render(info.getIcon(densityDpi), sizePx, info.user)
                }.getOrNull()?.also { cache.put(appKey(key, sizePx), it) }
            }

        /**
         * [key]'s icon in another style, for the style picker's previews. Not cached, so browsing
         * styles never pushes real icons out of the cache.
         */
        suspend fun preview(
            key: AppKey,
            sizePx: Int,
            look: IconLook,
            pack: String?,
        ): ImageBitmap? =
            withContext(Dispatchers.Default) {
                val info = apps.activityInfo(key) ?: return@withContext null
                runCatching {
                    val packIcon = pack?.let { iconPacks.drawableFor(it, info.componentName, densityDpi) }
                    if (packIcon != null) {
                        renderPack(packIcon, sizePx, info.user)
                    } else {
                        render(info.getIcon(densityDpi), sizePx, info.user, style.copy(look = look, pack = null))
                    }
                }.getOrNull()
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
                runCatching { render(drawable, sizePx, info.userHandle) }.getOrNull()?.also { cache.put(shortcutKey(key, sizePx), it) }
            }

        private fun render(
            drawable: Drawable,
            px: Int,
            user: UserHandle,
            with: IconStyle = style,
        ): ImageBitmap {
            val bitmap = createBitmap(px, px)
            val canvas = Canvas(bitmap)
            val mask = shapePath(with.shape, px.toFloat())
            canvas.clipPath(mask)
            val look = with.look
            if (drawable is AdaptiveIconDrawable) {
                // Layers are 108dp with the visible 72dp in the middle: draw them 50% larger, centred.
                val bleed = Rect(-px / 4, -px / 4, px + px / 4, px + px / 4)
                if (look == IconLook.Themed || look == IconLook.Pastel || look == IconLook.Dark) {
                    val (bg, fg) = colorsFor(look, drawable)
                    canvas.drawColor(bg)
                    // The app's own monochrome glyph, or the silhouette of its foreground layer.
                    val mono = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) drawable.monochrome else null
                    val glyph =
                        mono?.mutate() ?: drawable.foreground
                            ?.constantState
                            ?.newDrawable()
                            ?.mutate()
                    glyph?.let {
                        it.colorFilter = PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN)
                        it.bounds = bleed
                        it.draw(canvas)
                    }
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
                // Legacy icon on a plate inside the shape: white, or the style's colour (icon in grey).
                val tinted = look == IconLook.Themed || look == IconLook.Pastel || look == IconLook.Dark
                canvas.drawColor(if (tinted) colorsFor(look, drawable).first else android.graphics.Color.WHITE)
                val inset = (px * LEGACY_INSET).toInt()
                drawable.mutate().setBounds(inset, inset, px - inset, px - inset)
                if (tinted) drawable.colorFilter = grayscale()
                drawable.draw(canvas)
                drawable.colorFilter = null
            }
            if (look == IconLook.Grayscale) desaturate(bitmap)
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

        /** Background and glyph colours of a tinted style. */
        private fun colorsFor(
            look: IconLook,
            drawable: Drawable,
        ): Pair<Int, Int> =
            when (look) {
                IconLook.Dark -> {
                    DARK_PLATE to DARK_GLYPH
                }

                IconLook.Pastel -> {
                    // A soft plate in the app's own hue, the glyph a deep shade of it.
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(dominantColor(drawable), hsv)
                    val plate = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 0.45f).coerceAtMost(0.35f), 0.97f))
                    val glyph = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceAtLeast(0.55f), 0.42f))
                    plate to glyph
                }

                else -> {
                    themedColors()
                }
            }

        /** The average colour of the icon's opaque pixels, from an 8×8 render. */
        private fun dominantColor(drawable: Drawable): Int {
            val small = createBitmap(SAMPLE, SAMPLE)
            val c = Canvas(small)
            if (drawable is AdaptiveIconDrawable) {
                val bleed = Rect(-SAMPLE / 4, -SAMPLE / 4, SAMPLE + SAMPLE / 4, SAMPLE + SAMPLE / 4)
                listOfNotNull(drawable.background, drawable.foreground).forEach {
                    val d = it.constantState?.newDrawable() ?: it
                    d.bounds = bleed
                    d.draw(c)
                }
            } else {
                val d = drawable.constantState?.newDrawable() ?: drawable
                d.setBounds(0, 0, SAMPLE, SAMPLE)
                d.draw(c)
            }
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0
            for (y in 0 until SAMPLE) {
                for (x in 0 until SAMPLE) {
                    val p = small[x, y]
                    if (android.graphics.Color.alpha(p) < OPAQUE) continue
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(p, hsv)
                    // Near-white and near-black pixels say little about the brand colour.
                    if (hsv[1] < 0.15f && (hsv[2] > 0.9f || hsv[2] < 0.15f)) continue
                    r += android.graphics.Color.red(p)
                    g += android.graphics.Color.green(p)
                    b += android.graphics.Color.blue(p)
                    n++
                }
            }
            small.recycle()
            if (n == 0) return FALLBACK_HUE
            return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        }

        private fun grayscale() = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

        private fun desaturate(bitmap: Bitmap) {
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            Canvas(bitmap).drawBitmap(copy, 0f, 0f, Paint().apply { colorFilter = grayscale() })
            copy.recycle()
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
            const val SAMPLE = 8
            const val OPAQUE = 200
            const val DARK_PLATE = 0xFF1F1F1F.toInt()
            const val DARK_GLYPH = 0xFFE3E3E3.toInt()
            const val FALLBACK_HUE = 0xFF4285F4.toInt()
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
