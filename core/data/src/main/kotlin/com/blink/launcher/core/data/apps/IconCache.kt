package com.blink.launcher.core.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

        private val launcherApps = context.getSystemService(LauncherApps::class.java)

        /** Android's stand-in icon, returned when an app's own icon can't be read (e.g. mid-update). */
        private val defaultIconState by lazy { runCatching { packageManager.defaultActivityIcon.constantState }.getOrNull() }

        private val _generation = MutableStateFlow(0)

        /** Bumped whenever cached icons are dropped, so shown icons reload. */
        val generation: StateFlow<Int> = _generation.asStateFlow()

        /**
         * Guards [style], the cache and [generation] together: an icon drawn before a style
         * change or an app update is still returned once, but never cached after the drop.
         * Declared before `init`, whose coroutines use it.
         */
        private val lock = Any()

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
                        synchronized(lock) {
                            style = it
                            cache.evictAll()
                            _generation.value++
                        }
                    }
            }
        }

        private fun current(): Pair<Int, IconStyle> = synchronized(lock) { _generation.value to style }

        private fun putIfCurrent(
            key: String,
            bitmap: ImageBitmap,
            generation: Int,
        ) = synchronized(lock) {
            if (_generation.value == generation) cache.put(key, bitmap)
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
                val (generation, with) = current()
                val info = apps.activityInfo(key) ?: return@withContext null
                // An app with broken icon resources (or one uninstalled mid-way) shows no icon, not a crash.
                runCatching {
                    val packIcon = with.pack?.let { iconPacks.drawableFor(it, info.componentName, densityDpi) }
                    if (packIcon != null) {
                        renderPack(packIcon, sizePx, info.user) to true
                    } else {
                        val (icon, real) = appIcon(info)
                        render(icon, sizePx, info.user, with) to real
                    }
                }.getOrNull()
                    ?.also { (bitmap, real) -> if (real) putIfCurrent(appKey(key, sizePx), bitmap, generation) }
                    ?.first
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
                        render(appIcon(info).first, sizePx, info.user, style.copy(look = look, pack = null))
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
                val (generation, with) = current()
                val info = shortcuts.info(key) ?: shortcuts.resolvePinned(key) ?: return@withContext null
                val launcherApps = context.getSystemService(android.content.pm.LauncherApps::class.java)
                val drawable =
                    runCatching { launcherApps.getShortcutIconDrawable(info, densityDpi) }.getOrNull()
                        ?: return@withContext null
                runCatching { render(drawable, sizePx, info.userHandle, with) }
                    .getOrNull()
                    ?.also { putIfCurrent(shortcutKey(key, sizePx), it, generation) }
            }

        /**
         * [info]'s icon, and whether it is the app's own. An app that declares an icon but comes back
         * with Android's default one was read from a stale info (its APK just replaced) or mid-update:
         * ask the system for a fresh info, and if that fails too, report it so it isn't cached.
         */
        private fun appIcon(info: LauncherActivityInfo): Pair<Drawable, Boolean> {
            val icon = info.getIcon(densityDpi)
            if (!isDefaultIcon(icon) || !declaresIcon(info)) return icon to true
            val fresh =
                runCatching {
                    val intent =
                        Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(info.componentName)
                    launcherApps.resolveActivity(intent, info.user)?.getIcon(densityDpi)
                }.getOrNull()
            return if (fresh != null && !isDefaultIcon(fresh)) fresh to true else icon to false
        }

        private fun isDefaultIcon(icon: Drawable): Boolean {
            val default = defaultIconState ?: return false
            return icon.constantState === default
        }

        private fun declaresIcon(info: LauncherActivityInfo): Boolean = info.activityInfo.icon != 0 || info.applicationInfo.icon != 0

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
                    // The app's own monochrome glyph, else the silhouette of its foreground layer,
                    // skipping a layer that fills the icon, whose silhouette would be a blank square.
                    val mono = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) drawable.monochrome else null
                    val glyph =
                        listOf(mono, drawable.foreground)
                            .firstNotNullOfOrNull { layer ->
                                layer
                                    ?.constantState
                                    ?.newDrawable()
                                    ?.mutate()
                                    ?.takeUnless(::fillsIcon)
                            }
                    if (glyph != null) {
                        glyph.colorFilter = PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN)
                        glyph.bounds = bleed
                        glyph.draw(canvas)
                    } else {
                        canvas.drawBitmap(contrastGlyph(drawable, px, bleed, fg), 0f, 0f, null)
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
                // Legacy icon on a plate inside the shape: white, or in a tinted style the style's
                // colours with the icon reduced to a glyph (its own backdrop dropped, not drawn grey).
                val tinted = look == IconLook.Themed || look == IconLook.Pastel || look == IconLook.Dark
                val inset = (px * LEGACY_INSET).toInt()
                val box = Rect(inset, inset, px - inset, px - inset)
                if (tinted) {
                    val (bg, fg) = colorsFor(look, drawable)
                    canvas.drawColor(bg)
                    canvas.drawBitmap(contrastGlyph(drawable, px, box, fg), 0f, 0f, null)
                } else {
                    canvas.drawColor(android.graphics.Color.WHITE)
                    drawable.mutate().bounds = box
                    drawable.draw(canvas)
                }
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

        private fun luma(c: Int) =
            0.299f * android.graphics.Color.red(c) + 0.587f * android.graphics.Color.green(c) + 0.114f * android.graphics.Color.blue(c)

        private fun colorDistance(
            a: Int,
            b: Int,
        ): Float {
            val dr = android.graphics.Color.red(a) - android.graphics.Color.red(b)
            val dg = android.graphics.Color.green(a) - android.graphics.Color.green(b)
            val db = android.graphics.Color.blue(a) - android.graphics.Color.blue(b)
            return kotlin.math.sqrt((dr * dr + dg * dg + db * db) / 3f)
        }

        /** Whether [layer] covers most of the visible icon, so its silhouette carries no shape. */
        private fun fillsIcon(layer: Drawable): Boolean {
            val small = createBitmap(SAMPLE * 2, SAMPLE * 2)
            val n = small.width
            layer.bounds = Rect(-n / 4, -n / 4, n + n / 4, n + n / 4)
            layer.draw(Canvas(small))
            var opaque = 0
            for (y in 0 until n) for (x in 0 until n) if (android.graphics.Color.alpha(small[x, y]) >= OPAQUE) opaque++
            small.recycle()
            return opaque > n * n * FILLED_FRACTION
        }

        /**
         * A one-colour glyph from a full-colour icon: the icon drawn into [bounds], with every pixel
         * close to the icon's backdrop colour dropped and the rest painted [color]. Used where the
         * icon has no monochrome layer and no usable silhouette.
         */
        private fun contrastGlyph(
            drawable: Drawable,
            px: Int,
            bounds: Rect,
            color: Int,
        ): Bitmap {
            val bitmap = createBitmap(px, px)
            val canvas = Canvas(bitmap)
            val layers = if (drawable is AdaptiveIconDrawable) listOfNotNull(drawable.background, drawable.foreground) else listOf(drawable)
            layers.forEach {
                val d = it.constantState?.newDrawable()?.mutate() ?: it
                d.bounds = bounds
                d.draw(canvas)
            }
            val pixels = IntArray(px * px)
            bitmap.getPixels(pixels, 0, px, 0, 0, px, px)
            val backdrop = backdropColor(pixels, px, bounds)
            val rgb = color and 0xFFFFFF
            if (backdrop == null) {
                for (i in pixels.indices) pixels[i] = (pixels[i] and ALPHA_MASK) or rgb
            } else {
                // Keep only the side of the backdrop the drawing is on (a dark lens on a silver
                // plate, not the plate's own shine), so the glyph keeps its holes and highlights.
                val bgLuma = luma(backdrop)
                var darker = 0f
                var lighter = 0f
                val strength = FloatArray(pixels.size)
                val signs = ByteArray(pixels.size)
                val lift = FloatArray(pixels.size)
                for (i in pixels.indices) {
                    val p = pixels[i]
                    if (android.graphics.Color.alpha(p) < OPAQUE) continue
                    val k = ((colorDistance(p, backdrop) - CONTRAST_FLOOR) / CONTRAST_RAMP).coerceIn(0f, 1f)
                    if (k == 0f) continue
                    val dl = luma(p) - bgLuma
                    strength[i] = k
                    lift[i] = kotlin.math.abs(dl)
                    signs[i] =
                        when {
                            dl < -CONTRAST_FLOOR -> -1
                            dl > CONTRAST_FLOOR -> 1
                            else -> 0 // A change of hue, not of light: part of the drawing either way.
                        }
                    if (signs[i] < 0) {
                        darker += k
                    } else if (signs[i] > 0) {
                        lighter += k
                    }
                }
                val keepSign: Byte = if (darker >= lighter) -1 else 1
                // Shaded by how far each pixel is from the plate, so a black lens inside a grey ring
                // keeps its rings instead of merging into one disc.
                var deepest = 0f
                for (i in pixels.indices) if (signs[i] == keepSign) deepest = maxOf(deepest, lift[i])
                val range = (deepest - CONTRAST_FLOOR).coerceAtLeast(1f)
                for (i in pixels.indices) {
                    val keep =
                        when (signs[i]) {
                            0.toByte() -> strength[i]
                            keepSign -> strength[i] * (MIN_SHADE + (1f - MIN_SHADE) * ((lift[i] - CONTRAST_FLOOR) / range).coerceIn(0f, 1f))
                            else -> 0f
                        }
                    pixels[i] = ((android.graphics.Color.alpha(pixels[i]) * keep).toInt() shl 24) or rgb
                }
            }
            bitmap.setPixels(pixels, 0, px, 0, 0, px, px)
            return bitmap
        }

        /**
         * The commonest opaque colour on a ring just inside the visible part of [bounds] (the
         * icon's plate), or null when that ring is mostly transparent (the icon has no plate).
         */
        private fun backdropColor(
            pixels: IntArray,
            px: Int,
            bounds: Rect,
        ): Int? {
            val left = maxOf(bounds.left, 0)
            val top = maxOf(bounds.top, 0)
            val right = minOf(bounds.right, px) - 1
            val bottom = minOf(bounds.bottom, px) - 1
            val inset = ((right - left) * RING_INSET).toInt()
            val (l, t, r, b) = listOf(left + inset, top + inset, right - inset, bottom - inset)
            val counts = HashMap<Int, Int>()
            var samples = 0

            fun sample(
                x: Int,
                y: Int,
            ) {
                samples++
                val p = pixels[y * px + x]
                if (android.graphics.Color.alpha(p) < OPAQUE) return
                // Quantised to 5 bits a channel, so gradients and anti-aliasing still vote together.
                val key = p and 0xF8F8F8
                counts[key] = (counts[key] ?: 0) + 1
            }
            val step = maxOf(1, (r - l) / RING_SAMPLES)
            for (x in l..r step step) {
                sample(x, t)
                sample(x, b)
            }
            for (y in t..b step step) {
                sample(l, y)
                sample(r, y)
            }
            val opaque = counts.values.sum()
            if (opaque < samples / 2) return null
            return counts.maxByOrNull { it.value }?.key?.let { it or 0xFF000000.toInt() }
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
            synchronized(lock) {
                cache
                    .snapshot()
                    .keys
                    .filter { k -> prefixes.any(k::startsWith) }
                    .forEach(cache::remove)
                _generation.value++
            }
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
            const val FILLED_FRACTION = 0.5f
            const val ALPHA_MASK = 0xFF000000.toInt()
            const val MIN_SHADE = 0.35f
            const val CONTRAST_FLOOR = 28f
            const val CONTRAST_RAMP = 48f
            const val RING_INSET = 0.08f
            const val RING_SAMPLES = 24
            const val DARK_PLATE = 0xFF1F1F1F.toInt()
            const val DARK_GLYPH = 0xFFE3E3E3.toInt()
            const val FALLBACK_HUE = 0xFF4285F4.toInt()
        }
    }

/** The three icon shapes. Squircle is a superellipse approximated with four cubics. */
private fun shapePath(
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
