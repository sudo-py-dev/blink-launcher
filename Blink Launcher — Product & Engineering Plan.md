# Blink Launcher — Product \& Engineering Plan

Nov 5, 2026 · @sudopydev

## Vision

Blink opens the app you want in one touch: press anywhere on home, glide to one of 5 predicted apps, release. Everything else in the plan exists to make that touch right, stable and instant — and nothing is added that does not make launching faster.

**North-star metric:** median time from "home visible" to launch intent, measured on-device per source (gesture, dock, search, drawer). Target: ≤ 0.8 s median, ≤ 3 s at P95.

**Goals**

- One-touch launch for most opens: the intended app is in the 5 gesture slots on ≥ 65% of launches after 2 weeks (hit@5, measured on replay across all launch sources).
- Muscle memory: a slot keeps its app unless a challenger clearly and repeatedly beats it; nothing ever reorders while visible.
- Anything else in ≤ 3 keystrokes: one search box for apps, shortcuts, contacts (call/message) and settings, tolerant of Hebrew typed on the English layout and vice versa.
- Calm home: wallpaper + dock. No clock widget, no feed, no strips.
- Standard launcher basics that people rely on: dock, pages, folders, widgets, shortcuts, work profile, private space, icon theming.
- Private: all learning on-device, no `INTERNET` permission.
- English and Hebrew with full RTL at launch.

**Non-goals**

- A settings-heavy launcher. Target: ≤ 25 settings total.
- Search-as-a-command-line (calculator, units, `!bang` prefixes, timers): Kvaesitso already does it, and it does not open apps faster.
- Recents/overview and app-close animations: owned by the system launcher (QuickStep), unavailable to third parties.
- "On unlock" behavior: Android returns to the last app after unlock; Blink designs for "home shown", not unlock.

## The Blink gesture

Press and hold anywhere on empty home, glide onto one of 5 predicted apps, lift: one continuous touch of about 0.3–0.5 s, nearly eyes-free. No other launcher combines a prediction-driven, single-touch gesture with stable slot positions — that combination is Blink's identity.

\[embedded content: the Blink gesture · hold, glide, release\]

The arc mirrors for left-handed use and in RTL; slot 1 always sits where the thumb reaches most easily.

**Home gestures (the whole map)**

| Gesture on home | Result |
| --- | --- |
| Press and hold empty space | Blink arc |
| Hold, then glide to the edge | Letter rail A–Z / א–ת |
| Swipe up, or press Home while on home | Drawer with search and keyboard |
| Swipe down | Notification shade (fallback: search) |
| Pinch in | Edit mode: widgets, wallpaper, pages, settings |
| Tap an icon / long-press an icon | Launch / its shortcuts |

**Slot stability rules (P0)**

- A slot changes owner only when a challenger beats the holder by ≥ 20% relative probability on 3 consecutive scorings.
- Nothing reorders while the arc, row or search is visible.
- Pinned slots never move; to pin, rest on a slot for 1 s during the arc and release on the pin badge that appears.
- Target slot churn ≤ 6 changes per day, shown on the stats screen.

**Candidates** are apps first; app shortcuts ("Navigate home") and the previous app compete for the same 5 slots once phase 5 lands, so the arc stays at 5 items.

## Feature scope

v1 is 34 features, down from 70; P0 = needed to daily-drive, P1 = before public beta, P2 = after launch. The full list of what was cut is in the last section.

