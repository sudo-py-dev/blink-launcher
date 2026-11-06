# Prediction, search and voice

Blink's next-app prediction is already a trainable, seven-feature softmax ranker.
It learns launch frequency, recency, time, weekday, recent app transitions and
headset/charging context. The existing nightly worker fits weights on the phone.
All installed, visible apps are eligible; prediction has no app allowlist.

This update fixes the mismatch between the training loss and its regularization
gradient. Replacement weights must preserve held-out hit@1, hit@5 and mean
reciprocal rank. Future-dated records are ignored, records are ordered, and
transitions are learned only within 30-minute sessions. Invalid weights and
screen-time values cannot introduce NaNs. Cold-start suggestions now include
recent notifications and can fill from all eligible installed apps, so a new
messaging app can appear before a launch history exists.

## Small text model

`TinyTextModel` fits character bigram/trigram TF-IDF vectors to installed app
labels and a curated English/Hebrew task vocabulary. Voice app lookup merges
normal search matches with cosine-similarity suggestions, deduplicates them and
shows at most four choices. Model fitting and inference run on a background
dispatcher; fitting is cached until the installed vocabulary changes.

This is a small statistical retrieval model, not a neural language model or a
fine-tuned pretrained transformer. It requires no model download or native ML
runtime. It handles approximate app names; it does not understand arbitrary
instructions or generate message text. Suggestions never authorize calls,
messages or guessed app launches. Speech recognition still uses the configured
Android recognizer and its existing on-device preference.

A neural replacement needs a licensed, task-specific English/Hebrew intent and
entity dataset, unknown-command evaluation, and physical-device latency/memory
measurements. Google's [MediaPipe text classifier guide](https://developers.google.com/edge/mediapipe/solutions/text/text_classifier/android)
requires a trained model whose categories match the task; a generic pretrained
sentiment classifier does not supply launcher intents or contact entities.
No neural-model accuracy or phone latency claim is made by this change.

## App coverage

Task-word aliases cover messaging, email, navigation, calendars, notes, browsers
and photos. They are attached to package ids, so aliases never invent an app
that is not installed. Other installed apps remain searchable by their labels,
phonetics, keyboard layout and approximate spelling, and eligible for prediction.
Exact names outrank learned prefixes. Transposed letters count as one typo and
alias rows cannot consume multiple result slots.

Contact chat integrations include WhatsApp, WhatsApp Business, Telegram,
Telegram X, Telegram's direct-download client and Signal. Contact rows are offered
only if the provider exposes the matching MIME row and Android resolves an
activity in that package. Installation alone does not guarantee contact support.
Other chat apps have vocabulary coverage, not fabricated deep links.

Voice accepts commands such as `send a message to Alex on WhatsApp`,
`text Alex via WhatsApp Business`, `שלח הודעה לדני בטלגרם`, `take me to Maps`,
and `look up coffee`. Contact actions require an explicit choice. A requested
messenger without a matching contact handle does not fall back to SMS.
Contact prediction retains the existing per-person/action learning; it does not
learn a separate preference for each messenger.

Search gives the best match a labeled, outlined card, adds spacing between app
tiles, and explains an empty local result set in English and Hebrew.

## Verification

Run `./gradlew :core:prediction:test :core:model:test :core:data:testDebugUnitTest
:feature:launcher:compileDebugKotlin`. To render search examples, run
`BLINK_GALLERY=1 ./gradlew :feature:launcher:testDebugUnitTest
--tests '*ScreenGalleryTest.drawerScreens' -Proborazzi.test.record=true`.

JVM tests cover future-record exclusion, stale-session transitions, invalid
inputs, approximate vocabulary retrieval, exact-name precedence, transposition
errors, alias deduplication and explicit messenger parsing. Contact routing still
needs verification on devices with the corresponding apps and synced contacts.
