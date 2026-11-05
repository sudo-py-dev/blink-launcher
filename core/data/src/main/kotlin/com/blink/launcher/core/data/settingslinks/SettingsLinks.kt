package com.blink.launcher.core.data.settingslinks

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.blink.launcher.core.data.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** A system settings page reachable from search ("wifi", "בלוטוס"). */
data class SettingsLink(
    val id: String,
    val label: String,
    /** Extra words that find it, in English and Hebrew. */
    val keywords: List<String>,
    val action: String,
)

@Singleton
class SettingsLinks
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val all: List<SettingsLink> by lazy {
            ENTRIES.map { (id, label, action, words) -> SettingsLink(id, context.getString(label), words, action) }
        }

        fun open(link: SettingsLink): Boolean =
            runCatching { context.startActivity(Intent(link.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

        private data class Entry(
            val id: String,
            val label: Int,
            val action: String,
            val keywords: List<String>,
        )

        private companion object {
            val ENTRIES =
                listOf(
                    Entry(
                        "wifi",
                        R.string.link_wifi,
                        Settings.ACTION_WIFI_SETTINGS,
                        listOf("wifi", "wi-fi", "wireless", "internet", "וייפיי", "וויפי", "אינטרנט", "רשת"),
                    ),
                    Entry(
                        "bluetooth",
                        R.string.link_bluetooth,
                        Settings.ACTION_BLUETOOTH_SETTINGS,
                        listOf("bluetooth", "bt", "pair", "בלוטוס", "בלוטות׳", "התאמה"),
                    ),
                    Entry(
                        "battery",
                        R.string.link_battery,
                        Intent.ACTION_POWER_USAGE_SUMMARY,
                        listOf("battery", "power", "charge", "סוללה", "טעינה"),
                    ),
                    Entry(
                        "display",
                        R.string.link_display,
                        Settings.ACTION_DISPLAY_SETTINGS,
                        listOf("display", "screen", "brightness", "תצוגה", "מסך", "בהירות"),
                    ),
                    Entry(
                        "sound",
                        R.string.link_sound,
                        Settings.ACTION_SOUND_SETTINGS,
                        listOf("sound", "volume", "ringtone", "vibrate", "צליל", "עוצמה", "רינגטון", "רטט"),
                    ),
                    Entry(
                        "apps",
                        R.string.link_apps,
                        Settings.ACTION_APPLICATION_SETTINGS,
                        listOf("apps", "applications", "אפליקציות", "יישומים"),
                    ),
                    Entry(
                        "location",
                        R.string.link_location,
                        Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                        listOf("location", "gps", "מיקום"),
                    ),
                    Entry(
                        "mobile",
                        R.string.link_mobile,
                        Settings.ACTION_DATA_ROAMING_SETTINGS,
                        listOf("mobile data", "cellular", "roaming", "sim", "נתונים", "סלולרי", "נדידה"),
                    ),
                    Entry(
                        "airplane",
                        R.string.link_airplane,
                        Settings.ACTION_AIRPLANE_MODE_SETTINGS,
                        listOf("airplane", "flight", "טיסה"),
                    ),
                    Entry(
                        "storage",
                        R.string.link_storage,
                        Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
                        listOf("storage", "space", "אחסון", "זיכרון"),
                    ),
                    Entry(
                        "security",
                        R.string.link_security,
                        Settings.ACTION_SECURITY_SETTINGS,
                        listOf("security", "lock", "fingerprint", "אבטחה", "נעילה", "טביעת אצבע"),
                    ),
                    Entry(
                        "privacy",
                        R.string.link_privacy,
                        Settings.ACTION_PRIVACY_SETTINGS,
                        listOf("privacy", "permissions", "פרטיות", "הרשאות"),
                    ),
                    Entry(
                        "date",
                        R.string.link_date,
                        Settings.ACTION_DATE_SETTINGS,
                        listOf("date", "time", "clock", "תאריך", "שעה"),
                    ),
                    Entry(
                        "language",
                        R.string.link_language,
                        Settings.ACTION_LOCALE_SETTINGS,
                        listOf("language", "keyboard", "שפה", "מקלדת"),
                    ),
                    Entry(
                        "accessibility",
                        R.string.link_accessibility,
                        Settings.ACTION_ACCESSIBILITY_SETTINGS,
                        listOf("accessibility", "talkback", "נגישות"),
                    ),
                    Entry("nfc", R.string.link_nfc, Settings.ACTION_NFC_SETTINGS, listOf("nfc", "tap to pay", "תשלום")),
                    Entry(
                        "default_apps",
                        R.string.link_default_apps,
                        Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
                        listOf("default apps", "ברירת מחדל"),
                    ),
                    Entry("vpn", R.string.link_vpn, Settings.ACTION_VPN_SETTINGS, listOf("vpn")),
                    Entry(
                        "cast",
                        R.string.link_cast,
                        Settings.ACTION_CAST_SETTINGS,
                        listOf("cast", "chromecast", "שידור", "הקרנה"),
                    ),
                    Entry(
                        "about",
                        R.string.link_about,
                        Settings.ACTION_DEVICE_INFO_SETTINGS,
                        listOf("about", "phone info", "android version", "אודות", "גרסה"),
                    ),
                    Entry(
                        "developer",
                        R.string.link_developer,
                        Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                        listOf("developer", "usb debugging", "מפתחים"),
                    ),
                )
        }
    }