| Area | Feature | Priority | Platform note |
| --- | --- | --- | --- |
| Launch | Blink gesture: press-hold on home → 5-slot arc → glide → release | P0 | Custom `pointerInput`, see next section |
| Launch | Letter rail: glide to the screen edge, scrub A–Z / א–ת, release on an app | P0 | Same gesture, no second screen |
| Launch | Slot stability: hysteresis + freeze while visible | P0 | `:core:prediction` |
| Launch | Pin an app to a slot (rest 1 s on it); "never suggest" per app | P0 | Also in Settings → Launch |
| Launch | Previous-app candidate (the app you just left) | P1 | `UsageStatsManager` session events |
| Launch | App shortcuts as slot candidates ("Navigate home" at 18:00) | P1 | `LauncherApps.getShortcuts` |
| Launch | Optional prediction row above dock (off by default) | P1 | For users who prefer tapping |
| Home | Dock, 4–6 slots | P0 |  |
| Home | Pages with 3 grid presets (comfortable / standard / dense) | P0 | No free grid editor |
| Home | Drag to reorder, move between pages, drop on folder, remove | P0 | Custom drag state, not platform DnD |
| Home | Folders: create by drop, rename inline | P0 | Shared-element expansion |
| Home | Widgets: add, resize, remove, picker with previews | P0 | `AppWidgetHost` + bind/configure flow, `AndroidView` |
| Home | App shortcuts on long-press + pinned shortcuts from apps | P0 | Requires being default home |
| Home | Notification dots (no counts) | P1 | `NotificationListenerService`, opt-in |
| Search | One box: apps, shortcuts, contacts, settings | P0 | Opens with keyboard on the first drag frame |
| Search | Fuzzy, initials ("ws" → WhatsApp), typo-tolerant | P0 | Precomputed index |
| Search | Wrong-keyboard-layout matching (Hebrew ↔ English keys) | P0 | Key-position map, both directions |
| Search | Phonetic Hebrew → Latin ("ספוטיפיי" → Spotify) | P1 | Transliteration table |
| Search | Learns query → choice | P0 | Prefix table in Room |
| Search | Enter opens the top result | P0 |  |
| Search | Contacts: call, message, and the contact's favorite messenger in the row | P0 | `READ_CONTACTS`, `CALL_PHONE` optional |
| Search | Settings deep links ("wifi", "bluetooth", "battery"), translated keywords | P1 | `Settings.ACTION_*` |
| Drawer | A–Z list with script-aware fast-scroll (Latin, Hebrew, digits) | P0 |  |
| Drawer | Hide and rename apps | P0 | Hidden apps excluded everywhere, incl. predictions |
| Drawer | Work profile section with pause toggle | P0 | `LauncherApps.getProfiles`, quiet mode |
| Drawer | Private space (Android 15+) | P1 | `ACCESS_HIDDEN_PROFILES` + default home role |
| Look | Dynamic color; light / dark / black | P0 |  |
| Look | Themed monochrome icons, 3 icon shapes | P0 | `AdaptiveIconDrawable.getMonochrome` (API 33+) |
| Look | Icon packs (ADW/Nova format) | P1 | `appfilter.xml` |
| Look | Blurred drawer/search backdrop | P1 | Window background blur, scrim fallback |
| System | 3-step onboarding: default home, usage access, layout preset | P0 | `RoleManager.ROLE_HOME` |
| System | Swipe down: notifications (fallback: search) | P0 | `expandNotificationsPanel` via reflection |
| System | Per-app language, backup/restore layout to a file | P1 | AppCompat locales, SAF |
| System | Private stats screen: time-to-launch, slot hit rate | P1 | Reads the on-device launch log |

## Search

Search is the fallback path when the gesture misses: one box, results on every keystroke in ≤ 4 ms, and the right result first so Enter launches it.

**Opening fast**

- Swipe up on home (or press Home while already on home) opens the drawer with search focused.
- The keyboard is requested on the first drag frame (`WindowInsetsControllerCompat.show(ime())`), not after the sheet settles; the sheet animates with `WindowInsets.imeAnimationTarget` so both arrive together.
- Search bar sits at the bottom, above the keyboard, for one-hand reach.

**Matching (in order of score)**

1. Learned choice: you picked Maps after typing "ma" twice → Maps is first for "ma".
2. Exact prefix of the label or any word in it.
3. Initials: "ws" → WhatsApp, "gm" → Google Maps.
4. Wrong keyboard layout: "'ישאדשפפ" is what "whatsapp" becomes when typed with the Hebrew layout active; mapped back by key position, it finds WhatsApp. The reverse works too (a Hebrew name typed on the English layout).
5. Phonetic Hebrew → Latin: "ספוטיפיי" → Spotify, "וואטסאפ" → WhatsApp, via a small transliteration table (ו→v/w/o/u, ש→sh/s, צ→tz/ts, etc.) matched fuzzily against Latin labels.
6. Typo-tolerant: one edit allowed for queries ≥ 4 characters.

