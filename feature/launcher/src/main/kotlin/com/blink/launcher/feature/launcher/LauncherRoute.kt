package com.blink.launcher.feature.launcher

import android.app.Activity
import android.graphics.Rect
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.model.HomeButtonAction
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.ArcGestureState
import com.blink.launcher.feature.launcher.arc.ArcOverlay
import com.blink.launcher.feature.launcher.arc.ArcResult
import com.blink.launcher.feature.launcher.arc.ArcSnapshot
import com.blink.launcher.feature.launcher.arc.blinkGesture
import com.blink.launcher.feature.launcher.common.LocalContactPhotos
import com.blink.launcher.feature.launcher.common.LocalHapticsEnabled
import com.blink.launcher.feature.launcher.common.LocalIconCache
import com.blink.launcher.feature.launcher.common.LocalMessengerApps
import com.blink.launcher.feature.launcher.common.cellAt
import com.blink.launcher.feature.launcher.common.insertionIndexAt
import com.blink.launcher.feature.launcher.drawer.DrawerAction
import com.blink.launcher.feature.launcher.drawer.DrawerAppDrag
import com.blink.launcher.feature.launcher.drawer.DrawerScreen
import com.blink.launcher.feature.launcher.drawer.DrawerViewModel
import com.blink.launcher.feature.launcher.drawer.LocalDrawerAppDrag
import com.blink.launcher.feature.launcher.home.DragState
import com.blink.launcher.feature.launcher.home.HitRegistry
import com.blink.launcher.feature.launcher.home.HomeAction
import com.blink.launcher.feature.launcher.home.HomeScreen
import com.blink.launcher.feature.launcher.home.HomeViewModel
import com.blink.launcher.feature.launcher.home.ItemCallbacks
import com.blink.launcher.feature.launcher.home.LocalWidgetBridge
import com.blink.launcher.feature.launcher.home.WidgetBridge
import com.blink.launcher.feature.launcher.home.WidgetPicker
import com.blink.launcher.feature.launcher.home.WidgetRequest
import com.blink.launcher.feature.launcher.voice.rememberVoiceMic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Signals from the activity that Compose cannot see by itself. */
enum class HomeEvent {
    /** Home pressed while Blink was already in front: toggles the drawer (or leaves edit mode). */
    HomePressedOnHome,

    /** The assistant was asked for Blink's own settings. */
    OpenSettings,
}

/**
 * Home with the drawer sheet over it. Swipe up opens the sheet and asks for the keyboard on the
 * first upward drag frame, so keyboard and sheet arrive together. Swipe down pulls the shade.
 * Press and hold empty space for the Blink arc.
 */
