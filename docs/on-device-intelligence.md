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

## Search intent and auto-open

Search ranking and learned auto-open share `SearchLearning`. Manual selections for a query and its
extensions share evidence when their common prefix has at least three characters. For example,
selecting Camera once for `מצל` and once for `מצלמה` establishes the same preference for `מצלמ`.
Two-letter stems remain separate, and synthetic prefix votes are never stored.

Two consistent manual selections establish an app preference; competing visible results require
a three-to-one evidence margin. Contact cards still need at least three selections and never make
a call automatically. Published shortcut selections also train ranking, but shortcuts and settings
are not executed automatically. A unique exact app name can open without training unless another
visible result has the same full name. Exact app names continue to outrank learned prefixes.

Automatic app launches are logged for usage prediction but do not add query-choice evidence, so the
launcher cannot reinforce its own guesses. Successful manual app and shortcut launches train the
search history. Existing saved choices remain usable without a database migration.

Auto-open waits 450 ms after typing stops for queries of three or more characters, and 650 ms for
shorter queries. Query changes, dragging, leaving the drawer, or leaving the foreground cancel the
pending attempt. Contact lookup is skipped when contact search is disabled, and the query is checked
again after contact lookup before any launch.

## Bounded learning storage and daily maintenance

`LearningLimits` bounds learning data separately from the user's home layout and settings:

| Data | Age limit | Record limit |
|---|---|---|
| Launch history | 28 days | 6,000 newest launches |
| Query-choice summaries | 60 days without selection | 512 most recently selected query/target pairs |

Age and capacity limits both apply inside write transactions; whichever is reached first removes
older data. Bulk imports keep the newest records regardless of input order. Reads are also capped,
so a legacy database cannot load an unlimited history before its first cleanup. Usage-event import
retains at most 12,000 raw resume events in memory before collapsing them into launch sessions.

Stored app/shortcut keys are limited to 512 UTF-8 bytes, source names to 32 bytes, and queries to
128 characters / 256 UTF-8 bytes. Oversized entries are skipped rather than truncating identities.
Together with a 64-byte allowance per row for fixed fields, the record caps budget less than 4 MiB
for logical learning payload. SQLite indexes, page overhead, and unrelated layout data are outside
that payload budget; this is not a four-megabyte limit on the entire database file.

Query summaries aggregate selections instead of storing one row per keystroke or repeated choice.
Counts saturate at 16, lose half their effective weight every 14 days of inactivity, and expire at
60 days. A new selection weakens competing targets for the same query. Aging is calculated on read,
not by repeatedly rewriting every counter. A subsequent selection stores its aged count plus one,
so old confidence does not suddenly return. Invalid and future-dated evidence cannot gain weight.

The existing unique WorkManager job requests maintenance once a day while charging, idle, and not
low on battery. Android can defer the job until those constraints are met; write-time limits still
apply. Maintenance prunes before fitting, skips fitting when there are no launches newer than the
last fit, and retains the existing held-out replay gate for replacement model weights.

Deleted pages can be reused without rewriting the database. Physical compaction (`VACUUM`) is
attempted only during the constrained daily job when at least 1 MiB and 25% of database pages are
free. It runs outside the pruning transaction and yields to database contention. There is no new
alarm, polling timer, or additional periodic job.

`LearningLimitsTest`, `LearningRetentionTest`, and `SearchLearningTest` cover payload bounds,
real Room/SQLite pruning, old oversized data, import ordering, counter saturation, confidence aging,
Hebrew-prefix transfer, exact-name collisions, and conflicting choices.