Ties break by the prediction score, so the app you are likely to want right now wins.

**Result types**

- Apps, and their shortcuts ("new chat", "scan QR").
- Contacts: name, nickname, initials, digits of the number. Each row carries Call, Message, and the contact's most-used messenger (WhatsApp/Telegram/Signal, read from that contact's `Data` rows). Tap the row = the last action you used for that person.
- Settings deep links with translated keywords.
- A typed phone number shows a Call chip.
- Nothing found → "Search the web" and "Search Play Store" (`ACTION_WEB_SEARCH`, `market://search`).

Index rebuilds only on package or contact change (`LauncherApps.Callback`, `ContentObserver`), off the main thread; normalization strips diacritics and maps Hebrew final letters (ך→כ, ם→מ, ן→נ, ף→פ, ץ→צ).

## Prediction engine

A small, explainable on-device ranker: hand-built features, one softmax over every launchable app, weights fitted nightly in batch from the full launch log — no online learning on skipped suggestions, which would train the model against its own top picks.

**Training data: every launch, from every source**

- Blink's own launch log (gesture, dock, search, drawer, widget, shortcut): always on, no permission.
- Usage access (opt-in): `UsageStatsManager.queryEvents` adds launches from notifications and other apps. Raw `ACTIVITY_RESUMED` events are noisy (in-app screen changes, share sheets, returns from recents), so they are collapsed into foreground sessions per package (gap \< 2 s merges), non-launchable packages and Blink itself are dropped, and sessions within 2 s of a Blink-logged launch are de-duplicated.
- History import on grant takes whatever the OS kept (often only 1–2 weeks, varies by OEM) — never promised as 30 days.
- Privacy filter before storage and scoring: hidden apps, locked private-space apps and paused work apps never enter the log, the slots, or search ranking.

**Features per candidate app**

| Feature | Computation |
| --- | --- |
| Time of day | Circular kernel density over past launch hours (σ ≈ 1 h), separate weekday / weekend |
| Transition | P(app \| previous foreground app), smoothed Markov counts |
| Just left | 1 if this app was foreground in the last 10 min — learned weight, not a hard rule |
| Recency | exp(−Δt / τ), half-life 3 days |
| Frequency | log(1 + launches in last 28 days) |
| Context | Match rate with current headset / Bluetooth audio / charging state |

```
P(a \mid c) = \frac{\exp(\mathbf{w}^\top \mathbf{x}_{a,c})}{\sum_{b \in A} \exp(\mathbf{w}^\top \mathbf{x}_{b,c})}
```

**Fitting**

1. Day 1: hand-tuned weights (time 1.0, transition 1.2, recency 0.8, frequency 0.6, context 0.5, just-left 0.3).
2. Nightly `WorkManager` job (charging + idle): maximize the log-likelihood of each logged launch against all launchable apps in its context, L2 1e-3, \~50 L-BFGS iterations; 3,000 launches × 300 apps runs in well under a second.
3. A new weight vector ships only if replay hit@5 on the last 7 days does not drop; otherwise keep the old one.

**From scores to slots (stability)**

- Slot positions are ordered by thumb reach; the highest-probability app takes the easiest slot.
- Hysteresis: an app holding a slot keeps it unless a challenger beats it by ≥ 20% relative probability on 3 consecutive scorings.
- Freeze while visible: scores never apply while the arc, row or search is on screen.
- Pinned slots never move; "never suggest" apps are excluded.
- Recompute on home `ON_RESUME` and on context change (headset, BT, charger), off the main thread, ≤ 5 ms.

**Evaluation (in** **`:core:prediction`** **tests and the stats screen)**

- hit@1, hit@5 and MRR on replay of all launch sources (live hit rate is inflated because the slots shape what you open).
- Slot churn: slot changes per day, target ≤ 6.
- Time-to-launch per source — the north-star metric.

