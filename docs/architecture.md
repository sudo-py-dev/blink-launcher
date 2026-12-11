# Launcher code map

Blink separates Android service access, persistent layout changes, pure ordering rules, and
Compose interaction. Keep a new rule in the narrowest layer that can own it.

| Layer | Responsibility | Starting points |
|---|---|---|
| `core:model` | Android-independent values and deterministic rules | `Home.kt` (`Cell`, `GridOccupancy`), `IconOrder.kt`, `SlotTarget.kt` |
| `core:prediction` | Ranking, search matching, voice interpretation | See [on-device intelligence](on-device-intelligence.md) |
| `core:data` | Android service calls and persistent state | `WorkspaceRepository`, `DockRepository`, `SettingsRepository`, `ShortcutsRepository` |
| `core:ui` | Theme, dimensions, reusable visual primitives | `BlinkTheme`, theme tokens |
| `feature:launcher` | Compose screens, gestures, screen actions and ViewModels | `LauncherRoute`, `home/`, `drawer/`, `common/`, `settings/` |
| `app` | Android entry points and dependency wiring | `HomeActivity`, `ConfirmPinActivity`, `BlinkApplication` |

All paths below are relative to the Kotlin package `com.blink.launcher` in the corresponding
module. The [README](../README.md) lists all Gradle modules and build commands.

## Icon movement: one path for each responsibility

1. `home/HomeGestures.kt` owns `DragState` and `itemGestures`. Pointer positions and bounds use
   **root pixels**, while persisted `Cell` values use logical grid coordinates. A source must stay
   mounted until release, otherwise Compose cancels its pointer stream.
2. `drawer/DrawerAppDrag.kt` adapts app tiles in the drawer and dock to that gesture state.
   Its bridge determines when a drawer drag reveals home and delegates the final drop. A dock drag
   keeps its source information until the destination has been chosen.
3. `common/DragGeometry.kt` maps root positions into cells and dock insertion positions. Both
   functions handle RTL; new drop targets should use them rather than repeat coordinate arithmetic.
   `GridMetrics.bounds` supplies the home grid's root rectangle.
4. `common/DragPageNavigation.kt` handles edge dwell for home and drawer pagers. The caller supplies
   current bounds and an enable predicate; the shared effect resets dwell when the pointer leaves
   an edge or changes direction. The `rememberUpdatedState` callbacks read current bounds without
   restarting the coroutine after every layout update.
5. `home/Workspace.kt` previews placement with `GridOccupancy.reflow`, then dispatches `HomeAction`.
   It also handles home folders, widget spans, removal, and landing animations. `LauncherRoute`
   routes drawer/dock drops to home or dock actions.
6. `drawer/AppPages.kt` owns drawer paging, manual-order placement, and the dragged icon preview.
   `DrawerScreen.kt` keeps the list, search, app tiles, and menus. Suggestions reuse the app tiles in
   equally weighted columns, so five fixed-width tiles cannot overflow a narrow phone. The label
   and divider provide separation without a second prominent card. `common/PageIndicator.kt` renders
   the dots for home and drawer, with colors supplied by each surface.
7. ViewModels dispatch repository operations. `IconOrder.place` supplies the same move/insert rule
   to dock storage and drawer ordering, including capacity checks and clamped insertion positions.
   It returns `null` for a rejected insertion, leaving the original list unchanged.

A shared function earns its place when multiple callers need the same behavior or when a rule
benefits from independent tests. Use parameters for real differences such as RTL or dot colors.
Keep screen-specific policy, such as folder creation or revealing home, with its screen.

## Icon identity and system navigation

`common/AppIcon.kt` shares bitmap loading between app and shortcut icons. The Compose state is keyed
by cache instance, full app/shortcut identity, and pixel size. Reused search rows therefore start
with the new identity's cached icon or an empty placeholder, rather than displaying the old bitmap.
Changing identity also disposes the previous load. `IconIdentityTest` checks app replacement and a
shortcut whose replacement bitmap loads asynchronously.

`HomeActivity` enables edge-to-edge drawing with a transparent navigation bar and disables Android's
three-button navigation contrast scrim. Launcher content can continue behind the system controls.
When the software keyboard is visible, Android and the keyboard own that portion of the window.

## Persistence and successful transfers

`WorkspaceRepository` stores home cells and folder entries in Room. Home placement and displacement
run inside database transactions. `DockRepository` stores ordered app keys in its DataStore.
`BlinkSettings.drawerOrder` stores the paged drawer's ordered keys; new visible apps follow the
saved keys in alphabetical order. Drawer reordering preserves saved keys from other profile tabs.
Backups already include settings, dock configuration, and non-widget workspace items.

Home-to-dock removes the home item only after the dock accepts it. Dock-to-home removes the dock
entry only after home placement succeeds. These stores have separate transactions: do not describe
cross-store transfers as atomic. Keep the destination-first checks when changing transfer code.

Pinning a published app action goes through `ShortcutsRepository.pin` before adding its home item.
The repository preserves the app's other pinned shortcut IDs when asking Android to pin a new one.

## Checking a change

Run from the repository root:

```bash
python3 scripts/audit.py --min warning --strict
./gradlew spotlessCheck
./gradlew :core:model:test
./gradlew :feature:launcher:testDebugUnitTest \
  --tests '*DrawerAppDragTest' --tests '*DrawerReorderTest' \
  --tests '*DragGeometryTest' --tests '*WidgetGestureTest' --tests '*EditModeExitTest'
```

`IconOrderTest` covers moving keys, full-dock rejection, and boundary positions. `DragGeometryTest`
covers offset bounds, RTL, empty rows, and rejected grid positions. The Compose gesture tests cover
taps versus held drags, cancellation, dock source state, drawer reordering in both reading
directions, and dragging across drawer pages. Synchronize the Compose clock after injecting a
movement before advancing it to test an edge dwell.

For a release, run `./scripts/release-gate.sh`. It adds the full model, prediction, data and feature
test suites, lint, formatting, and release APK/bundle builds. Screenshot verification is a separate
command in the README; layout changes should also be checked on a phone.
