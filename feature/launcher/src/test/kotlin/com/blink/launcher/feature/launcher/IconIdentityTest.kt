package com.blink.launcher.feature.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.ShortcutKey
import com.blink.launcher.feature.launcher.common.rememberIconBitmap
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertNull
import kotlin.test.assertSame

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconIdentityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun changingAppInReusedSearchRowLoadsItsOwnIcon() {
        val previous = ImageBitmap(2, 2)
        val camera = ImageBitmap(3, 3)
        var identity by mutableStateOf(AppKey("previous", "Main", 0))
        var shown: ImageBitmap? = null
        compose.setContent {
            val requested = identity
            shown =
                rememberIconBitmap(null, requested, 48, { null }) {
                    if (requested.packageName == "camera") camera else previous
                }
        }
        compose.runOnIdle { assertSame(previous, shown) }
        compose.runOnIdle { identity = AppKey("camera", "Main", 0) }
        compose.runOnIdle { assertSame(camera, shown) }
    }

    @Test fun changingShortcutClearsOldIconWhileNewOneLoads() {
        val previous = ImageBitmap(2, 2)
        val next = ImageBitmap(3, 3)
        val pending = CompletableDeferred<ImageBitmap?>()
        var identity by mutableStateOf(ShortcutKey("app", "first", 0))
        var shown: ImageBitmap? = null
        compose.setContent {
            val requested = identity
            shown =
                rememberIconBitmap(null, requested, 48, { if (requested.id == "first") previous else null }) {
                    pending.await()
                }
        }
        compose.runOnIdle { assertSame(previous, shown) }
        compose.runOnIdle { identity = ShortcutKey("app", "second", 0) }
        compose.runOnIdle { assertNull(shown) }
        compose.runOnIdle { pending.complete(next) }
        compose.runOnIdle { assertSame(next, shown) }
    }

    @Test fun lateLoadCannotOverwriteTheReplacementIcon() {
        val pending = CompletableDeferred<ImageBitmap?>()
        val old = ImageBitmap(2, 2)
        val camera = ImageBitmap(3, 3)
        var identity by mutableStateOf(AppKey("previous", "Main", 0))
        var shown: ImageBitmap? = null
        compose.setContent {
            val requested = identity
            shown =
                rememberIconBitmap(null, requested, 48, { null }) {
                    if (requested.packageName == "camera") camera else pending.await()
                }
        }
        compose.runOnIdle { assertNull(shown) }
        compose.runOnIdle { identity = AppKey("camera", "Main", 0) }
        compose.runOnIdle { assertSame(camera, shown) }
        compose.runOnIdle { pending.complete(old) }
        compose.runOnIdle { assertSame(camera, shown) }
    }
}
