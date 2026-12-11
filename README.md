# Blink AI

**An Android home screen that learns which apps you reach for.**

Hold an empty spot on Home, glide to a suggestion, and release to open it. Predictions are computed on your phone.

Android 12+ · English and Hebrew · Right-to-left support

## Get started

1. Install a Blink AI build. If you're working from source, see [Build and test](#build-and-test).
2. Open Blink AI and follow the prompt to make it your default Home app. You can switch back in Android's Default apps settings.
3. Swipe up to open the app drawer and search. To try the prediction arc, hold an empty spot on Home and glide to an app before lifting your finger.

## Make it yours

- Arrange apps in the dock or on Home, create folders, and add widgets or app shortcuts. See [Move icons and pin actions](docs/icon-movement.md).
- Browse the drawer as an A–Z list, a grid, or swipeable pages. Search for apps and shortcuts, or contacts if you grant access.
- Choose Blink, Google, or wallpaper colors and switch between system, light, dark, and black themes.
- Use voice if your phone has a supported recognizer. Search can still be used without a microphone or contacts permission.
- Save a layout file in Blink's Settings to keep your Home arrangement, dock, and settings. This export leaves out widget instances, launch history, and the learned model.

## Privacy and permissions

Blink does not request direct network access. App predictions run on the device. Optional Android Usage Access helps Blink learn from apps opened outside the launcher; contact search and voice need their respective permissions.

Blink's own voice feature uses on-device recognition by default when available. If you opt into your configured speech provider, or use Android's assistant speech integration, that provider may process audio online. Web search, maps, and messages open in other apps, which have their own privacy settings.

A layout backup can reveal which apps you use and any names you've given your folders, so only share it if you mean to. Restoring a layout does not turn on direct calling or switch speech providers on this device.

[Privacy policy](docs/privacy-policy.md) · [How prediction, search, and voice work](docs/on-device-intelligence.md) · [Architecture and validation](docs/architecture.md) · [License](LICENSE)

## Build and test

GitHub CI runs the audit, formatting, lint, tests, screenshot checks, and a release build.

For developers building from source: use JDK 17 and an Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`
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
