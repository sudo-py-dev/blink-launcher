# Executable command schema (repository inspection, 2026-11-06)

`VoiceViewModel.run` is the existing execution boundary. `VoiceCommands` is a
fixed-grammar parser, separate from next-app prediction and `TinyTextModel`
retrieval. No neural runtime or experimental weights are connected to it yet.

| Intent | Slots | Existing executor |
|---|---|---|
| open_app | app | Visible `AppsRepository` entries; exact match or displayed choices |
| open_setting | setting | `SettingsLinks.all`; device settings front page |
| open_launcher_settings | none | Launcher settings navigation flag |
| call_contact | contact or phone | Permission-gated contacts lookup, explicit phone/person choice |
| message_contact | contact or phone, optional messenger | Explicit choice; SMS or exact provider messenger handle |
| search_web | query | `LaunchUseCase.searchWeb`, ACTION_WEB_SEARCH |
| home | none | Dismiss voice overlay to home |
| help | none | Existing command help UI |
| unknown | none | Abstain in future neural path; current parser may offer bare-name lookup |

System settings links open pages/panels; Blink does not directly flip toggles.
Available IDs: internet, wifi, volume, nfc, bluetooth, hotspot, airplane,
data_usage, mobile, vpn, cast, display, dark_mode, night_light, font_size,
wallpaper, sound, dnd, notifications, battery, battery_saver, storage, apps,
default_apps, home_app, location, security, privacy, accounts, date, language,
keyboard, accessibility, print, update, about, developer. OEM intents can fail;
`SettingsLinks.open` tries configured fallbacks.

Messenger identities come from `core/model/Contact.kt`: WhatsApp, WhatsApp
Business, Telegram, Telegram X, Telegram Web (direct-download package), Signal.
`ContactsRepository` requires a matching provider MIME row and resolvable
activity in the exact package. Never infer a handle from installation or change
an explicitly requested messenger to SMS.

`LaunchUseCase` also implements shortcut launching, app details/notification
settings, and Play Store search. Shortcuts require actual published/pinned IDs
and host permission; the current voice UI does not resolve spoken shortcut
names. These are not added as pilot intent classes. Message bodies, arbitrary
assistant questions, direct system toggles, app installation/uninstallation,
composed multi-action commands, and arbitrary deep links are unsupported.

`SpeechInput` returns only final utterances for command dispatch. Recognition
uses on-device speech by default, with explicit opt-in to the device provider.
Offline neural understanding would not guarantee offline speech recognition
when the user opts into a different provider.

Required deployment boundary: retain original utterance; token offsets must
round-trip into UTF-16 Kotlin substring indices (including surrogate pairs),
reject overflow instead of truncating, require a validated slot structure and
calibrated acceptance, reject negation/cancellation/multi-action input before
any fallback, and resolve dynamic entities through these existing executors.
A successful model abstention must not be treated as a load/inference failure.
Only genuine runtime failure may select a separately safety-gated parser.
