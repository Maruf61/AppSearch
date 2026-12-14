package maruf61.appsearch.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import maruf61.appsearch.App
import maruf61.appsearch.R
import maruf61.appsearch.data.AppEntry
import maruf61.appsearch.data.AppRepository
import maruf61.appsearch.launcher.LauncherPositions
import maruf61.appsearch.search.Matcher
import maruf61.appsearch.search.Normalizer

class MainActivity : Activity(), AppRepository.Listener {

    private lateinit var app: App
    private lateinit var search: SearchEditText
    private lateinit var list: RecyclerView
    private lateinit var status: TextView
    private lateinit var adapter: AppAdapter

    private var appliedTheme = ""
    private var layoutSignature = ""
    private var byKey: Map<String, AppEntry> = emptyMap()
    private var byKeySource: List<AppEntry>? = null
    /** Enter was pressed before the app list was ready; launch the top result once it is. */
    private var launchWhenReady = false
    private var stoppedAt = 0L
    private var expanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as App
        appliedTheme = app.prefs.theme
        setTheme(Ui.popupThemeFor(appliedTheme))
        super.onCreate(savedInstanceState)
        applyAnimationSetting()
        setContentView(R.layout.activity_main)
        // A popup over whatever is on screen: nearly full width. Its height is set in setExpanded.
        window.setLayout(popupWidth(), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(true)

        search = findViewById(R.id.search)
        list = findViewById(R.id.list)
        status = findViewById(R.id.status)

        adapter = AppAdapter(app, ::launch, ::onLongPress, ::showActions)
        list.adapter = adapter
        list.itemAnimator = null
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = runQuery()
        })
        search.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_DOWN) launchFirst()
            true
        }
        search.onBackWhileEditing = {
            if (app.prefs.quickExit) { close(); true } else false
        }
        findViewById<View>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        if (savedInstanceState == null && app.prefs.keepQuery && keptQuery.isNotEmpty() &&
            SystemClock.elapsedRealtime() - keptAt < KEEP_QUERY_MS
        ) {
            search.setText(keptQuery)
            search.selectAll()
        }
    }

    override fun onStart() {
        super.onStart()
        if (app.prefs.theme != appliedTheme) {
            recreate()
            return
        }
        app.repo.addListener(this)
        applyLayoutSettings()
        runQuery()
        app.repo.refreshAsync()
        if (app.prefs.showPosition) {
            App.io.execute {
                if (LauncherPositions.refresh(app, app.prefs.positionRoot) is LauncherPositions.Result.Ok) App.main.post { runQuery() }
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        val keep = app.prefs.keepQuery && SystemClock.elapsedRealtime() - stoppedAt < KEEP_QUERY_MS
        if (!keep) search.setText("") else search.selectAll()
    }

    override fun onResume() {
        super.onResume()
        applyAnimationSetting()
        search.requestFocus()
        search.post {
            getSystemService(InputMethodManager::class.java).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    override fun onPause() {
        super.onPause()
        applyAnimationSetting()
    }

    override fun onStop() {
        super.onStop()
        app.repo.removeListener(this)
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onAppsChanged() {
        runQuery()
        app.icons.prune(app.repo.apps)
        if (launchWhenReady) {
            launchWhenReady = false
            launchFirst()
        }
    }

    // --- searching -----------------------------------------------------------------------

    private fun applyLayoutSettings() {
        val prefs = app.prefs
        val signature = "${prefs.grid}|${prefs.gridColumns}|${prefs.iconSize}|${prefs.textSize}|${prefs.showPosition}|${prefs.iconPack}"
        if (signature == layoutSignature) return
        layoutSignature = signature
        app.icons.setIconPack(prefs.iconPack)
        adapter.grid = prefs.grid
        adapter.iconPx = Ui.dp(this, prefs.iconDp())
        adapter.textSp = prefs.textSp()
        adapter.showPosition = prefs.showPosition
        list.layoutManager =
            if (prefs.grid) GridLayoutManager(this, prefs.gridColumns) else LinearLayoutManager(this)
        list.recycledViewPool.clear()
    }

    private fun runQuery() {
        val prefs = app.prefs
        val store = app.store
        val apps = app.repo.apps
        if (apps !== byKeySource) {
            byKeySource = apps
            byKey = apps.associateBy { it.key }
        }
        val query = Normalizer.foldQuery(search.text.toString())
        setExpanded(query.isNotEmpty())

        val results: List<AppEntry> = when {
            apps.isEmpty() -> emptyList()
            query.isEmpty() -> {
                val out = LinkedHashSet<AppEntry>()
                store.pinned().mapNotNullTo(out) { byKey[it] }
                if (prefs.keepHistory) store.recents().mapNotNullTo(out) { byKey[it] }
                if (prefs.showAllOnEmpty) out.addAll(apps)
                out.filter { !store.isHidden(it.key) }
            }
            else -> {
                val now = System.currentTimeMillis()
                val byUsage = prefs.rankByUsage
                val scored = ArrayList<Scored>()
                apps.forEachIndexed { index, entry ->
                    if (store.isHidden(entry.key)) return@forEachIndexed
                    val s = Matcher.score(query, entry.doc, store.foldedAliases(entry.key), prefs.matchPackage, prefs.fuzzy)
                    if (s > 0) scored.add(Scored(entry, s, if (byUsage) store.usageScore(entry.key, now) else 0.0, index))
                }
                scored.sortWith(RANKING)
                scored.map { it.entry }
            }
        }

        adapter.submit(results)
        list.scrollToPosition(0)
        when {
            results.isNotEmpty() -> status.visibility = View.GONE
            apps.isEmpty() -> showStatus(if (app.repo.fresh) R.string.status_no_apps else R.string.status_loading)
            query.isEmpty() -> showStatus(getString(R.string.status_hint, apps.size))
            else -> showStatus(R.string.status_no_results)
        }
    }

    private fun popupWidth() = (resources.displayMetrics.widthPixels * 0.92f).toInt()

    /**
     * While a search is typed the popup keeps one fixed height, filling the space above the
     * keyboard, so it does not grow and shrink with every letter. With an empty search box
     * it is only as tall as the pinned and recent apps.
     */
    private fun setExpanded(expand: Boolean) {
        if (expand == expanded) return
        expanded = expand
        val height = if (expand) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        window.setLayout(popupWidth(), height)
        val root = findViewById<View>(R.id.root)
        root.layoutParams = root.layoutParams.apply { this.height = height }
        val frame = findViewById<View>(R.id.list_frame)
        frame.layoutParams = (frame.layoutParams as android.widget.LinearLayout.LayoutParams).apply {
            this.height = if (expand) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
            weight = if (expand) 1f else 0f
        }
        list.layoutParams = list.layoutParams.apply { this.height = height }
    }

    private class Scored(val entry: AppEntry, val score: Int, val usage: Double, val order: Int)

    private fun showStatus(resId: Int) = showStatus(getString(resId))
    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    // --- actions -------------------------------------------------------------------------

    private fun launchFirst() {
        val first = adapter.first()
        when {
            first != null -> launch(first)
            app.repo.apps.isEmpty() && !app.repo.fresh -> launchWhenReady = true
        }
    }

    private fun launch(entry: AppEntry) {
        try {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(entry.component, app.repo.userFor(entry), null, null)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            app.repo.refreshAsync()
            return
        }
        app.store.recordLaunch(entry.key, app.prefs.keepHistory)
        keptQuery = search.text.toString()
        keptAt = SystemClock.elapsedRealtime()
        close()
    }

    /** Long-press: show the icon on the home screen, or open the menu where that is not possible. */
    private fun onLongPress(entry: AppEntry) {
        if (app.prefs.longPressLocates && entry.mainProfile && LauncherPositions.locate(this, entry.component)) {
            close()
        } else {
            showActions(entry)
        }
    }

    private fun showActions(entry: AppEntry) {
        hideKeyboard()
        AppActions.show(this, app, entry, onChanged = ::runQuery, onLeave = ::close)
    }

    /** Leaves the search, honouring the "show in recent apps" and animation settings. */
    fun close() {
        finish()
        applyAnimationSetting()
    }

    /** Back and a tap outside the popup also end up here. */
    override fun finish() {
        if (app.prefs.showInRecents) super.finish() else finishAndRemoveTask()
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
    }

    @Suppress("DEPRECATION")
    private fun applyAnimationSetting() {
        if (app.prefs.disableAnimations) {
            overridePendingTransition(0, 0)
            window.setWindowAnimations(0)
        }
    }

    companion object {
        private const val KEEP_QUERY_MS = 10_000L
        private var keptQuery = ""
        private var keptAt = 0L

        private val RANKING = Comparator<Scored> { a, b ->
            when {
                a.score != b.score -> b.score.compareTo(a.score)
                a.usage != b.usage -> b.usage.compareTo(a.usage)
                else -> a.order.compareTo(b.order)
            }
        }

        fun intent(context: Context): Intent =
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
