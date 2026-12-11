package com.blink.launcher.feature.launcher

import android.content.res.Configuration
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.settingslinks.SettingsLink
import com.blink.launcher.core.data.stats.SourceStats
import com.blink.launcher.core.data.stats.StatsSummary
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.FolderEntry
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.MessengerHandle
import com.blink.launcher.core.model.ScriptIndex
import com.blink.launcher.core.model.ShortcutKey
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.prediction.ReplayResult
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
import com.blink.launcher.feature.launcher.drawer.WorkProfileUi
import com.blink.launcher.feature.launcher.home.DragState
import com.blink.launcher.feature.launcher.home.FolderOverlay
import com.blink.launcher.feature.launcher.home.HitRegistry
import com.blink.launcher.feature.launcher.home.HomeScreen
import com.blink.launcher.feature.launcher.home.HomeUiState
import com.blink.launcher.feature.launcher.home.ItemCallbacks
import com.blink.launcher.feature.launcher.onboarding.OnboardingContent
import com.blink.launcher.feature.launcher.settings.BugReportContent
import com.blink.launcher.feature.launcher.settings.BugReportsContent
import com.blink.launcher.feature.launcher.settings.LearnedApp
import com.blink.launcher.feature.launcher.settings.LearnedSheet
import com.blink.launcher.feature.launcher.settings.SettingsCategory
import com.blink.launcher.feature.launcher.settings.SettingsContent
import com.blink.launcher.feature.launcher.settings.SettingsStatus
import com.blink.launcher.feature.launcher.settings.StatsContent
import com.blink.launcher.feature.launcher.settings.sampleReports
import com.blink.launcher.feature.launcher.voice.VoiceCard
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * Every screen, for design review: `BLINK_GALLERY=1 ./gradlew :feature:launcher:testDebugUnitTest
 * --tests '*ScreenGalleryTest*'` writes build/gallery/<screen>_<light_en|dark_he>.png.
 * Off by default, so it never touches the Roborazzi baselines CI verifies.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenGalleryTest {
    @get:Rule val compose = createComposeRule()

    @Before fun onlyOnRequest() = assumeTrue(System.getenv("BLINK_GALLERY") == "1")

    private fun app(
        label: String,
        i: Int,
        work: Boolean = false,
    ) = App(AppKey("pkg$i", "Main", if (work) 10 else 0), label, isWorkProfile = work)

    private val apps =
        listOf("Calendar", "Camera", "Chat", "Maps", "Music", "Photos", "Spotify", "WhatsApp", "Mail", "Clock")
            .mapIndexed { i, l -> app(l, i) }
    private val hebrewApps = listOf("וויז", "מצלמה", "מפות", "מוזיקה", "תמונות", "יומן").mapIndexed { i, l -> app(l, i + 20) }
    private val slots =
        (
            apps.take(4).map { SlotTarget.AppTarget(it) } +
                SlotTarget.ContactTarget("k1", "Maya Levi", com.blink.launcher.core.model.ContactAction.Call)
        ).toImmutableList()

    private fun homeState(
        defaultHome: Boolean = true,
        reask: Boolean = false,
    ) = HomeUiState(
        isDefaultHome = defaultHome,
        canRequestDefaultHome = true,
        dock = persistentListOf(apps[1], apps[2], apps[3], apps[4]),
        slots = slots,
        items =
            persistentListOf(
                HomeItem.AppItem(1, Cell(0, 0, 0), apps[5]),
                HomeItem.AppItem(2, Cell(0, 1, 0), apps[6]),
                HomeItem.Folder(3, Cell(0, 2, 0), "Social", listOf(FolderEntry(4, apps[7]), FolderEntry(5, apps[2]))),
            ),
        dots = setOf("pkg2#0").let { kotlinx.collections.immutable.persistentSetOf(*it.toTypedArray()) },
        showUsageReask = reask,
    )

    private fun sections(list: List<App>) =
        list
            .groupBy { ScriptIndex.of(it.label) }
            .map { (i, a) -> DrawerSection(i, a.toImmutableList()) }
            .toImmutableList()

    private val shortcut = AppShortcut(ShortcutKey("pkg3", "nav", 0), "Navigate home", null, apps[3].key)
    private val contacts =
        persistentListOf(
            Contact(1, "k1", "Maya Levi", null, listOf("+972 50-123-4567"), listOf(MessengerHandle(Messenger.WhatsApp, 9))),
            Contact(2, "k2", "Marco Rossi", null, listOf("+39 333 765 4321"), emptyList()),
        )

    private fun drawerState(
        query: String = "",
        work: Boolean = false,
    ) = DrawerUiState(
        query = query,
        results =
            when (query) {
                "" -> {
                    persistentListOf()
                }

                "0501234567" -> {
                    persistentListOf(SearchResult.CallNumber(query))
                }

                else -> {
                    persistentListOf(
                        SearchResult.AppResult(apps[3]),
                        SearchResult.AppResult(apps[8]),
                        SearchResult.AppResult(apps[4]),
                        SearchResult.ShortcutResult(shortcut, "Maps"),
                        SearchResult.SettingResult(SettingsLink("location", "Location", emptyList(), emptyList())),
                    )
                }
            },
        contacts = if (query == "ma") contacts else persistentListOf(),
        topActions = if (query == "ma") persistentListOf(shortcut) else persistentListOf(),
        suggestions = slots,
        sections = sections(apps + hebrewApps),
        workSections = if (work) sections(listOf(app("Outlook", 40, true), app("Teams", 41, true))) else persistentListOf(),
        work = if (work) WorkProfileUi(10, paused = false) else null,
        messengerApps = kotlinx.collections.immutable.persistentMapOf(Messenger.WhatsApp to apps[7].key),
    )

    @Composable
    private fun Frame(
        dark: Boolean,
        rtl: Boolean,
        wallpaper: Boolean,
        content: @Composable () -> Unit,
    ) {
        val base = LocalContext.current
        val baseConfiguration = LocalConfiguration.current
        val config =
            remember(baseConfiguration, rtl) {
                Configuration(baseConfiguration).apply { setLocale(Locale.forLanguageTag(if (rtl) "he" else "en")) }
            }
        val localized = remember(base, config) { base.createConfigurationContext(config) }
        // Headless captures have no Activity, but the contacts permission prompt registers a launcher.
        val resultOwner =
            remember {
                object : ActivityResultRegistryOwner {
                    override val activityResultRegistry =
                        object : ActivityResultRegistry() {
                            override fun <I, O> onLaunch(
                                requestCode: Int,
                                contract: ActivityResultContract<I, O>,
                                input: I,
                                options: ActivityOptionsCompat?,
                            ) = Unit
                        }
                }
            }
        CompositionLocalProvider(
            LocalActivityResultRegistryOwner provides resultOwner,
            LocalContext provides localized,
            LocalConfiguration provides config,
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            BlinkTheme(mode = if (dark) ThemeMode.Dark else ThemeMode.Light) {
                val bg =
                    if (wallpaper) {
                        Modifier.background(
                            Brush.verticalGradient(listOf(Color(0xFF8EC5FC), Color(0xFFE0C3FC), Color(0xFF3A2F5B))),
                        )
                    } else {
                        Modifier
                    }
                Box(Modifier.fillMaxSize().then(bg)) { content() }
            }
        }
    }

    private val variants = listOf(false to false, true to true) // light_en, dark_he

    private fun shot(
        name: String,
        wallpaper: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        for ((dark, rtl) in variants) {
            val suffix = (if (dark) "dark" else "light") + "_" + (if (rtl) "he" else "en")
            captureRoboImage("build/gallery/${name}_$suffix.png") { Frame(dark, rtl, wallpaper, content) }
        }
    }

    /** Dialogs and sheets live in their own windows: capture the whole screen. */
    private fun screen(
        name: String,
        content: @Composable () -> Unit,
    ) {
        compose.setContent { Frame(dark = false, rtl = false, wallpaper = true, content = content) }
        compose.waitForIdle()
        captureScreenRoboImage("build/gallery/${name}_light_en.png")
    }

    @Composable
    private fun Home(
        state: HomeUiState,
        editMode: Boolean = false,
        row: Boolean = false,
    ) = HomeScreen(
        state = state,
        callbacks = remember { ItemCallbacks({}, { emptyList() }) {} },
        pager = rememberPagerState { if (editMode) 2 else 1 },
        editMode = editMode,
        onEditModeChange = {},
        drag = remember { DragState() },
        hits = remember { HitRegistry() },
        onOpenWidgets = {},
        onOpenSettings = {},
        showPredictionRow = row,
        onUsageReask = {},
    )

    @Test fun voiceCards() {
        val card: @Composable (String, Boolean) -> Unit = { text, confirm ->
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
                VoiceCard(text, confirm, emptyList(), busy = false, onClose = {}, onYes = {}, onChoose = {})
            }
        }
        shot("06_voice_confirm", wallpaper = true) { card("להתקשר לדנה?", true) }
        shot("06_voice_confirm_long", wallpaper = true) { card("Open the Wi-Fi settings and turn on the hotspot for the car?", true) }
        shot("06_voice_note", wallpaper = true) { card("Listening…", false) }
    }

    @Test fun homeScreens() {
        shot("01_home", wallpaper = true) { Home(homeState()) }
        shot("02_home_cards", wallpaper = true) { Home(homeState(defaultHome = false, reask = true), row = true) }
        shot("03_home_edit", wallpaper = true) { Home(homeState(), editMode = true) }
    }

    /** Screens that animate in: run the test clock past the animation, then capture. */
    private fun animated(
        name: String,
        content: @Composable () -> Unit,
    ) {
        compose.setContent { Frame(dark = false, rtl = false, wallpaper = true, content = content) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/gallery/${name}_light_en.png")
    }

    @Test fun folder() =
        animated("04_folder") {
            Box(Modifier.fillMaxSize()) { Home(homeState()) }
            FolderOverlay(homeState().items[2] as HomeItem.Folder, emptySet(), { emptyList() }, {}) {}
        }

    private fun geometry(density: androidx.compose.ui.unit.Density) =
        with(density) {
            ArcGeometry(
                ArcGeometry.Radius.toPx(),
                ArcGeometry.SlotSize.toPx() / 2,
                ArcGeometry.MinGlide.toPx(),
            )
        }

    /** The arc after its scale-in, over a wallpaper, finger at [at]; optional pin badge on [badge]. */
    private fun arcShot(
        name: String,
        at: Offset,
        rtl: Boolean = false,
        highlight: Int = 0,
        badge: Int = -1,
        homeOptions: Boolean = false,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                BlinkTheme {
                    val g = geometry(LocalDensity.current)
                    val size = IntSize(1233, 2673)
                    val state =
                        remember {
                            ArcGestureState().apply {
                                val snap = ArcSnapshot(this@ScreenGalleryTest.slots, setOf(0))
                                mirrored = rtl
                                open(snap, slotCenters(at, snap.slots.size, size, g, rtl), at, g.radiusPx)
                                setHighlight(highlight)
                                if (badge >= 0) setPinBadge(badge)
                                if (homeOptions) setHomeOptions(true)
                            }
                        }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xFFF5F5F0), Color(0xFFE0C3FC), Color(0xFF3A2F5B))),
                        ),
                    ) { ArcOverlay(state, g, size) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/gallery/$name.png")
    }

    @Test fun arcHomeOptions() = arcShot("05e_arc_home_options", Offset(616f, 1700f), highlight = -1, homeOptions = true)

    @Test fun arcMiddle() = arcShot("05a_arc_middle", Offset(616f, 1500f))

    @Test fun arcBottomCorner() = arcShot("05b_arc_bottom_corner", Offset(1180f, 2640f), highlight = 4)

    @Test fun arcSideBadge() = arcShot("05c_arc_badge_side", Offset(616f, 1900f), highlight = 3, badge = 3)

    @Test fun arcTopBadgeRtl() = arcShot("05d_arc_badge_top_rtl", Offset(300f, 60f), rtl = true, highlight = 0, badge = 0)

    @Composable
    private fun Drawer(state: DrawerUiState) =
        DrawerScreen(state, state.query, {}, remember { FocusRequester() }, {}, Modifier, onVoice = {}, onOpenSettings = {})

    @Test fun drawerScreens() {
        shot("07_drawer", wallpaper = true) { Drawer(drawerState()) }
        shot("07b_drawer_grid", wallpaper = true) {
            Drawer(
                drawerState().copy(
                    layout = com.blink.launcher.core.model.DrawerLayout.Grid,
                    grid = com.blink.launcher.core.model.AppsGrid.G4x6,
                ),
            )
        }
        shot("07c_drawer_pages", wallpaper = true) {
            shot("07d_drawer_pages_dense", wallpaper = true) {
                val many = (apps + hebrewApps + apps.map { it.copy(key = it.key.copy(className = "B"), label = it.label + " Pro") })
                Drawer(
                    drawerState().copy(
                        sections = sections(many),
                        layout = com.blink.launcher.core.model.DrawerLayout.Pages,
                        grid = com.blink.launcher.core.model.AppsGrid.G5x6,
                    ),
                )
            }
            Drawer(
                drawerState().copy(
                    layout = com.blink.launcher.core.model.DrawerLayout.Pages,
                    grid = com.blink.launcher.core.model.AppsGrid.G4x5,
                ),
            )
        }
        shot("08_drawer_work", wallpaper = true) { Drawer(drawerState(work = true)) }
        shot("09_search", wallpaper = true) { Drawer(drawerState("ma")) }
        shot("10_search_number", wallpaper = true) { Drawer(drawerState("0501234567")) }
        shot("11_search_nothing", wallpaper = true) { Drawer(drawerState("zzqx").copy(results = persistentListOf())) }
        shot("12_search_contacts_prompt", wallpaper = true) {
            Drawer(drawerState("ma").copy(contacts = persistentListOf(), contactsPermissionNeeded = true))
        }
    }

    @Test fun settingsScreens() {
        val hidden = listOf(apps[9])
        SettingsCategory.entries.forEachIndexed { i, category ->
            shot("2${i}_settings_${category.name.lowercase()}") {
                SettingsContent(
                    category,
                    {},
                    {},
                    BlinkSettings(),
                    hidden,
                    SettingsStatus(usageOn = false, contactsGranted = true, dotsGranted = true, bugReports = 2),
                    {},
                    {},
                )
            }
        }
        shot("26_stats") {
            StatsContent(
                StatsSummary(
                    days = 7,
                    launches = 214,
                    medianMs = 640,
                    p95Ms = 2_400,
                    perSource =
                        listOf(
                            SourceStats(LaunchSource.Gesture, 121, 450, 1_100),
                            SourceStats(LaunchSource.Search, 52, 1_900, 3_600),
                            SourceStats(LaunchSource.Dock, 41, 520, 1_300),
                        ),
                    replay = ReplayResult(0.41, 0.72, 0.53, 2.4, 214),
                    lastFitAt = 1_762_400_000_000,
                    lastFitAccepted = true,
                ),
            ) {}
        }
        shot("27_bug_reports") { BugReportsContent(sampleReports(), {}, {}, {}, {}) }
        shot("28_bug_report") { BugReportContent(sampleReports().first(), {}, {}, {}, {}) }
        shot("29_bug_reports_empty") { BugReportsContent(persistentListOf(), {}, {}, {}, {}) }
    }

    @Test fun onboardingScreens() {
        for (step in 0..3) {
            shot("3${step}_onboarding_${step + 1}") {
                OnboardingContent(step, {}, GridPreset.Standard, {}, false, false, slots, {}, {}, {})
            }
        }
    }

    @Test fun learnedSheet() =
        screen("27_learned_sheet") {
            LearnedSheet(
                listOf(
                    LearnedApp(apps[3], 42, neverSuggest = false, pinnedSlot = 0),
                    LearnedApp(apps[7], 31, neverSuggest = false, pinnedSlot = null),
                    LearnedApp(apps[2], 12, neverSuggest = true, pinnedSlot = null),
                ),
                { _, _ -> },
                {},
                {},
            )
        }
}
