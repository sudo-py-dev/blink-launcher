package com.blink.launcher.core.prediction.search

/** Searchable task words; package ids prevent aliases from pointing to an unrelated installed app. */
object AppVocabulary {
    fun aliases(packageName: String): List<String> =
        when (packageName) {
            "com.whatsapp", "com.whatsapp.w4b" -> {
                listOf("whats app", "וואטסאפ", "ווטסאפ", "chat", "צאט")
            }

            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            -> {
                listOf("telegram", "טלגרם", "chat", "צאט")
            }

            "org.thoughtcrime.securesms" -> {
                listOf("signal", "סיגנל", "chat")
            }

            "com.viber.voip" -> {
                listOf("viber", "וייבר", "chat")
            }

            "com.discord" -> {
                listOf("discord", "דיסקורד", "chat")
            }

            "com.facebook.orca" -> {
                listOf("messenger", "מסנג׳ר", "chat")
            }

            "com.microsoft.teams", "com.Slack" -> {
                listOf("work chat", "team chat", "עבודה")
            }

            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging" -> {
                listOf("sms", "text messages", "messages", "הודעות", "מסרונים", "הודעות טקסט")
            }

            "com.google.android.gm", "com.microsoft.office.outlook" -> {
                listOf("email", "mail", "דואר", "אימייל")
            }

            "com.google.android.apps.maps", "com.waze" -> {
                listOf("navigation", "directions", "ניווט", "מפות")
            }

            "com.google.android.calendar", "com.samsung.android.calendar" -> {
                listOf("calendar", "schedule", "יומן")
            }

            "com.google.android.keep", "com.samsung.android.app.notes" -> {
                listOf("notes", "פתקים", "רשימות")
            }

            "com.android.chrome",
            "org.mozilla.firefox",
            "com.sec.android.app.sbrowser",
            -> {
                listOf("browser", "internet", "דפדפן")
            }

            "com.google.android.apps.photos", "com.sec.android.gallery3d" -> {
                listOf("photos", "gallery", "תמונות", "גלריה")
            }

            else -> {
                emptyList()
            }
        }
}
