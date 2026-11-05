package com.blink.launcher.core.data.iconpack

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import dagger.hilt.android.qualifiers.ApplicationContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import javax.inject.Inject
import javax.inject.Singleton

data class IconPack(
    val packageName: String,
    val label: String,
)

/** ADW/Nova-format icon packs: appfilter.xml maps ComponentInfo{pkg/cls} to a drawable name. */
@Singleton
class IconPackRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        @Volatile
        private var loaded: Pair<String, Map<String, String>>? = null

        fun installed(): List<IconPack> {
            val pm = context.packageManager
            return PACK_ACTIONS
                .flatMap { action -> pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }
                .map { it.activityInfo.packageName }
                .distinct()
                .map { pkg ->
                    IconPack(
                        pkg,
                        runCatching {
                            pm
                                .getApplicationLabel(
                                    pm.getApplicationInfo(pkg, 0),
                                ).toString()
                        }.getOrDefault(pkg),
                    )
                }.sortedBy { it.label.lowercase() }
        }

        /** The pack's icon for [component], or null when the pack has none (the normal icon is used). */
        fun drawableFor(
            pack: String,
            component: ComponentName,
            densityDpi: Int,
        ): Drawable? {
            val map = mapping(pack) ?: return null
            val name = map["${component.packageName}/${component.className}"] ?: return null
            val res = resources(pack) ?: return null

            @Suppress("DiscouragedApi") // Icon packs are addressed by drawable name, by design of the format.
            val id = res.getIdentifier(name, "drawable", pack)
            if (id == 0) return null
            return runCatching { res.getDrawableForDensity(id, densityDpi, null) }.getOrNull()
        }

        private fun mapping(pack: String): Map<String, String>? {
            loaded?.let { (p, m) -> if (p == pack) return m }
            val parsed = runCatching { parse(pack) }.getOrNull() ?: return null
            loaded = pack to parsed
            return parsed
        }

        private fun resources(pack: String): Resources? =
            runCatching {
                context.packageManager.getResourcesForApplication(pack)
            }.getOrNull()

        private fun parse(pack: String): Map<String, String> {
            val res = resources(pack) ?: return emptyMap()

            @Suppress("DiscouragedApi")
            val xmlId = res.getIdentifier("appfilter", "xml", pack)
            val parser: XmlPullParser =
                if (xmlId != 0) {
                    res.getXml(xmlId)
                } else {
                    val stream = context.createPackageContext(pack, 0).assets.open("appfilter.xml")
                    XmlPullParserFactory.newInstance().newPullParser().apply { setInput(stream, "UTF-8") }
                }
            val out = HashMap<String, String>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
                val component = parser.getAttributeValue(null, "component") ?: continue
                val drawable = parser.getAttributeValue(null, "drawable") ?: continue
                val inner = component.removePrefix("ComponentInfo{").removeSuffix("}")
                if ("/" in inner) out.putIfAbsent(inner, drawable)
            }
            return out
        }

        private companion object {
            val PACK_ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
        }
    }
