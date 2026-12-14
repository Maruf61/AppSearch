package maruf61.appsearch.data

import android.content.Context
import maruf61.appsearch.App
import maruf61.appsearch.search.Normalizer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ln

/**
 * Per-app user data: launch counters, recent launches, pins, hidden apps and aliases.
 * Kept in one small JSON file. All access happens on the main thread; writes go to disk
 * on the background executor.
 */
class UserStore(private val context: Context) {

    private val file = File(context.filesDir, "userdata.json")

    private val counts = HashMap<String, Int>()
    private val lastUsed = HashMap<String, Long>()
    private val recents = ArrayList<String>()
    private val pinned = ArrayList<String>()
    private val hidden = HashSet<String>()
    private val aliases = HashMap<String, List<String>>()
    private val foldedAliases = HashMap<String, List<String>>()

    fun load() {
        if (!file.exists()) return
        try {
            read(JSONObject(file.readText()))
        } catch (e: Exception) {
            // A corrupt file must never stop the app from opening; start empty.
        }
    }

    // --- usage ---------------------------------------------------------------------------

    fun recordLaunch(key: String, keepHistory: Boolean) {
        if (!keepHistory) return
        counts[key] = (counts[key] ?: 0) + 1
        lastUsed[key] = System.currentTimeMillis()
        recents.remove(key)
        recents.add(0, key)
        while (recents.size > MAX_RECENTS) recents.removeAt(recents.size - 1)
        save()
    }

    fun launchCount(key: String): Int = counts[key] ?: 0

    /** Higher for apps launched often and recently. Only compared between apps of the same match tier. */
    fun usageScore(key: String, now: Long): Double {
        val count = counts[key] ?: return 0.0
        val age = now - (lastUsed[key] ?: 0L)
        val recency = when {
            age < DAY -> 3.0
            age < 7 * DAY -> 2.0
            age < 30 * DAY -> 1.0
            else -> 0.0
        }
        return ln(1.0 + count) + recency
    }

    fun recents(): List<String> = recents

    fun resetCount(key: String) {
        counts.remove(key); lastUsed.remove(key); recents.remove(key); save()
    }

    fun clearRecents() { recents.clear(); save() }

    fun clearUsage() { counts.clear(); lastUsed.clear(); recents.clear(); save() }

    // --- pins, hidden, aliases -----------------------------------------------------------

    fun pinned(): List<String> = pinned
    fun isPinned(key: String) = key in pinned
    fun setPinned(key: String, pin: Boolean) {
        pinned.remove(key)
        if (pin) pinned.add(key)
        save()
    }

    fun hidden(): Set<String> = hidden
    fun isHidden(key: String) = key in hidden
    fun setHidden(key: String, hide: Boolean) {
        if (hide) hidden.add(key) else hidden.remove(key)
        save()
    }

    fun aliases(key: String): List<String> = aliases[key] ?: emptyList()
    fun foldedAliases(key: String): List<String> = foldedAliases[key] ?: emptyList()
    fun setAliases(key: String, values: List<String>) {
        val clean = values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) { aliases.remove(key); foldedAliases.remove(key) }
        else { aliases[key] = clean; foldedAliases[key] = clean.map(Normalizer::foldQuery) }
        save()
    }

    // --- persistence ---------------------------------------------------------------------

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("counts", JSONObject(counts as Map<*, *>))
        o.put("lastUsed", JSONObject(lastUsed as Map<*, *>))
        o.put("recents", JSONArray(recents))
        o.put("pinned", JSONArray(pinned))
        o.put("hidden", JSONArray(hidden.toList()))
        val a = JSONObject()
        for ((k, v) in aliases) a.put(k, JSONArray(v))
        o.put("aliases", a)
        return o
    }

    /** Replaces everything with the content of a backup. */
    fun restore(o: JSONObject) {
        read(o)
        save()
    }

    private fun read(o: JSONObject) {
        counts.clear(); lastUsed.clear(); recents.clear(); pinned.clear(); hidden.clear()
        aliases.clear(); foldedAliases.clear()
        o.optJSONObject("counts")?.let { c -> for (k in c.keys()) counts[k] = c.optInt(k) }
        o.optJSONObject("lastUsed")?.let { c -> for (k in c.keys()) lastUsed[k] = c.optLong(k) }
        o.optJSONArray("recents")?.let { a -> for (i in 0 until a.length()) recents.add(a.getString(i)) }
        o.optJSONArray("pinned")?.let { a -> for (i in 0 until a.length()) pinned.add(a.getString(i)) }
        o.optJSONArray("hidden")?.let { a -> for (i in 0 until a.length()) hidden.add(a.getString(i)) }
        o.optJSONObject("aliases")?.let { al ->
            for (k in al.keys()) {
                val arr = al.optJSONArray(k) ?: continue
                val list = (0 until arr.length()).map { arr.getString(it) }
                aliases[k] = list
                foldedAliases[k] = list.map(Normalizer::foldQuery)
            }
        }
    }

    private fun save() {
        val text = toJson().toString()
        App.io.execute {
            try {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            } catch (e: Exception) {
                // Losing one write of counters is acceptable; the next change writes again.
            }
        }
    }

    private companion object {
        const val MAX_RECENTS = 10
        const val DAY = 24L * 60 * 60 * 1000
    }
}
