package maruf61.appsearch.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Where each app icon sits on the home screen (page, row, column or folder).
 *
 * Supported launcher: the MIUI / HyperOS system launcher (com.miui.home). A normal read of
 * its layout provider is tried first. Where the launcher reserves that provider for system
 * apps, the layout can be read through root instead ("su -c content query ..."), but only
 * after the user agreed to that.
 */
object LauncherPositions {

    sealed class Result {
        data class Ok(val count: Int, val usedRoot: Boolean) : Result()

        /** The launcher refused a normal read, and root was not allowed for this call. */
        object NeedsRoot : Result()

        /** Root was allowed for this call, but the root manager did not grant it. */
        object RootDenied : Result()

        data class Failed(val reason: String) : Result()
    }

    private const val TAG = "AppSearch"
    private const val MIUI_HOME = "com.miui.home"
    private const val AUTHORITY = "com.miui.home.launcher.settings"
    private const val EXTRA_LOCATE_APP = "locate_app"
    private const val CONTAINER_DESKTOP = -100
    private const val CONTAINER_DOCK = -101
    private const val TYPE_FOLDER = 2

    private val SCREEN_COLUMNS = arrayOf("_id", "screenOrder")
    private val FAVORITE_COLUMNS = arrayOf("_id", "container", "screen", "cellX", "cellY", "itemType", "intent", "title")

    /** "package/class" -> human readable position. */
    @Volatile var positions: Map<String, String> = emptyMap()
        private set

