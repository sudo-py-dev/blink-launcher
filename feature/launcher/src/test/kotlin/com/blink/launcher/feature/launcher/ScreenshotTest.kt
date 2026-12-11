package com.blink.launcher.feature.launcher

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.FolderEntry
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.ScriptIndex
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.ArcGestureState
import com.blink.launcher.feature.launcher.arc.ArcOverlay
import com.blink.launcher.feature.launcher.arc.ArcSnapshot
import com.blink.launcher.feature.launcher.arc.slotCenters
import com.blink.launcher.feature.launcher.drawer.DrawerScreen
import com.blink.launcher.feature.launcher.drawer.DrawerSection
import com.blink.launcher.feature.launcher.drawer.DrawerUiState
import com.blink.launcher.feature.launcher.drawer.SearchResult
import com.blink.launcher.feature.launcher.home.DragState
import com.blink.launcher.feature.launcher.home.HitRegistry
import com.blink.launcher.feature.launcher.home.HomeScreen
import com.blink.launcher.feature.launcher.home.HomeUiState
import com.blink.launcher.feature.launcher.home.ItemCallbacks
import com.blink.launcher.feature.launcher.settings.SettingsCategory
import com.blink.launcher.feature.launcher.settings.SettingsContent
import com.blink.launcher.feature.launcher.settings.SettingsStatus
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Roborazzi screenshots of the 4 key screens, light/dark × English/Hebrew (RTL). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    private fun app(
        label: String,
        i: Int,
    ) = App(AppKey("pkg$i", "Main", 0), label, isWorkProfile = false)

    private val apps =
        listOf(
            "Calendar",
            "Camera",
            "Chat",
            "Maps",
            "Music",
            "Photos",
            "Spotify",
            "WhatsApp",
        ).mapIndexed { i, l -> app(l, i) }
    private val hebrewApps =
        listOf("וויז", "מצלמה", "מפות", "מוזיקה", "תמונות", "יומן").mapIndexed { i, l ->
            app(
                l,
                i + 20,
            )
        }

    private fun homeState() =
        HomeUiState(
            dock = persistentListOf(apps[1], apps[2], apps[3], apps[4]),
            slots = persistentListOf(*apps.take(5).map { SlotTarget.AppTarget(it) }.toTypedArray()),
            items =
                persistentListOf(
                    HomeItem.AppItem(1, Cell(0, 0, 0), apps[5]),
                    HomeItem.AppItem(2, Cell(0, 1, 0), apps[6]),
                    HomeItem.Folder(
                        3,
                        Cell(0, 2, 0),
                        "Social",
                        listOf(FolderEntry(4, apps[7]), FolderEntry(5, apps[2])),
                    ),
                ),
            // The hint pulses forever, which would keep the test from ever going idle.
            showArcHint = false,
        )

    private fun drawerState(query: Boolean) =
        DrawerUiState(
            query = if (query) "ma" else "",
            results =
                if (query) {
                    persistentListOf(
                        SearchResult.AppResult(apps[3]),
                        SearchResult.AppResult(apps[0]),
                    )
                } else {
                    persistentListOf()
                },
            sections =
                persistentListOf(
                    *(apps + hebrewApps)
                        .groupBy { ScriptIndex.of(it.label) }
                        .map { (i, a) -> DrawerSection(i, persistentListOf(*a.toTypedArray())) }
                        .toTypedArray(),
                ),
        )

    @Composable
    private fun Frame(
        dark: Boolean,
        rtl: Boolean,
        content: @Composable () -> Unit,
    ) {
        val base = LocalContext.current
        val baseConfiguration = LocalConfiguration.current
        val config =
            remember(baseConfiguration, rtl) {
                Configuration(baseConfiguration).apply { setLocale(Locale.forLanguageTag(if (rtl) "he" else "en")) }
            }
        val localized = remember(base, config) { base.createConfigurationContext(config) }
        CompositionLocalProvider(
            LocalContext provides localized,
            LocalConfiguration provides config,
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            BlinkTheme(mode = if (dark) ThemeMode.Dark else ThemeMode.Light) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
    }

    private fun variants(
        name: String,
        content: @Composable () -> Unit,
    ) {
        val failures = mutableListOf<AssertionError>()
        for (dark in listOf(false, true)) {
            for (rtl in listOf(false, true)) {
                val suffix = (if (dark) "dark" else "light") + "_" + (if (rtl) "he" else "en")
                try {
                    captureRoboImage("src/test/screenshots/${name}_$suffix.png") { Frame(dark, rtl, content) }
                } catch (failure: AssertionError) {
                    // Compare every variant so CI includes all actual images in one run.
                    failures += failure
                }
            }
        }
        if (failures.isNotEmpty()) {
            throw AssertionError("${failures.size} screenshot variants changed for $name").apply {
                failures.forEach(::addSuppressed)
            }
        }
    }

    @Test fun home() =
        variants("home") {
            HomeScreen(
                state = homeState(),
                callbacks = remember { ItemCallbacks({}, { emptyList() }) {} },
                pager = rememberPagerState { 1 },
                editMode = false,
                onEditModeChange = {},
                drag = remember { DragState() },
                hits = remember { HitRegistry() },
                onOpenWidgets = {},
                onOpenSettings = {},
                showPredictionRow = false,
                onUsageReask = {},
            )
        }

    @Test fun settings() =
        variants("settings") {
            SettingsContent(SettingsCategory.Launch, {}, {}, BlinkSettings(), emptyList(), SettingsStatus(), {}, {})
        }

    @Test fun arc() =
        variants("arc") {
            val density = LocalDensity.current
            val geometry =
                with(density) {
                    ArcGeometry(
                        ArcGeometry.Radius.toPx(),
                        ArcGeometry.SlotSize.toPx() / 2,
                        ArcGeometry.MinGlide.toPx(),
                    )
                }
            val size = IntSize(1233, 2673)
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val state =
                remember {
                    ArcGestureState().apply {
                        val snap = ArcSnapshot(homeState().slots, setOf(0))
                        mirrored = rtl
                        open(
                            snap,
                            slotCenters(Offset(700f, 1800f), snap.slots.size, size, geometry, rtl),
                            Offset(700f, 1800f),
                            geometry.radiusPx,
                        )
                        setHighlight(0)
                    }
                }
            ArcOverlay(state, geometry, size)
        }

    @Test fun drawer() =
        variants("drawer") {
            DrawerScreen(drawerState(false), "", {}, remember { FocusRequester() }, {}, Modifier, onVoice = {}, onOpenSettings = {})
        }

    @Test fun search() =
        variants("search") {
            DrawerScreen(drawerState(true), "ma", {}, remember { FocusRequester() }, {}, Modifier, onVoice = {}, onOpenSettings = {})
        }
}
