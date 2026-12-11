# Developing Blink AI

Blink AI is written in Kotlin with Jetpack Compose. GitHub Actions (`build.yml`) runs the audit, formatting, lint,
tests, screenshot checks and a release build.

## Requirements

- JDK 17
- Android SDK with `platforms;android-37.2` and `build-tools;37.0.0` (set `sdk.dir` in
  `local.properties`)

## Build and test

```bash
./gradlew installDebug                 # build and install on a connected phone
./gradlew test testDebugUnitTest       # JVM tests (prediction, search, grid)
./gradlew :feature:launcher:verifyRoborazziDebug   # screenshot checks
./gradlew :feature:launcher:recordRoborazziDebug   # re-record screenshots after a UI change
./gradlew lintRelease spotlessCheck
./gradlew assembleRelease bundleRelease  # signed when keystore.properties exists
```

A phone with a release-signed Blink AI cannot accept a debug-signed update under the same
package name. With the local release key configured, use `./gradlew :app:installRelease` to
update it while keeping launcher data. Use the same signing key as the installed build.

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

More detail: [Architecture and validation](architecture.md) ·
[How prediction, search and voice work](on-device-intelligence.md) ·
[Move icons and pin actions](icon-movement.md)

## Signing

Local builds read `keystore.properties` (gitignored):

```properties
storeFile=keystore/release.jks
storePassword=…
keyAlias=blink
keyPassword=…
```

## Release

Push a tag that matches `versionName` (for example `v0.0.1`). The Release workflow runs the release
gate, verifies the signatures, and publishes a GitHub release with one APK per CPU type
(`arm64-v8a`, `armeabi-v7a`, `x86_64`), a universal APK, and a `.sha256` file for each.

It needs these secrets in the `release` environment: `BLINK_KEYSTORE_BASE64` (`base64 -w0 keystore/release.jks`), `BLINK_KEYSTORE_PASSWORD`,
`BLINK_KEY_ALIAS`, `BLINK_KEY_PASSWORD`, and optionally `PLAY_SERVICE_ACCOUNT_JSON` to upload to
the Play internal track. Play listing text lives in `fastlane/metadata/android/` (en-US, iw-IL).
See [Google Play release](google-play-release.md).

Keep a backup of `keystore/release.jks` and its passwords: without them no update can ship to the
same Play listing.