    fun loadCached(context: Context) {
        val f = cacheFile(context)
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            val m = HashMap<String, String>(o.length())
            for (k in o.keys()) m[k] = o.getString(k)
            positions = m
        } catch (e: Exception) {
            // refreshed again on the next start
        }
    }

    fun clear(context: Context) {
        positions = emptyMap()
        cacheFile(context).delete()
    }

    /** True when the default home app is the MIUI / HyperOS launcher. */
    fun canLocate(context: Context): Boolean = defaultHome(context) == MIUI_HOME

    /**
     * Asks the launcher to show an app's icon: it switches to the right page, opens the
     * folder if needed and highlights the icon. Needs no root. Returns false if unsupported.
     */
    fun locate(context: Context, component: ComponentName): Boolean {
        if (!canLocate(context)) return false
        return try {
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(MIUI_HOME)
                    .putExtra(EXTRA_LOCATE_APP, component.flattenToString())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Reads the layout: through a normal read of the content provider when [allowRoot] is
     * false, through root when it is true. Callers start without root and pass true only
     * after the normal read was refused and the user agreed to root.
     * Blocking; call from a background thread.
     */
    fun refresh(context: Context, allowRoot: Boolean): Result {
        val home = defaultHome(context)
        if (home != MIUI_HOME) {
            return Result.Failed("Only the MIUI / HyperOS launcher is supported (current: ${home ?: "unknown"}).")
        }
        val screensOut: String
        val favOut: String
        if (allowRoot) {
            // Root was agreed to because the normal read is refused on this phone, so that
            // read is not attempted again on every start.
            screensOut = su("content query --uri content://$AUTHORITY/screens --projection " + SCREEN_COLUMNS.joinToString(":"))
                ?: return Result.RootDenied
            favOut = su("content query --uri content://$AUTHORITY/favorites --projection " + FAVORITE_COLUMNS.joinToString(":"))
                ?: return Result.RootDenied
        } else {
            screensOut = queryDirect(context, "screens", SCREEN_COLUMNS) ?: return Result.NeedsRoot
            favOut = queryDirect(context, "favorites", FAVORITE_COLUMNS) ?: return Result.NeedsRoot
        }

        val map = parse(context, screensOut, favOut)
        if (map.isEmpty()) return Result.Failed("The launcher returned no layout data.")
        positions = map
        try {
            cacheFile(context).writeText(JSONObject(map as Map<*, *>).toString())
        } catch (e: Exception) {
            // the in-memory copy is still usable
        }
        return Result.Ok(map.size, usedRoot = allowRoot)
    }

    /**
     * Reads a launcher table as an ordinary app, in the same text form the "content" tool
     * prints, so both ways share one parser. Null when the launcher refuses.
     */
    private fun queryDirect(context: Context, table: String, columns: Array<String>): String? {
        return try {
            val cursor = context.contentResolver.query(
                Uri.parse("content://$AUTHORITY/$table"), columns, null, null, null,
            ) ?: return null
            cursor.use { c ->
                val sb = StringBuilder()
                var row = 0
                while (c.moveToNext()) {
                    sb.append("Row: ").append(row++).append(' ')
                    for (i in columns.indices) {
                        if (i > 0) sb.append(", ")
                        sb.append(columns[i]).append('=').append((c.getString(i) ?: "NULL").replace('\n', ' '))
                    }
                    sb.append('\n')
                }
                sb.toString()
            }
        } catch (e: Exception) {
            // Usually a SecurityException: the provider is reserved for system apps.
            Log.w(TAG, "Reading $table without root was refused: $e")
            null
        }
    }

    private class Row(
        val id: Int, val container: Int, val screen: Int, val cellX: Int, val cellY: Int,
        val type: Int, val intent: String, val title: String,
    )

    private val SCREEN_ROW = Regex("""^Row: \d+ _id=(-?\d+), screenOrder=(-?\d+)""")
    private val FAVORITE_ROW = Regex(
        """^Row: \d+ _id=(\S+), container=(\S+), screen=(\S+), cellX=(\S+), cellY=(\S+), itemType=(\S+), intent=(.*), title=(.*)$"""
    )
    private val COMPONENT = Regex("""component=([^;]+);""")

    private fun parse(context: Context, screensOut: String, favOut: String): Map<String, String> {
        // Page numbers follow screenOrder, not the row id.
        val pageOf = HashMap<Int, Int>()
        screensOut.lineSequence()
            .mapNotNull { SCREEN_ROW.find(it) }
            .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            .sortedBy { it.second }
            .forEachIndexed { index, pair -> pageOf[pair.first] = index + 1 }

        val rows = favOut.lineSequence().mapNotNull { line ->
            val m = FAVORITE_ROW.find(line) ?: return@mapNotNull null
            val g = m.groupValues
            Row(
                g[1].toIntOrNull() ?: return@mapNotNull null,
                g[2].toIntOrNull() ?: 0, g[3].toIntOrNull() ?: -1,
                g[4].toIntOrNull() ?: 0, g[5].toIntOrNull() ?: 0,
                g[6].toIntOrNull() ?: 0, g[7], g[8],
            )
        }.toList()

        val folders = rows.filter { it.type == TYPE_FOLDER }.associateBy { it.id }
        val out = HashMap<String, String>(rows.size)
        for (r in rows) {
            if (r.type == TYPE_FOLDER) continue
            val flat = COMPONENT.find(r.intent)?.groupValues?.get(1) ?: continue
            val cn = ComponentName.unflattenFromString(flat) ?: continue
            val text = when (r.container) {
                CONTAINER_DESKTOP -> "Page ${pageOf[r.screen] ?: "?"} · row ${r.cellY + 1}, column ${r.cellX + 1}"
                CONTAINER_DOCK -> "Dock"
                else -> {
                    val folder = folders[r.container] ?: continue
                    val where = if (folder.container == CONTAINER_DOCK) "dock" else "page ${pageOf[folder.screen] ?: "?"}"
                    "Folder “${folderTitle(context, folder.title)}” · $where"
                }
            }
            out["${cn.packageName}/${cn.className}"] = text
        }
        return out
    }

    /** Built-in folders store a resource reference such as "com.miui.home:string/default_folder_title_tools". */
    private fun folderTitle(context: Context, raw: String): String {
        if (raw == "NULL" || raw.isBlank()) return "Folder"
        val colon = raw.indexOf(":string/")
        if (colon <= 0 || raw.contains(' ')) return raw
        return try {
            val pkg = raw.substring(0, colon)
            val res = context.packageManager.getResourcesForApplication(pkg)
            val id = res.getIdentifier(raw.substring(colon + 8), "string", pkg)
            if (id != 0) res.getString(id) else raw.substringAfterLast('_').replaceFirstChar { it.uppercase() }
        } catch (e: Exception) {
            raw.substringAfterLast('_').replaceFirstChar { it.uppercase() }
        }
    }

    private fun defaultHome(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
    }

    private fun cacheFile(context: Context) = File(context.filesDir, "positions.json")

    /** Runs a command as root. Returns stdout, or null if su is missing, denied or timed out. */
    private fun su(command: String): String? {
        return try {
            val process = ProcessBuilder("su", "-c", command).redirectErrorStream(false).start()
            process.outputStream.close()
            var output = ""
            val reader = Thread { output = process.inputStream.bufferedReader().readText() }
            reader.start()
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            reader.join(2000)
            if (process.exitValue() == 0) output else null
        } catch (e: Exception) {
            null
        }
    }
}
