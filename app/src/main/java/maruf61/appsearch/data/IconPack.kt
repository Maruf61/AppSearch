package maruf61.appsearch.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/**
 * Reads icons from a standard (ADW / Nova style) icon pack: the pack ships an
 * appfilter.xml that maps "ComponentInfo{pkg/class}" to a drawable name.
 */
class IconPack(context: Context, val packageName: String) {

    private val res: Resources? = try {
        context.packageManager.getResourcesForApplication(packageName)
    } catch (e: Exception) {
        null
    }

    private val map: Map<String, String> by lazy { parse() }

    fun drawableFor(component: ComponentName): Drawable? {
        val r = res ?: return null
        val name = map[component.flattenToString()] ?: return null
        val id = r.getIdentifier(name, "drawable", packageName)
        if (id == 0) return null
        return try { r.getDrawable(id, null) } catch (e: Exception) { null }
    }

    private fun parse(): Map<String, String> {
        val r = res ?: return emptyMap()
        val out = HashMap<String, String>(2048)
        var stream: java.io.InputStream? = null
        try {
            val xmlId = r.getIdentifier("appfilter", "xml", packageName)
            val parser: XmlPullParser = if (xmlId != 0) {
                r.getXml(xmlId)
            } else {
                stream = r.assets.open("appfilter.xml")
                Xml.newPullParser().apply { setInput(stream, "UTF-8") }
            }
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (comp != null && drawable != null) {
                        val start = comp.indexOf('{')
                        val end = comp.lastIndexOf('}')
                        if (start >= 0 && end > start) {
                            ComponentName.unflattenFromString(comp.substring(start + 1, end))
                                ?.let { out[it.flattenToString()] = drawable }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // A malformed pack simply provides fewer icons.
        } finally {
            try { stream?.close() } catch (e: Exception) { }
        }
        return out
    }

    companion object {
        private val THEME_ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme",
        )

        /** Installed icon packs as (package name, label), sorted by label. */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            val found = LinkedHashMap<String, String>()
            for (action in THEME_ACTIONS) {
                for (ri in pm.queryIntentActivities(Intent(action), 0)) {
                    val pkg = ri.activityInfo.packageName
                    if (pkg !in found) found[pkg] = ri.activityInfo.applicationInfo.loadLabel(pm).toString()
                }
            }
            return found.toList().sortedBy { it.second.lowercase() }
        }
    }
}
