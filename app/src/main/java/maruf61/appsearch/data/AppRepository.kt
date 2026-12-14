package maruf61.appsearch.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import maruf61.appsearch.App
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Collator

/**
 * The list of launchable apps. The last known list is read from disk at startup so the
 * search box works immediately; a fresh list is then queried in the background and
 * replaces it if anything changed.
 */
class AppRepository(private val context: Context) {

    fun interface Listener { fun onAppsChanged() }

    private val cacheFile = File(context.filesDir, "apps.json")
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val listeners = ArrayList<Listener>()

    @Volatile var apps: List<AppEntry> = emptyList()
        private set

    /** True once a list straight from the system (not the disk cache) is in place. */
    @Volatile var fresh = false
        private set

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refreshAsync()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refreshAsync()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refreshAsync()
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refreshAsync()
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refreshAsync()
    }

    fun start() {
        loadCached()
        launcherApps.registerCallback(callback, App.main)
        refreshAsync()
    }

    fun addListener(l: Listener) { listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    fun refreshAsync() = App.io.execute { refresh() }

    fun userFor(entry: AppEntry): UserHandle =
        userManager.getUserForSerialNumber(entry.userSerial) ?: Process.myUserHandle()

    private fun loadCached() {
        if (!cacheFile.exists()) return
        try {
            val arr = JSONArray(cacheFile.readText())
            val list = ArrayList<AppEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    AppEntry(
                        o.getString("p"), o.getString("c"), o.getLong("u"),
                        o.getBoolean("m"), o.getString("l"), o.getInt("s"),
                    )
                )
            }
            apps = list
        } catch (e: Exception) {
            // Ignore a broken cache; the background refresh rebuilds it.
        }
    }

    private fun refresh() {
        val me = Process.myUserHandle()
        val list = ArrayList<AppEntry>(256)
        var anyProfileRead = false
        val profiles = try { userManager.userProfiles } catch (e: Exception) { listOf(me) }
        for (user in profiles) {
            try {
                val serial = userManager.getSerialNumberForUser(user)
                for (info in launcherApps.getActivityList(null, user)) {
                    val cn = info.componentName
                    if (cn.packageName == context.packageName) continue
                    list.add(
                        AppEntry(
                            cn.packageName, cn.className, serial, user == me,
                            info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName },
                            (info.applicationInfo.sourceDir ?: "").hashCode(),
                        )
                    )
                }
                anyProfileRead = true
            } catch (e: Exception) {
                // A locked or broken profile is skipped; the others are still listed.
            }
        }
        if (!anyProfileRead) {
            // Keep the cached list, but stop showing "Loading".
            fresh = true
            App.main.post { for (l in ArrayList(listeners)) l.onAppsChanged() }
            return
        }
        val collator = Collator.getInstance()
        list.sortWith { a, b -> collator.compare(a.label, b.label).let { if (it != 0) it else a.key.compareTo(b.key) } }

        val changed = list != apps
        if (changed) {
            apps = list
            save(list)
        }
        val first = !fresh
        fresh = true
        if (changed || first) App.main.post { for (l in ArrayList(listeners)) l.onAppsChanged() }
    }

    private fun save(list: List<AppEntry>) {
        try {
            val arr = JSONArray()
            for (e in list) {
                arr.put(
                    JSONObject().put("p", e.packageName).put("c", e.className).put("u", e.userSerial)
                        .put("m", e.mainProfile).put("l", e.label).put("s", e.stamp)
                )
            }
            val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(cacheFile)) { cacheFile.delete(); tmp.renameTo(cacheFile) }
        } catch (e: Exception) {
            // The cache only speeds up the next start; failing to write it is harmless.
        }
    }
}
