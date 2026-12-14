package maruf61.appsearch.data

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import maruf61.appsearch.App
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * App icons, rendered once to a bitmap and kept in memory and on disk. The disk copy is
 * what makes icons appear instantly on the next start instead of being re-drawn.
 */
class IconCache(private val context: Context, private val repo: AppRepository) {

    private val sizePx = (64 * context.resources.displayMetrics.density).toInt().coerceIn(96, 256)
    private val dir = File(context.cacheDir, "icons")
    private val pool = Executors.newFixedThreadPool(2)
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val memory = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    @Volatile private var pack: IconPack? = null
    @Volatile private var packName = ""

    /** Switches the icon pack ("" for system icons). Cached bitmaps of the old pack are dropped from memory. */
    fun setIconPack(name: String) {
        if (name == packName) return
        packName = name
        pack = if (name.isEmpty()) null else IconPack(context, name)
        memory.evictAll()
    }

    fun cached(entry: AppEntry): Bitmap? = memory.get(memoryKey(entry))

    private fun memoryKey(entry: AppEntry) = "${entry.key}|${entry.stamp}"

    fun load(entry: AppEntry, callback: (Bitmap) -> Unit) {
        val currentPack = packName
        pool.execute {
            val bitmap = readDisk(entry, currentPack) ?: render(entry).also { writeDisk(entry, currentPack, it) }
            if (currentPack == packName) memory.put(memoryKey(entry), bitmap)
            App.main.post { callback(bitmap) }
        }
    }

    /** Deletes icon files that no longer belong to an installed app or the current icon pack. */
    fun prune(apps: List<AppEntry>) {
        val currentPack = packName
        pool.execute {
            val keep = HashSet<String>(apps.size * 2)
            for (a in apps) keep.add(fileName(a, currentPack))
            dir.listFiles()?.forEach { if (it.name !in keep) it.delete() }
        }
    }

    private fun render(entry: AppEntry): Bitmap {
        val user = repo.userFor(entry)
        var drawable: Drawable? = null
        try {
            val packIcon = pack?.drawableFor(entry.component)
            drawable = if (packIcon != null) {
                if (entry.mainProfile) packIcon else context.packageManager.getUserBadgedIcon(packIcon, user)
            } else {
                launcherApps.resolveActivity(Intent().setComponent(entry.component), user)?.getBadgedIcon(0)
            }
        } catch (e: Exception) {
            // fall through to the default icon
        }
        val d = drawable ?: context.packageManager.defaultActivityIcon
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(Canvas(bitmap))
        return bitmap
    }

    private fun fileName(entry: AppEntry, packName: String): String {
        val safe = entry.key.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(120)
        val tag = Integer.toHexString("${entry.key}|${entry.stamp}|$packName|$sizePx".hashCode())
        return "${safe}_$tag.png"
    }

    private fun readDisk(entry: AppEntry, packName: String): Bitmap? {
        val f = File(dir, fileName(entry, packName))
        if (!f.exists()) return null
        return try { BitmapFactory.decodeFile(f.path) } catch (e: Exception) { null }
    }

    private fun writeDisk(entry: AppEntry, packName: String, bitmap: Bitmap) {
        try {
            dir.mkdirs()
            FileOutputStream(File(dir, fileName(entry, packName))).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } catch (e: Exception) {
            // Without the disk copy the icon is just rendered again next time.
        }
    }
}
