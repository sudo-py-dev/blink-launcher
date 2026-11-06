package com.blink.launcher.core.data.crash

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.util.Locale

/**
 * Device facts that help reproduce a bug and identify no one: OS and app versions, hardware model,
 * screen, memory and a few system modes. Deliberately left out: serials, Android ID, the build
 * fingerprint, accounts, time zone, network, location, contacts and the list of installed apps.
 *
 * Every field is read on its own, so one failing call (an OEM quirk) only drops that line; this
 * also runs inside the crash handler.
 */
internal object DeviceInfo {
    private const val MB = 1024L * 1024L
    private const val GB = MB * 1024L

    fun collect(context: Context): List<Pair<String, String>> =
        buildList {
            fun add(
                key: String,
                value: () -> String?,
            ) {
                runCatching(value).getOrNull()?.takeIf { it.isNotBlank() }?.let { add(key to it) }
            }
            add("app") { app(context) }
            add("installer") { installer(context) }
            add("voice model") { voiceModel(context) }
            add("android") { "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), security patch ${Build.VERSION.SECURITY_PATCH}" }
            add("device") { "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})" }
            add("brand") { Build.BRAND.takeIf { !it.equals(Build.MANUFACTURER, ignoreCase = true) } }
            add("rom") { Build.DISPLAY }
            add("abi") { Build.SUPPORTED_ABIS.joinToString() }
            add("memory") { memory(context) }
            add("app heap") { "${Runtime.getRuntime().totalMemory() / MB} of ${Runtime.getRuntime().maxMemory() / MB} MB" }
            add("storage free") { "%.1f GB".format(Locale.ROOT, StatFs(context.filesDir.path).availableBytes.toDouble() / GB) }
            add("screen") { screen(context) }
            add("theme") { if (night(context)) "dark" else "light" }
            add("language") {
                context.resources.configuration.locales
                    .toLanguageTags()
            }
            add("battery saver") { yesNo(context.getSystemService(PowerManager::class.java).isPowerSaveMode) }
            add("default home") { yesNo(isDefaultHome(context)) }
            add("running for") { duration(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) }
        }

    private fun app(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return "${info.versionName} (${info.longVersionCode}) ${if (debug) "debug" else "release"}"
    }

    /** The store package that installed Blink, e.g. com.android.vending; "sideloaded" when none. */
    private fun installer(context: Context): String =
        context.packageManager
            .getInstallSourceInfo(context.packageName)
            .installingPackageName ?: "sideloaded"

    /** The shipped command model's version, from the same asset the voice feature loads. */
    private fun voiceModel(context: Context): String? {
        val config = context.assets.open("command_nlu/config.json").use { it.reader().readText() }
        return Regex("\"version\"\\s*:\\s*(\\d+)")
            .find(config)
            ?.groupValues
            ?.get(1)
            ?.let { "v$it" }
    }

    private fun memory(context: Context): String {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val low = if (info.lowMemory) ", low" else ""
        return "%.1f GB, %.1f GB free%s".format(Locale.ROOT, info.totalMem.toDouble() / GB, info.availMem.toDouble() / GB, low)
    }

    private fun screen(context: Context): String {
        val c = context.resources.configuration
        val orientation = if (c.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"
        return "${c.screenWidthDp}×${c.screenHeightDp} dp, ${c.densityDpi} dpi, font ×${c.fontScale}, $orientation"
    }

    private fun night(context: Context) =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun isDefaultHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    private fun yesNo(value: Boolean) = if (value) "yes" else "no"

    private fun duration(ms: Long): String {
        val s = ms / 1000
        return when {
            s < 60 -> "${s}s"
            s < 3600 -> "${s / 60}m ${s % 60}s"
            else -> "${s / 3600}h ${s / 60 % 60}m"
        }
    }
}