v2 option: a gradient-boosted or TFLite model only if replay shows ≥ 5 points of hit@5 gain.

## UI, motion and theming

Three surfaces only — home, the drawer/search sheet, settings — and the system's own look (font, dynamic color, monochrome icons) so Blink feels native rather than themed.

**Surfaces**

- Home: wallpaper, dock, optional pages. Long-press on an icon = its shortcuts; pinch in on home = edit mode (widgets, wallpaper, pages, settings). Press-and-hold on empty space is reserved for the gesture arc (120 ms threshold, tuned on device), so the two never compete.
- Drawer/search: one bottom sheet; search at the bottom, results above, A–Z list behind.
- Settings: one page, ≤ 25 options in 5 groups (Launch, Home, Search, Look, About).
- Onboarding: 3 screens — set as default home, usage access (shows what it improves), pick a layout preset.

**Motion**

- Springs only; every animation is interruptible and driven by finger velocity.
- Arc slots scale in from the touch point in ≤ 120 ms, staggered by 15 ms; the slot under the finger grows 15% with a haptic tick (`HapticFeedbackConstants.SEGMENT_TICK`, `CLOCK_TICK` fallback).
- Launch uses `ActivityOptions.makeScaleUpAnimation` from the slot or icon bounds.
- Respect the system animation scale and reduced-motion setting: the arc then appears without scale.

**Theme (`:core:ui`)**

- Material 3 with `dynamicColorScheme` (all supported devices are Android 12+); modes light, dark, black (OLED).
- System font by default; no bundled fonts.
- Tokens: spacing 4/8/12/16/24, 3 radii, 3 icon sizes, exposed via `BlinkTheme.tokens`.
- Icons: adaptive icon → shape mask → themed monochrome (if on) → icon pack override; rendered once to `ImageBitmap`, cached in an LRU capped at 24 MB by byte size.
- Blur: `Window.setBackgroundBlurRadius` behind the sheet when `WindowManager.isCrossWindowBlurEnabled` is true; otherwise a 60% scrim. (Compose/Haze blur cannot blur the wallpaper — it is a separate surface.)
- Edge-to-edge everywhere, transparent system bars, `WindowInsets` APIs.

## Architecture

Six modules, not 17: home, arc, search and drawer share state and gestures, so they live in one feature module with a package per surface; the two pure-JVM modules hold everything worth unit-testing.

\[embedded content: module graph · 6 modules (+ :benchmark)\]

Data flows one way: Room and the platform are the source of truth, repositories expose `Flow`, one `ViewModel` per surface reduces to an immutable `UiState`, Compose renders it.

**Rules**

- `:core:prediction` and `:core:model` are plain Kotlin JVM modules — no Android imports, so the ranker, hysteresis and search matcher run in milliseconds in tests.
- `:core:data` is the only module that touches Android system services (`LauncherApps`, `AppWidgetManager`, `UsageStatsManager`, `ContactsContract`).
- Each surface package: `XxxScreen(state, onAction)` (stateless, previewable) + `XxxViewModel` exposing `StateFlow<XxxUiState>` via `stateIn(WhileSubscribed(5_000))`; actions are a sealed interface.
- `LaunchUseCase` is the single launch path: start the activity, log source + time-to-launch, update the query→choice table.
- Hot paths (icon rendering, search index, scoring) on `Dispatchers.Default`, never in composition.
- Two convention plugins in `build-logic/` (`blink.android`, `blink.jvm`); a module's `build.gradle.kts` stays under 10 lines. Split `:feature:launcher` only if build times force it.

## Tech stack and platform notes

Kotlin only, Compose for all UI except widget host views; `minSdk 31` (Android 12) removes every fallback for dynamic color, splash, window blur and `RenderEffect`; `targetSdk`/`compileSdk 36`. Versions: latest stable at kickoff, pinned in `gradle/libs.versions.toml`, bumped by Renovate.