@Composable
fun LauncherRoute(
    homeEvents: Flow<HomeEvent>,
    onOpenSettings: () -> Unit,
    openEditMode: Boolean = false,
    onEditModeOpened: () -> Unit = {},
    onOpenSettingsFromDrawer: () -> Unit = onOpenSettings,
    reopenDrawer: Boolean = false,
    onDrawerReopened: () -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
    drawerViewModel: DrawerViewModel = hiltViewModel(),
) {
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val drawerState by drawerViewModel.uiState.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val progress =
        remember {
            // Release velocity must not carry the sheet past its fully open or closed position.
            Animatable(0f).apply { updateBounds(lowerBound = 0f, upperBound = 1f) }
        }
    val isOpen by remember { derivedStateOf { progress.value > 0f } }
    var heightPx by remember { mutableFloatStateOf(1f) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var query by rememberSaveable { mutableStateOf("") }
    var autoOpenArmed by remember { mutableStateOf(false) }
    var editMode by rememberSaveable { mutableStateOf(false) }
    val voiceMic = rememberVoiceMic(onOpenSettings)
    var widgetPickerOpen by remember { mutableStateOf(false) }
    val drag = remember { DragState() }
    val hits = remember { HitRegistry() }
    val arcState = remember { ArcGestureState() }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val mirrored = (LocalLayoutDirection.current == LayoutDirection.Rtl) xor homeState.settings.leftHanded
    val shadeThresholdPx = with(density) { SHADE_THRESHOLD.toPx() }
    val safe = WindowInsets.safeDrawing
    val layoutDir = LocalLayoutDirection.current
    val safeLeft = safe.getLeft(density, layoutDir).toFloat()
    val safeTop = safe.getTop(density).toFloat()
    val safeRight = safe.getRight(density, layoutDir).toFloat()
    val safeBottom = safe.getBottom(density).toFloat()
    val geometry =
        remember(density, safeLeft, safeTop, safeRight, safeBottom) {
            arcGeometry(density, safeLeft, safeTop, safeRight, safeBottom)
        }
    val slotPx = with(density) { ArcGeometry.SlotSize.roundToPx() }
    val suggestionFormat = stringResource(R.string.a11y_open_suggestion)
    var keyboardRequested by remember { mutableStateOf(false) }
    var drawerDrag by remember { mutableFloatStateOf(0f) }
    var dragStartedOpen by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var downwardDrag by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val talkBackOn =
        remember(context) {
            context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled ==
                true
        }
    // Blurred wallpaper behind the sheet where the device allows cross-window blur; otherwise the scrim.
    val blurSupported = remember(activity) { activity?.windowManager?.isCrossWindowBlurEnabled == true }
    LaunchedEffect(activity, blurSupported) {
        if (!blurSupported) return@LaunchedEffect
        snapshotFlow { (progress.value * MAX_BLUR).toInt() / BLUR_STEP * BLUR_STEP }
            .distinctUntilChanged()
            .collect { radius -> activity?.window?.setBackgroundBlurRadius(radius) }
    }
    val pager =
        rememberPagerState(pageCount = { homeState.pageCount + if (editMode || drag.item != null) 1 else 0 })

    fun requestKeyboard(force: Boolean = false) {
        // "Keyboard on open" off: swipe up shows the app list to browse; tap the search bar to type.
        if (keyboardRequested || !(force || homeState.settings.keyboardOnOpen)) return
        keyboardRequested = true
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    fun open(
        initialVelocity: Float = 0f,
        keyboard: Boolean = false,
    ) {
        requestKeyboard(force = keyboard)
        scope.launch { progress.animateTo(1f, SheetSpring, initialVelocity) }
    }

    fun close(
        animate: Boolean = true,
        initialVelocity: Float = 0f,
    ) {
        keyboardRequested = false
        autoOpenArmed = false
        focusManager.clearFocus()
        keyboard?.hide()
        query = ""
        drawerViewModel.onAction(DrawerAction.QueryChanged(""))
        scope.launch { if (animate) progress.animateTo(0f, SheetSpring, initialVelocity) else progress.snapTo(0f) }
    }

    fun settle(velocity: Float) {
        val fraction = -velocity / heightPx
        val opening = shouldOpenDrawer(dragStartedOpen, drawerDrag, velocity, shadeThresholdPx)
        if (opening) open(fraction) else close(initialVelocity = fraction)
    }

    val sheetDrag =
        rememberDraggableState { delta ->
            drawerDrag += delta
            if (progress.value == 0f && delta > 0f) {
                downwardDrag += delta
            } else {
                if (delta < 0f) requestKeyboard()
                scope.launch { progress.snapTo((progress.value - delta / heightPx).coerceIn(0f, 1f)) }
            }
        }

    // A list already at its top hands a downward swipe to the sheet, which then closes like a pull
    // on the search bar; swiping back up first lifts the sheet again before the list scrolls.
    var sheetPulling by remember { mutableStateOf(false) }
    val listPull =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!sheetPulling || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                sheetDrag.dispatchRawDelta(available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                if (!sheetPulling) {
                    sheetPulling = true
                    drawerDrag = 0f
                    dragStartedOpen = true
                }
                sheetDrag.dispatchRawDelta(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!sheetPulling) return Velocity.Zero
                sheetPulling = false
                settle(available.y)
                return available
            }
        }

    val roleLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            homeViewModel.onAction(HomeAction.Resumed)
        }
    val bindLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            homeViewModel.onBindResult(result.resultCode == Activity.RESULT_OK)
        }
    LaunchedEffect(homeViewModel) { homeViewModel.launchRequests.collect(roleLauncher::launch) }
    LaunchedEffect(homeViewModel) {
        homeViewModel.widgetRequests.collect { request ->
            when (request) {
                is WidgetRequest.Bind -> {
                    bindLauncher.launch(request.intent)
                }

                // Left pending, it would block every later widget add.
                WidgetRequest.Configure -> {
                    activity?.let(homeViewModel::configurePending) ?: homeViewModel.cancelPendingWidget()
                }
            }
        }
    }
    LaunchedEffect(homeEvents) {
        homeEvents.collect { event ->
            if (event != HomeEvent.HomePressedOnHome) return@collect
            when {
                editMode -> {
                    editMode = false
                }

                progress.targetValue > 0f -> {
                    close()
                }

                // Settings → Home → Home button on home.
                else -> {
                    when (homeState.settings.homeButton) {
                        HomeButtonAction.Drawer -> open()
                        HomeButtonAction.Search -> open(keyboard = true)
                        HomeButtonAction.FirstPage -> scope.launch { pager.animateScrollToPage(0) }
                        HomeButtonAction.Notifications -> if (!homeViewModel.expandNotifications()) open()
                        HomeButtonAction.Nothing -> Unit
                    }
                }
            }
        }
    }
    // Back from Settings opened in the drawer: the drawer is still there, without the keyboard.
    LaunchedEffect(reopenDrawer) {
        if (reopenDrawer) {
            progress.snapTo(1f)
            onDrawerReopened()
        }
    }
    LaunchedEffect(openEditMode) {
        if (openEditMode) {
            editMode = true
            onEditModeOpened()
        }
    }
    LifecycleResumeEffect(homeViewModel) {
        resumed = true
        homeViewModel.onAction(HomeAction.Resumed)
        onPauseOrDispose {
            resumed = false
            autoOpenArmed = false
            homeViewModel.onAction(HomeAction.Paused)
        }
    }
    LifecycleStartEffect(homeViewModel) {
        homeViewModel.startWidgetHost()
        onStopOrDispose { homeViewModel.stopWidgetHost() }
    }
    // Recents, lock screens and interruptions preserve the current surface and query.
    // Only explicit navigation closes the drawer; resuming cannot replay an old auto-open.
    // A launcher never finishes on Back; Back only closes the sheet.
    BackHandler(enabled = true) { if (isOpen) close() }

    LaunchedEffect(drag.fromDrawer) {
        if (drag.fromDrawer) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // Derived: reading progress directly here would recompose the whole launcher on every frame of the slide.
    val drawerFullyOpen by remember { derivedStateOf { progress.value >= 0.999f } }
    LaunchedEffect(query, drawerFullyOpen, resumed, homeState.settings.autoOpen, drag.item, autoOpenArmed) {
        if (drawerFullyOpen && resumed && autoOpenArmed && drag.item == null && query.trim().length >= 2) {
            delay(if (query.trim().length >= 3) AUTO_OPEN_DELAY_MS else SHORT_QUERY_DELAY_MS)
            if (drawerViewModel.tryAutoOpen(query)) close(animate = false)
        }
    }

    val callbacks =
        remember(homeViewModel) {
            ItemCallbacks(homeViewModel::onAction, { app -> homeViewModel.shortcutsFor(app.key) }) { }
        }
    val bridge =
        remember(homeViewModel) {
            WidgetBridge(homeViewModel::createWidgetView, homeViewModel::reportWidgetSize)
        }

    arcState.haptics = homeState.settings.haptics
    CompositionLocalProvider(
        LocalDrawerAppDrag provides
            DrawerAppDrag(drag) {
                val app = (drag.item as? HomeItem.AppItem)?.app
                val point = drag.pointer
                val dockBounds = drag.dockBounds
                // Icons pushed aside for the new app stay put while it is saved.
                drag.settling = drag.plan?.takeIf { it.folderTarget == null && it.displaced.isNotEmpty() }
                if (app != null) {
                    if (dockBounds?.contains(point) == true) {
                        homeViewModel.onAction(
                            HomeAction.AddToDock(
                                app,
                                dockBounds.insertionIndexAt(point, homeState.dock.size, layoutDir == LayoutDirection.Rtl),
                            ),
                        )
                    } else {
                        drag.workspaceMetrics?.let { m ->
                            val grid = homeState.settings.gridPreset
                            // The cell the drop preview showed, so the app lands where the outline was.
                            val previewed = drag.plan?.takeIf { it.folderTarget == null && it.cell.page == pager.currentPage }?.cell
                            val cell =
                                previewed ?: m.bounds(grid).cellAt(
                                    point,
                                    grid.columns,
                                    grid.rows,
                                    pager.currentPage,
                                    layoutDir == LayoutDirection.Rtl,
                                )
                            if (cell != null) {
                                homeViewModel.onAction(
                                    HomeAction.AddFromDrawer(app, cell.page, cell.x, cell.y, fromDock = drag.fromDock),
                                )
                            }
                        }
                    }
                }
                drag.clear()
                close(animate = false)
            },
        LocalIconCache provides homeViewModel.icons,
        LocalWidgetBridge provides bridge,
        LocalHapticsEnabled provides homeState.settings.haptics,
        LocalContactPhotos provides drawerViewModel::contactPhoto,
        LocalMessengerApps provides drawerState.messengerApps,
    ) {
        Box(
            Modifier.fillMaxSize().onSizeChanged {
                rootSize = it
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            },
        ) {
            HomeScreen(
                state = homeState,
                callbacks = callbacks,
                pager = pager,
                editMode = editMode,
                onEditModeChange = { editMode = it },
                drag = drag,
                hits = hits,
                onSearch = { open(keyboard = true) },
                onOpenWidgets = { widgetPickerOpen = true },
                onOpenSettings = {
                    editMode = false
                    onOpenSettings()
                },
                voiceMic = voiceMic,
                // The arc already offers these five; the row exists only for TalkBack, which cannot glide.
                showPredictionRow = talkBackOn,
                onUsageReask = { open ->
                    homeViewModel.onAction(HomeAction.UsageReaskAnswered)
                    if (open) runCatching { context.startActivity(homeViewModel.usageAccessIntent()) }
                },
                modifier =
                    Modifier
                        .graphicsLayer {
                            // Home fades out as the drawer rises, so only the wallpaper shows through
                            // the see-through sheet (no search button or dots under its page dots).
                            alpha = if (drag.fromDrawer) 1f else (1f - progress.value * HOME_FADE).coerceIn(0f, 1f)
                        }.draggable(
                            state = sheetDrag,
                            orientation = Orientation.Vertical,
                            enabled = !editMode && drag.item == null,
                            onDragStarted = {
                                downwardDrag = 0f
                                drawerDrag = 0f
                                dragStartedOpen = isOpen
                            },
                            onDragStopped = { velocity ->
                                if (!dragStartedOpen && progress.value == 0f && downwardDrag > shadeThresholdPx) {
                                    if (!homeViewModel.expandNotifications()) open()
                                } else if (dragStartedOpen || progress.value > 0f || abs(velocity) > 0f) {
                                    settle(velocity)
                                }
                            },
                        ).blinkGesture(
                            state = arcState,
                            geometry = { geometry },
                            mirrored = mirrored,
                            view = view,
                            holdMillis = homeState.settings.arcHold.millis,
                            enabled = { !editMode && !isOpen && !voiceMic.listening && drag.item == null },
                            blocked = hits::hits,
                            snapshot = { ArcSnapshot(homeState.slots, homeState.pinnedSlots) },
                            onResult = { result ->
                                when (result) {
                                    ArcResult.HomeOptions -> {
                                        editMode = true
                                    }

                                    is ArcResult.Pin -> {
                                        homeViewModel.onAction(HomeAction.TogglePin(result.slot, result.target))
                                    }

                                    is ArcResult.Slot -> {
                                        launchFromArc(
                                            homeViewModel,
                                            view,
                                            result.target,
                                            result.center,
                                            slotPx,
                                            LaunchSource.Gesture,
                                        )
                                    }
                                }
                            },
                        ).semantics {
                            // The gesture is invisible to TalkBack; expose the same five suggestions as actions.
                            customActions =
                                homeState.slots.mapIndexed { i, target ->
                                    CustomAccessibilityAction(String.format(suggestionFormat, i + 1, target.label)) {
                                        homeViewModel.onAction(
                                            HomeAction.LaunchTarget(target, null, LaunchSource.Gesture),
                                        )
                                        true
                                    }
                                }
                        },
            )
            ArcOverlay(state = arcState, geometry = geometry, size = rootSize)
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(Color.Black, alpha = if (drag.fromDrawer) 0f else SCRIM_ALPHA * progress.value)
                },
            )
            DrawerScreen(
                state = drawerState,
                transparent = homeState.settings.drawerTransparent,
                query = query,
                onQueryChange = {
                    autoOpenArmed = true
                    query = it
                    drawerViewModel.onAction(DrawerAction.QueryChanged(it))
                },
                focusRequester = focusRequester,
                onAction = drawerViewModel::onAction,
                loadPhoto = drawerViewModel::contactPhoto,
                shortcutsFor = drawerViewModel::shortcutsFor,
                onOpenSettings = {
                    close(animate = false)
                    onOpenSettingsFromDrawer()
                },
                onVoice = {
                    close(animate = false)
                    voiceMic.start()
                },
                handleModifier =
                    Modifier.draggable(
                        state = sheetDrag,
                        orientation = Orientation.Vertical,
                        onDragStarted = {
                            drawerDrag = 0f
                            dragStartedOpen = isOpen
                        },
                        onDragStopped = { settle(it) },
                    ),
                // Paged grid: drag anywhere on it; scrolling lists: pull down past their top.
                bodyModifier =
                    Modifier
                        .nestedScroll(listPull)
                        .draggable(
                            state = sheetDrag,
                            orientation = Orientation.Vertical,
                            enabled = drag.item == null,
                            onDragStarted = {
                                drawerDrag = 0f
                                dragStartedOpen = isOpen
                            },
                            onDragStopped = { settle(it) },
                        ),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = progress.value
                            translationY = (1f - p) * size.height
                            alpha = if (drag.fromDrawer) 0f else 1f
                            // Rounded while it slides, square once it fills the screen.
                            val corner = SHEET_CORNER.toPx() * ((1f - p) * CORNER_RAMP).coerceIn(0f, 1f)
                            shape = RoundedCornerShape(topStart = corner, topEnd = corner, bottomEnd = 0f, bottomStart = 0f)
                            clip = true
                        }.then(if (isOpen) Modifier else Modifier.clearAndSetSemantics { }),
            )
            if (drag.fromDrawer) {
                com.blink.launcher.feature.launcher.home
                    .DragShadow(drag, homeState)
            }
            if (widgetPickerOpen) {
                WidgetPicker(
                    providers = homeViewModel::widgetProviders,
                    preview = homeViewModel::widgetPreview,
                    onPick = { provider ->
                        widgetPickerOpen = false
                        homeViewModel.onAction(HomeAction.AddWidget(provider, pager.currentPage))
                    },
                    onDismiss = { widgetPickerOpen = false },
                )
            }
        }
    }
}

