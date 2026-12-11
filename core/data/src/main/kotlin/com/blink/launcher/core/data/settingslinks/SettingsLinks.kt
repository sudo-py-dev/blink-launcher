package com.blink.launcher.core.data.settingslinks

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.blink.launcher.core.data.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** A system settings destination reachable from search ("wifi", "מצב כהה"). */
data class SettingsLink(
    val id: String,
    val label: String,
    /** Extra words that find it, in English and Hebrew. */
    val keywords: List<String>,
    /** Tried in order: the exact page first, then the closest page that exists on this phone. */
    val actions: List<String>,
    /** Opens as a floating panel over home (Android's Settings panels) instead of the Settings app. */
    val panel: Boolean = false,
)

/**
 * Deep links straight to the setting you asked for, not to Settings' front page. Wi-Fi, internet,
 * volume and NFC open as panels over home, so you never leave the launcher.
 */
@Singleton
class SettingsLinks
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val all: List<SettingsLink> by lazy {
            ENTRIES.map { e -> SettingsLink(e.id, context.getString(e.label), e.keywords, e.actions, e.panel) }
        }

        fun open(link: SettingsLink): Boolean {
            for (action in link.actions) {
                val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                    return true
                } catch (_: ActivityNotFoundException) {
                    // This phone has no such page: try the next, broader one.
                } catch (_: SecurityException) {
                    // Some OEMs protect a page: try the next one.
                }
            }
            return false
        }

        private class Entry(
            val id: String,
            val label: Int,
            val actions: List<String>,
            val keywords: List<String>,
            val panel: Boolean = false,
        )

        private companion object {
            val ENTRIES =
                listOf(
                    // Panels: float over home.
                    Entry(
                        "internet",
                        R.string.link_internet,
                        listOf(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIRELESS_SETTINGS),
                        listOf("internet", "mobile data", "data", "network", "אינטרנט", "נתונים", "נתונים ניידים", "רשת"),
                        panel = true,
                    ),
                    Entry(
                        "wifi",
                        R.string.link_wifi,
                        listOf(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS),
                        listOf("wifi", "wi-fi", "wireless", "וייפיי", "וויפי", "אלחוטי"),
                        panel = true,
                    ),
                    Entry(
                        "volume",
                        R.string.link_volume,
                        listOf(Settings.Panel.ACTION_VOLUME, Settings.ACTION_SOUND_SETTINGS),
                        listOf("volume", "mute", "loud", "עוצמה", "עוצמת קול", "השתקה"),
                        panel = true,
                    ),
                    Entry(
                        "nfc",
                        R.string.link_nfc,
                        listOf(Settings.Panel.ACTION_NFC, Settings.ACTION_NFC_SETTINGS),
                        listOf("nfc", "tap to pay", "contactless", "תשלום", "תשלום בנגיעה"),
                        panel = true,
                    ),
                    // Exact pages.
                    Entry(
                        "bluetooth",
                        R.string.link_bluetooth,
                        listOf(Settings.ACTION_BLUETOOTH_SETTINGS),
                        listOf("bluetooth", "bt", "pair", "headphones", "בלוטוס", "בלוטות׳", "התאמה", "אוזניות"),
                    ),
                    Entry(
                        "hotspot",
                        R.string.link_hotspot,
                        listOf(
                            "android.settings.TETHER_SETTINGS",
                            "android.settings.WIFI_TETHER_SETTINGS",
                            Settings.ACTION_WIRELESS_SETTINGS,
                        ),
                        listOf("hotspot", "tethering", "share internet", "נקודה חמה", "נקודת גישה", "שיתוף אינטרנט"),
                    ),
                    Entry(
                        "airplane",
                        R.string.link_airplane,
                        listOf(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
                        listOf("airplane", "flight mode", "מצב טיסה", "טיסה"),
                    ),
                    Entry(
                        "data_usage",
                        R.string.link_data_usage,
                        listOf(Settings.ACTION_DATA_USAGE_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS),
                        listOf("data usage", "data saver", "שימוש בנתונים", "חוסך נתונים"),
                    ),
                    Entry(
                        "mobile",
                        R.string.link_mobile,
                        listOf(Settings.ACTION_DATA_ROAMING_SETTINGS),
                        listOf("roaming", "sim", "carrier", "apn", "נדידה", "סים", "ספק"),
                    ),
                    Entry("vpn", R.string.link_vpn, listOf(Settings.ACTION_VPN_SETTINGS), listOf("vpn")),
                    Entry(
                        "cast",
                        R.string.link_cast,
                        listOf(Settings.ACTION_CAST_SETTINGS),
                        listOf("cast", "chromecast", "screen mirroring", "שידור", "הקרנה"),
                    ),
                    Entry(
                        "display",
                        R.string.link_display,
                        listOf(Settings.ACTION_DISPLAY_SETTINGS),
                        listOf("display", "screen", "brightness", "screen timeout", "תצוגה", "מסך", "בהירות", "זמן קצוב"),
                    ),
                    Entry(
                        "dark_mode",
                        R.string.link_dark_mode,
                        listOf("android.settings.DARK_THEME_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS),
                        listOf("dark mode", "dark theme", "night mode", "מצב כהה", "ערכת נושא כהה", "מצב לילה"),
                    ),
                    Entry(
                        "night_light",
                        R.string.link_night_light,
                        listOf("android.settings.NIGHT_DISPLAY_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS),
                        listOf("night light", "blue light", "eye comfort", "תאורת לילה", "אור כחול"),
                    ),
                    Entry(
                        "font_size",
                        R.string.link_font_size,
                        listOf("android.settings.TEXT_READING_SETTINGS", Settings.ACTION_ACCESSIBILITY_SETTINGS),
                        listOf("font size", "text size", "display size", "bigger text", "גודל גופן", "גודל טקסט", "גופן"),
                    ),
                    Entry(
                        "wallpaper",
                        R.string.link_wallpaper,
                        listOf(Intent.ACTION_SET_WALLPAPER),
                        listOf("wallpaper", "background", "טפט", "רקע"),
                    ),
                    Entry(
                        "sound",
                        R.string.link_sound,
                        listOf(Settings.ACTION_SOUND_SETTINGS),
                        listOf("sound", "ringtone", "vibrate", "vibration", "צליל", "רינגטון", "רטט", "צלצול"),
                    ),
                    Entry(
                        "dnd",
                        R.string.link_dnd,
                        listOf(
                            "android.settings.ZEN_MODE_SETTINGS",
                            "android.settings.ZEN_MODE_PRIORITY_SETTINGS",
                            Settings.ACTION_SOUND_SETTINGS,
                        ),
                        listOf("do not disturb", "dnd", "silent", "quiet", "נא לא להפריע", "שקט", "מצב שקט"),
                    ),
                    Entry(
                        "notifications",
                        R.string.link_notifications,
                        listOf(
                            "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
                            "android.settings.NOTIFICATION_SETTINGS",
                            Settings.ACTION_APPLICATION_SETTINGS,
                        ),
                        listOf("notifications", "alerts", "התראות", "הודעות"),
                    ),
                    Entry(
                        "battery",
                        R.string.link_battery,
                        listOf(Intent.ACTION_POWER_USAGE_SUMMARY),
                        listOf("battery", "power", "charge", "battery usage", "סוללה", "טעינה"),
                    ),
                    Entry(
                        "battery_saver",
                        R.string.link_battery_saver,
                        listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS, Intent.ACTION_POWER_USAGE_SUMMARY),
                        listOf("battery saver", "power saving", "חיסכון בסוללה", "חוסך סוללה"),
                    ),
                    Entry(
                        "storage",
                        R.string.link_storage,
                        listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                        listOf("storage", "space", "free up", "אחסון", "זיכרון", "פינוי מקום"),
                    ),
                    Entry(
                        "apps",
                        R.string.link_apps,
                        listOf(Settings.ACTION_APPLICATION_SETTINGS),
                        listOf("apps", "applications", "uninstall", "אפליקציות", "יישומים", "הסרה"),
                    ),
                    Entry(
                        "default_apps",
                        R.string.link_default_apps,
                        listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                        listOf("default apps", "default browser", "ברירת מחדל", "דפדפן ברירת מחדל"),
                    ),
                    Entry(
                        "home_app",
                        R.string.link_home_app,
                        listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                        listOf("home app", "launcher", "אפליקציית בית", "משגר"),
                    ),
                    Entry(
                        "location",
                        R.string.link_location,
                        listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                        listOf("location", "gps", "מיקום"),
                    ),
                    Entry(
                        "security",
                        R.string.link_security,
                        listOf(Settings.ACTION_SECURITY_SETTINGS),
                        listOf(
                            "security",
                            "screen lock",
                            "pin",
                            "password",
                            "fingerprint",
                            "face unlock",
                            "אבטחה",
                            "נעילת מסך",
                            "סיסמה",
                            "טביעת אצבע",
                        ),
                    ),
                    Entry(
                        "privacy",
                        R.string.link_privacy,
                        listOf(Settings.ACTION_PRIVACY_SETTINGS),
                        listOf("privacy", "permissions", "פרטיות", "הרשאות"),
                    ),
                    Entry(
                        "accounts",
                        R.string.link_accounts,
                        listOf(Settings.ACTION_SYNC_SETTINGS),
                        listOf("accounts", "sync", "google account", "חשבונות", "סנכרון", "חשבון גוגל"),
                    ),
                    Entry(
                        "date",
                        R.string.link_date,
                        listOf(Settings.ACTION_DATE_SETTINGS),
                        listOf("date", "time", "time zone", "clock", "תאריך", "שעה", "אזור זמן"),
                    ),
                    Entry("language", R.string.link_language, listOf(Settings.ACTION_LOCALE_SETTINGS), listOf("language", "שפה", "שפות")),
                    Entry(
                        "keyboard",
                        R.string.link_keyboard,
                        listOf(Settings.ACTION_INPUT_METHOD_SETTINGS),
                        listOf("keyboard", "gboard", "input", "מקלדת", "הקלדה"),
                    ),
                    Entry(
                        "accessibility",
                        R.string.link_accessibility,
                        listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                        listOf("accessibility", "talkback", "נגישות"),
                    ),
                    Entry(
                        "print",
                        R.string.link_print,
                        listOf(Settings.ACTION_PRINT_SETTINGS),
                        listOf("print", "printer", "הדפסה", "מדפסת"),
                    ),
                    Entry(
                        "update",
                        R.string.link_update,
                        listOf("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS),
                        listOf("system update", "update", "עדכון מערכת", "עדכון"),
                    ),
                    Entry(
                        "about",
                        R.string.link_about,
                        listOf(Settings.ACTION_DEVICE_INFO_SETTINGS),
                        listOf("about", "phone info", "android version", "model", "אודות", "גרסה", "דגם"),
                    ),
                    Entry(
                        "developer",
                        R.string.link_developer,
                        listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                        listOf("developer", "usb debugging", "מפתחים"),
                    ),
                )
        }
    }