| Concern | Choice | Why |
| --- | --- | --- |
| Language | Kotlin 2.x (K2), Coroutines + Flow | One language, structured concurrency |
| UI | Jetpack Compose (BOM), Material 3 | Declarative, fast to iterate |
| Gestures | Raw `pointerInput` + `awaitEachGesture` for the arc, drag and letter rail | Full control over thresholds and velocity |
| Widgets | `AppWidgetHost` + `AppWidgetHostView` inside `AndroidView` | Widgets are Views; no Compose equivalent |
| Stable UI models | kotlinx.collections.immutable | Lets Compose skip list recomposition |
| Navigation | None beyond state: 3 surfaces switch on a sealed `Surface` state | A launcher has no back stack worth a nav library |
| DI | Hilt + KSP | Compile-time graph, ViewModel + WorkManager integration |
| Database | Room (KSP) | Layout, overrides, launch log, query→choice table |
| Settings + weights | DataStore + kotlinx.serialization | Typed, atomic, Flow-based |
| Background | WorkManager | Nightly model fit, log pruning |
| Per-app language | AppCompat (`AppCompatDelegate.setApplicationLocales`) | Back-ports per-app locales to API 31–32 |
| Startup | Baseline Profile plugin + ProfileInstaller | Faster home re-entry and first drawer open |
| Debug only | LeakCanary, Timber | Launchers live for days; leaks matter |
| Tests | JUnit 4, kotlin.test, Turbine, Robolectric, Roborazzi, Macrobenchmark | Fast JVM tests, a few screenshot checks, local perf runs |
| Static analysis | Spotless + ktlint, detekt + Compose rules, Android Lint (warnings as errors) | One style, enforced |

**Platform gotchas built into the plan**

- App shortcuts: `LauncherApps.getShortcuts` works only while Blink is the default home (`hasShortcutHostPermission()`); search and slots skip shortcuts until then.
- Widgets: `bindAppWidgetIdIfAllowed` usually returns false for a third-party launcher → launch `ACTION_APPWIDGET_BIND`, then `ACTION_APPWIDGET_CONFIGURE` if the provider has a configure activity; report sizes with `updateAppWidgetSize(List<SizeF>)`.
- Icon drag on home: custom drag state, not Compose `dragAndDropSource/Target` (that is the cross-app platform DnD with `ClipData` and system shadows).
- Package visibility `<queries>`: MAIN/LAUNCHER intent, icon-pack intents (`org.adw.launcher.THEMES`, `com.novalauncher.THEME`), and the messenger packages used for contact actions.
- Private space: `ACCESS_HIDDEN_PROFILES` + default home role, `LauncherApps.getLauncherUserInfo`, `ACTION_PROFILE_AVAILABLE`/`UNAVAILABLE` broadcasts, `UserManager.isQuietModeEnabled`.
- Notification shade: `expandNotificationsPanel` via reflection on `statusbar` (needs `EXPAND_STATUS_BAR`), wrapped in `runCatching`, fallback to search.

## i18n and RTL

English and Hebrew ship in v1 with full RTL; a new language is one translated `strings.xml` plus one line in `locales_config`.

- Strings: Android resources only, English source in `values/`, Hebrew in `values-iw/`; one file per module.
- Plurals via `pluralStringResource`; numbers, dates and times via `android.icu` formatters — no string concatenation.
- Per-app language: AGP `generateLocaleConfig = true`; the single activity extends `AppCompatActivity` with `autoStoreLocales` so `setApplicationLocales` works on API 31–32 too.
- RTL: `supportsRtl="true"`, only `start`/`end`, Compose mirrors layout; directional icons `autoMirror`. The arc mirrors (easiest slot follows the thumb side), the letter rail moves to the left edge, page swipes reverse.
- Mixed scripts: app names wrapped with `BidiFormatter.unicodeWrap`.
- Search: diacritic and Hebrew final-letter normalization, wrong-layout mapping and phonetic transliteration (see Search). Label indexing in a second locale is not relied on — most apps ship no Hebrew label.
- Fast-scroll index groups by script: Latin, Hebrew, digits, other.
- Checks: Lint `MissingTranslation` as error; pseudolocales `en-XA` and `ar-XB` in debug; Roborazzi screenshots of home, arc and search in `he` + dark.
- Translation: edit XML directly while there are 2 languages; adopt Weblate only when a third language is added.

