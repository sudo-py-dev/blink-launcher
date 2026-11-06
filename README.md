# Blink Launcher

Open the app you want in one touch: press and hold anywhere on home, glide to one of 5 predicted
apps, release. On-device learning only, no INTERNET permission. English and Hebrew with full RTL.

## Organize your launcher

Move apps between home and the bottom dock, reorder dock icons, and arrange icons across drawer
pages. App-provided actions can be pinned to home from their long-press menu.

- [Moving icons and pinning actions](docs/icon-movement.md)
- [Code map, shared helpers, and validation](docs/architecture.md)
- [On-device intelligence](docs/on-device-intelligence.md)

## Build (Gradle CLI, no Android Studio needed)

Requirements: JDK 17 and an Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`
(set `sdk.dir` in `local.properties`).

```bash
./gradlew installDebug                 # build and install on a connected phone
./gradlew test testDebugUnitTest       # JVM tests (prediction, search, grid)
./gradlew :feature:launcher:verifyRoborazziDebug   # screenshot checks
./gradlew :feature:launcher:recordRoborazziDebug   # re-record screenshots after a UI change
./gradlew lintRelease spotlessCheck
./gradlew assembleRelease bundleRelease  # signed when keystore.properties exists
```

A phone with a release-signed Blink cannot accept a debug-signed update under the same package
name. With the local release key configured, use `./gradlew :app:installRelease` to update it while
preserving launcher data. Use the same signing key as the installed build.

Run `./scripts/release-gate.sh` before releasing. It checks formatting, JVM and Android unit tests
(including system-service fault injection and the source guard scan), lint, and release builds.

On a mid-range device, before each release:

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest   # performance budgets
./gradlew :app:generateBaselineProfile                       # refresh the Baseline Profile
```

## Modules

| Module | What |
|---|---|
| `:app` | Activity, pin-request activity, Application (WorkManager, crash log) |
| `:feature:launcher` | Home, arc, drawer/search, settings, onboarding, stats |
| `:core:ui` | Theme and tokens |
| `:core:data` | The only module touching Android system services; Room, DataStore |
| `:core:model` | Plain Kotlin models and grid arithmetic |
| `:core:prediction` | Plain Kotlin ranker, slot hysteresis, nightly fit, search matcher |
| `:benchmark` | Macrobenchmarks and the Baseline Profile generator |

## Signing

Local builds read `keystore.properties` (gitignored):

```properties
storeFile=keystore/release.jks
storePassword=…
keyAlias=blink
keyPassword=…
```

CI (`.github/workflows/release.yml`, on `v*` tags) needs repository secrets
`BLINK_KEYSTORE_BASE64` (`base64 -w0 keystore/release.jks`), `BLINK_KEYSTORE_PASSWORD`,
`BLINK_KEY_ALIAS`, `BLINK_KEY_PASSWORD`, and optionally `PLAY_SERVICE_ACCOUNT_JSON` to upload to
the Play internal track. Play listing text lives in `fastlane/metadata/android/` (en-US, iw-IL).

Keep a backup of `keystore/release.jks` and its passwords: without them no update can ship to the
same Play listing.