private fun launchFromArc(
    vm: HomeViewModel,
    view: android.view.View,
    target: SlotTarget,
    center: androidx.compose.ui.geometry.Offset,
    slotPx: Int,
    source: LaunchSource,
) {
    val half = slotPx / 2
    val bounds =
        Rect(center.x.toInt() - half, center.y.toInt() - half, center.x.toInt() + half, center.y.toInt() + half)
    vm.onAction(HomeAction.LaunchTarget(target, LaunchOrigin(view, bounds), source))
}

private fun arcGeometry(
    density: androidx.compose.ui.unit.Density,
    safeLeft: Float,
    safeTop: Float,
    safeRight: Float,
    safeBottom: Float,
) = with(density) {
    ArcGeometry(
        radiusPx = ArcGeometry.Radius.toPx(),
        slotRadiusPx = ArcGeometry.SlotSize.toPx() / 2,
        minGlidePx = ArcGeometry.MinGlide.toPx(),
        safeLeft = safeLeft,
        safeTop = safeTop,
        safeRight = safeRight,
        safeBottom = safeBottom,
    )
}

private val SheetSpring =
    spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val SHADE_THRESHOLD = 48.dp
private const val SCRIM_ALPHA = 0.4f
private val SHEET_CORNER = 32.dp
private const val CORNER_RAMP = 6f

/** Home is gone by the time the drawer is ~60% open. */
private const val HOME_FADE = 1.6f
private const val MAX_BLUR = 60f
private const val BLUR_STEP = 6

private const val AUTO_OPEN_DELAY_MS = 450L
private const val SHORT_QUERY_DELAY_MS = 650L
