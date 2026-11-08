# Blink AI Google Play release

Release: 0.3.1-beta (version code 6), package `com.blink.launcher`, target API 36.
The signed bundle is built from the current working tree, including the existing v12 changes.

## Legal and privacy

About includes offline privacy, proprietary app license, third-party licenses and MASSIVE CC BY 4.0 attribution, plus support/privacy contact sudopydev@gmail.com.

Publish `privacy-policy.html` on a permanent, public HTTPS page (no login, geoblocking or PDF) and enter that URL in Play Console. Keep that public text synchronized with the bundled policy. A bundled policy alone does not complete the store listing requirement. Confirm your Play developer identity and support email in the listing.

## Play Console declarations to complete

- Complete Data safety using the shipped build and actual speech providers. On-device-only processing is not off-device collection. Do not blindly declare “no data collected” solely because Blink AI lacks Internet permission: optional delegated speech, support emails and explicitly shared diagnostics need review against Google’s definitions and exceptions.
- No account creation, ads, analytics, in-app purchases or backend is implemented. Account deletion requirements should be answered according to that behavior, not by inventing an account flow.
- Complete content rating, target audience, app access instructions and ads declaration. Choose the actual intended audience; this build has not been prepared as a child-directed app.
- Explain contacts (people search and commands), microphone (user-started recognition), optional direct calls, usage access (on-device predictions) and notification access (dots and predictions). No SMS/call-log or broad `QUERY_ALL_PACKAGES` permission is requested.
- Check any permission/foreground service declarations requested by Play for the final merged manifest, including transitive WorkManager components. The unused LiteRT Play model-download foreground service and its data-sync permission are removed because v12 ships in assets. Supply reviewer instructions and videos if requested. Do not claim unused SDK services are core app functionality.
- Use Play App Signing and the upload key matching the existing app registration. Version code 6 must exceed every version already uploaded to that registration; raise it and rebuild if necessary.
- Upload first to internal testing, review pre-launch reports, test on physical devices (home role, assistant role, contacts/calls, speech providers, notification dots, layouts), and verify 16 KB native compatibility. Bundle creation does not establish Google Play approval.

## v12 beta limitation

`command_nlu/config.json` selects `command-v12.tflite`. Its deployment is marked approved, but strict calibration criteria remain unmet. Keep the beta designation and confirmation behavior; do not present command interpretation as infallible.

## References

- https://support.google.com/googleplay/android-developer/answer/10144311
- https://support.google.com/googleplay/android-developer/answer/10787469
- https://developer.android.com/google/play/requirements/target-sdk