## Permissions, privacy and performance

Blink works with zero runtime permissions; each permission below unlocks one thing, and the 5 that need your consent are asked only when that thing is first used.

| Permission | Type | Unlocks | If denied |
| --- | --- | --- | --- |
| `<queries>` (launcher, icon packs, messengers) | Manifest | App list without `QUERY_ALL_PACKAGES` | — |
| `PACKAGE_USAGE_STATS` | Special access | Day-1 predictions, previous-app slot, launches from outside Blink | Learns from Blink launches only |
| `READ_CONTACTS` | Runtime | Contacts in search | Contacts hidden |
| `CALL_PHONE` | Runtime | Call without the dialer screen | Opens the dialer pre-filled |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Special access | Notification dots | No dots |
| `BLUETOOTH_CONNECT` | Runtime | Bluetooth context signal | Signal skipped |
| `EXPAND_STATUS_BAR` | Normal | Swipe down → notifications | Swipe down → search |
| `ACCESS_HIDDEN_PROFILES` | Default-home grant | Private space (Android 15+) | Private space hidden |

Not requested, on purpose: `READ_CALL_LOG` (Play allows it only for default dialer/SMS apps), accessibility service, `READ_PHONE_STATE`, calendar, media.

**Privacy**

- No `INTERNET` permission — nothing can leave the device; Play data safety: no data collected.
- Launch log and model live in app-private storage, excluded from cloud backup via `dataExtractionRules`.
- Settings → Launch shows what was learned per app, with "Reset learning" and "never suggest".
- A local crash log (last 5 crashes, exportable via share sheet) replaces analytics.

**Performance budgets** (Macrobenchmark on a mid-range device, checked locally before each release)

| Metric | Budget |
| --- | --- |
| Home re-entry (press Home from an app) | ≤ 100 ms, 0 janky frames |
| Arc visible after the 120 ms hold | next frame (≤ 8.3 ms at 120 Hz) |
| Drawer open with keyboard | keyboard and sheet settle together, 0 frames over 8.3 ms (P95) |
| Search per keystroke (300 apps + 1,000 contacts) | ≤ 4 ms |
| Slot recompute | ≤ 5 ms |
| Cold start to first home frame (rare) | ≤ 600 ms |
| Memory (PSS, idle on home) | ≤ 120 MB, icon cache capped at 24 MB |
| Release APK (R8 full mode) | ≤ 6 MB |

How: app list, icons and search index stay warm in memory; index rebuilt only on change; stable keys in lazy layouts; no allocation in draw or gesture callbacks; Baseline Profiles for the home → arc → launch and home → search → launch journeys.

## Testing and solo dev workflow

Process sized for one developer: every push runs format, lint and JVM tests in under 6 minutes; performance is checked locally before each release, not nightly in the cloud.

**Tests that matter**

- `:core:prediction` (pure JVM): each feature extractor, the softmax fit, hysteresis, the privacy filter, and a replay test asserting hit@5 and slot churn on fixture logs. This is the most important test suite in the project.
- Search matcher (pure JVM): table-driven cases for prefix, initials, typos, wrong-layout and Hebrew phonetic matches.
- `:core:data`: Room DAO and migration tests (`exportSchema = true`), usage-event session collapsing with recorded fixtures.
- ViewModel: Turbine on `uiState` with fakes.
- UI: Compose tests for the arc gesture (press, glide, release, cancel), folder create, search launch; Roborazzi screenshots of 4 key screens in light/dark × en/he.
- Macrobenchmark: home re-entry, arc open, drawer + keyboard, search typing.

**CI (GitHub Actions, on every push)**

1. `spotlessCheck` + `detekt`
2. `lintRelease`
3. `testDebugUnitTest` + `verifyRoborazziDebug`
4. `assembleRelease` with R8 full mode and an APK size check

**Working rules**

- Trunk-based on `main`, small commits, Conventional Commits for an automatic changelog.
- Renovate monthly, grouped (Compose, AndroidX, Kotlin, tooling).
- Dogfood every build as your own daily launcher; the stats screen is the feedback loop.
- Release: signed AAB from CI, Play internal track → closed beta → production.

