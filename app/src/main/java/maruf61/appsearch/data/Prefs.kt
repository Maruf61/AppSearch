package maruf61.appsearch.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Typed access to the settings. Every key here is included in backups. */
class Prefs(context: Context) {

    val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val quickExit get() = sp.getBoolean(QUICK_EXIT, true)
    val keepHistory get() = sp.getBoolean(KEEP_HISTORY, true)
    val showInRecents get() = sp.getBoolean(SHOW_IN_RECENTS, true)
    val disableAnimations get() = sp.getBoolean(DISABLE_ANIMATIONS, false)
    val keepQuery get() = sp.getBoolean(KEEP_QUERY, false)
    val showAllOnEmpty get() = sp.getBoolean(SHOW_ALL_ON_EMPTY, false)
    val matchPackage get() = sp.getBoolean(MATCH_PACKAGE, true)
    val fuzzy get() = sp.getBoolean(FUZZY, true)
    val rankByUsage get() = sp.getBoolean(RANK_BY_USAGE, true)
    /** True: long-press shows the app on the home screen. False: long-press opens the menu. */
    val longPressLocates get() = sp.getString(LONG_PRESS, "locate") != "menu"
    /** True once the user agreed to read the launcher layout through root. */
    val positionRoot get() = sp.getBoolean(POSITION_ROOT, false)
    val showPosition get() = sp.getBoolean(SHOW_POSITION, false)
    val notification get() = sp.getBoolean(NOTIFICATION, false)
    val theme get() = sp.getString(THEME, "system") ?: "system"
    val grid get() = sp.getString(LAYOUT, "list") == "grid"
    val gridColumns get() = ((sp.getString(GRID_COLUMNS, "4") ?: "4").toIntOrNull() ?: 4).coerceIn(3, 6)
    val iconSize get() = sp.getString(ICON_SIZE, "m") ?: "m"
    val textSize get() = sp.getString(TEXT_SIZE, "m") ?: "m"
    val iconPack get() = sp.getString(ICON_PACK, "") ?: ""

    /** Icon edge in dp for the current layout and size setting. */
    fun iconDp(): Int = when (iconSize) {
        "s" -> if (grid) 44 else 32
        "l" -> if (grid) 60 else 48
        else -> if (grid) 52 else 40
    }

    fun textSp(): Float = when (textSize) {
        "s" -> if (grid) 11f else 14f
        "l" -> if (grid) 14f else 19f
        else -> if (grid) 12f else 16f
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        for ((k, v) in sp.all) if (v is Boolean || v is String) o.put(k, v)
        return o
    }

    fun fromJson(o: JSONObject) {
        val e = sp.edit().clear()
        for (k in o.keys()) {
            if (k !in ALL_KEYS) continue
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is String -> e.putString(k, v)
            }
        }
        e.apply()
    }

    companion object {
        const val QUICK_EXIT = "quick_exit"
        const val KEEP_HISTORY = "keep_history"
        const val SHOW_IN_RECENTS = "show_in_recents"
        const val DISABLE_ANIMATIONS = "disable_animations"
        const val KEEP_QUERY = "keep_query"
        const val SHOW_ALL_ON_EMPTY = "show_all_on_empty"
        const val MATCH_PACKAGE = "match_package"
        const val FUZZY = "fuzzy"
        const val RANK_BY_USAGE = "rank_by_usage"
        const val LONG_PRESS = "long_press"
        const val SHOW_POSITION = "show_position"
        const val POSITION_ROOT = "position_root"
        const val NOTIFICATION = "notification"
        const val THEME = "theme"
        const val LAYOUT = "layout"
        const val GRID_COLUMNS = "grid_columns"
        const val ICON_SIZE = "icon_size"
        const val TEXT_SIZE = "text_size"
        const val ICON_PACK = "icon_pack"

        val ALL_KEYS = setOf(
            QUICK_EXIT, KEEP_HISTORY, SHOW_IN_RECENTS, DISABLE_ANIMATIONS, KEEP_QUERY,
            SHOW_ALL_ON_EMPTY, MATCH_PACKAGE, FUZZY, RANK_BY_USAGE, LONG_PRESS, SHOW_POSITION, POSITION_ROOT, NOTIFICATION,
            THEME, LAYOUT, GRID_COLUMNS, ICON_SIZE, TEXT_SIZE, ICON_PACK,
        )
    }
}
