package maruf61.appsearch

import android.app.Application
import android.os.Handler
import android.os.Looper
import maruf61.appsearch.access.LauncherNotification
import maruf61.appsearch.data.AppRepository
import maruf61.appsearch.data.IconCache
import maruf61.appsearch.data.Prefs
import maruf61.appsearch.data.UserStore
import maruf61.appsearch.launcher.LauncherPositions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class App : Application() {

    lateinit var prefs: Prefs
    lateinit var store: UserStore
    lateinit var repo: AppRepository
    lateinit var icons: IconCache

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        store = UserStore(this).also { it.load() }
        repo = AppRepository(this)
        icons = IconCache(this, repo).also { it.setIconPack(prefs.iconPack) }

        // Both read small local files, so the first frame already has apps and positions.
        repo.start()
        if (prefs.showPosition) {
            LauncherPositions.loadCached(this)
            io.execute { LauncherPositions.refresh(this, prefs.positionRoot) }
        }
        LauncherNotification.sync(this)
    }

    companion object {
        /** Serial background work: disk writes and system queries. */
        val io: ExecutorService = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
    }
}