## Milestones and risks

Six phases, each ending in a build you use as your own daily launcher; the gesture and prediction arrive in phase 3 so the idea is proven on real use before home-screen parity work.

1. **Foundation** — 2 convention plugins, version catalog, CI, `:core:ui` theme, a home that can be set as default. Exit: `ROLE_HOME` works, CI green.
2. **Fast basics** — app list, icon cache, dock, drawer + search (prefix, initials, wrong layout), launch log with time-to-launch. Exit: daily-drivable, time-to-launch measured.
3. **Blink gesture + prediction v1** — arc, letter rail, hand-tuned weights, hysteresis, replay test. Exit: the arc opens ≥ 50% of your launches after one week.
4. **Home parity** — drag, page presets, folders, widgets, shortcuts, work profile, contacts in search, notification dots. Exit: every P0 done.
5. **Prediction v2 + polish** — usage import with session collapsing, nightly fit, private space, phonetic search, icon packs, blur, Hebrew/RTL pass, TalkBack actions. Exit: hit@5 ≥ 65% on replay, all budgets met.
6. **Release** — Play listing in en + he, closed beta, production. Exit: crash-free sessions ≥ 99.8%.

| Risk | Impact | Mitigation |
| --- | --- | --- |
| Users never discover press-and-hold | The core idea goes unused | Onboarding ends with a 5-second interactive try; a one-time pulse hint on home for the first 3 days |
| Accidental launches on release | Wrong app opens | Select only after ≥ 24 dp glide into a slot; releasing near the start point cancels |
| Gesture invisible to TalkBack | Inaccessible core feature | Custom accessibility actions "Open suggestion 1–5"; with TalkBack on, the suggestion row shows by default |
| Slots feel random in week 1 | Trust lost early | Arc fills only after 20 logged launches; until then it shows dock apps + most-used |
| Users decline usage access | Weaker predictions | Learn from Blink launches; re-ask once after 7 days showing the measured gain |
| Some OEMs limit gesture navigation or animations for third-party launchers | Less smooth than stock | Detect and explain in onboarding; polish 3-button nav too |
| Notification-shade reflection breaks on a new Android | Swipe down stops working | `runCatching` fallback to search |
| Scope creep | Never ships, stops being simple | The cut list below is the contract; adding a feature needs a time-to-launch argument |

## Deliberately not built

Each item below was in an earlier draft and was removed because it adds settings, permissions or surfaces without making launching faster.

| Removed | Why |
| --- | --- |
| At-a-glance strip (date, alarm, event, media, battery, context card) | Clutter on a calm home; media duplicates the shade; context now feeds the arc |
| Calculator, unit conversion, `!bang` prefixes, "timer 5" commands | Kvaesitso's territory; does not open apps faster |
| Calendar and file search | Two more permissions, no launch gain |
| Clipboard chip | Android 12+ shows a "pasted from clipboard" toast on every read |
| App pairs | `FLAG_ACTIVITY_LAUNCH_ADJACENT` from a launcher only works when split screen is already active |
| T9 dial pad, swipe-to-call rows, dual-SIM picker | Duplicate paths; the system dialer already asks for the SIM |
| Direct-call home shortcuts as a custom type | Contacts and messengers already pin these via `PinItemRequest` |
| Double-tap to lock (accessibility service) | Play review risk for a minor gesture |
| Flashlight and quick settings panels | The system Quick Settings is one swipe away |
| Free grid editor, wallpaper parallax, lock layout, drawer categories | Settings sprawl; 3 grid presets instead |
| Notification dot counts | Unreliable across apps; dots only |
| Bundled fonts | A launcher should match the system font |
| 17-module architecture, CODEOWNERS, ADR folder, Crowdin, nightly cloud benchmarks, 80% coverage gate | Team process for a solo project; replaced by 6 modules and focused tests |
| Online learning from skipped suggestions | Biased: trains the model against its own top picks; replaced by a nightly softmax fit on all launches |
