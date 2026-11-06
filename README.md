# Blink Launcher

Open the app you want in one touch: press and hold anywhere on home, glide to one of 5 predicted
apps, release. On-device learning only, no INTERNET permission. English and Hebrew with full RTL.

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
