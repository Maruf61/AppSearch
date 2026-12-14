package maruf61.appsearch.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import maruf61.appsearch.App
import maruf61.appsearch.BuildConfig
import maruf61.appsearch.R
import maruf61.appsearch.access.LauncherNotification
import maruf61.appsearch.access.SearchTileService
import maruf61.appsearch.access.SearchWidgetProvider
import maruf61.appsearch.data.IconPack
import maruf61.appsearch.data.Prefs
import maruf61.appsearch.launcher.LauncherPositions
import org.json.JSONObject

/** Settings screen, built in code: a scrolling column of switch, choice and action rows. */
class SettingsActivity : Activity() {

    private lateinit var app: App
    private lateinit var content: LinearLayout

    /** The concealed hidden-apps part is shown for this visit only. */
    private var revealed = false
    private var aboutTaps = 0
    private var inHiddenList = false

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as App
        setTheme(Ui.themeFor(app.prefs.theme))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        Ui.fitSystemBars(this, findViewById(R.id.root))
        revealed = savedInstanceState?.getBoolean(STATE_REVEALED) ?: false
        content = findViewById(R.id.content)
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        build()
    }

    private fun build() {
        content.removeAllViews()
        val p = app.prefs

        header(R.string.section_search)
        switch(R.string.pref_rank_usage, R.string.pref_rank_usage_summary, Prefs.RANK_BY_USAGE, true)
        switch(R.string.pref_match_package, R.string.pref_match_package_summary, Prefs.MATCH_PACKAGE, true)
        switch(R.string.pref_fuzzy, R.string.pref_fuzzy_summary, Prefs.FUZZY, true)
        switch(R.string.pref_show_all, R.string.pref_show_all_summary, Prefs.SHOW_ALL_ON_EMPTY, false)

        header(R.string.section_behaviour)
        switch(R.string.pref_quick_exit, R.string.pref_quick_exit_summary, Prefs.QUICK_EXIT, true)
        choice(
            R.string.pref_long_press, Prefs.LONG_PRESS, if (p.longPressLocates) "locate" else "menu",
            listOf("locate", "menu"), listOf(R.string.long_press_locate, R.string.long_press_menu).map(::getString),
        )
        switch(R.string.pref_keep_history, R.string.pref_keep_history_summary, Prefs.KEEP_HISTORY, true) { on ->
            if (!on) app.store.clearRecents()
        }
        switch(R.string.pref_keep_query, R.string.pref_keep_query_summary, Prefs.KEEP_QUERY, false)
        switch(R.string.pref_show_in_recents, 0, Prefs.SHOW_IN_RECENTS, true)
        switch(R.string.pref_disable_animations, 0, Prefs.DISABLE_ANIMATIONS, false)

        header(R.string.section_appearance)
        choice(
            R.string.pref_theme, Prefs.THEME, p.theme,
            listOf("system", "light", "dark", "black"),
            listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark, R.string.theme_black).map(::getString),
        ) { recreate() }
        choice(
            R.string.pref_layout, Prefs.LAYOUT, if (p.grid) "grid" else "list",
            listOf("list", "grid"), listOf(R.string.layout_list, R.string.layout_grid).map(::getString),
        )
        if (p.grid) {
            choice(R.string.pref_grid_columns, Prefs.GRID_COLUMNS, p.gridColumns.toString(), listOf("3", "4", "5", "6"), listOf("3", "4", "5", "6"))
        }
        val sizes = listOf(R.string.size_small, R.string.size_medium, R.string.size_large).map(::getString)
        choice(R.string.pref_icon_size, Prefs.ICON_SIZE, p.iconSize, listOf("s", "m", "l"), sizes)
        choice(R.string.pref_text_size, Prefs.TEXT_SIZE, p.textSize, listOf("s", "m", "l"), sizes)
        val packs = IconPack.installed(this)
        choice(
            R.string.pref_icon_pack, Prefs.ICON_PACK, p.iconPack,
            listOf("") + packs.map { it.first }, listOf(getString(R.string.icon_pack_system)) + packs.map { it.second },
        ) { app.icons.setIconPack(app.prefs.iconPack) }

        header(R.string.section_position)
        switch(R.string.pref_show_position, R.string.pref_show_position_summary, Prefs.SHOW_POSITION, false) { on ->
            if (on) {
                // Saved only once reading actually works; root only after the explanation.
                app.prefs.sp.edit().putBoolean(Prefs.SHOW_POSITION, false).apply()
                enablePositions(allowRoot = false)
            } else {
                positionsOff()
            }
        }

        header(R.string.section_access)
        switch(R.string.pref_notification, R.string.pref_notification_summary, Prefs.NOTIFICATION, false) { on ->
            if (on && !LauncherNotification.canPost(this) && Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            } else {
                LauncherNotification.sync(this)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            action(R.string.pref_add_tile, getString(R.string.pref_add_tile_summary)) { addTile() }
        }
        val widgets = getSystemService(AppWidgetManager::class.java)
        if (widgets != null && widgets.isRequestPinAppWidgetSupported) {
            action(R.string.pref_add_widget, getString(R.string.pref_add_widget_summary)) {
                widgets.requestPinAppWidget(ComponentName(this, SearchWidgetProvider::class.java), null, null)
            }
        }

        header(R.string.section_data)
        // With "conceal" on, this part only exists after the secret taps on the About row.
        if (!Lock.concealed(this) || revealed) {
            val hiddenCount = app.repo.apps.count { app.store.isHidden(it.key) }
            action(R.string.pref_hidden_apps, resources.getQuantityString(R.plurals.hidden_count, hiddenCount, hiddenCount)) { manageHidden() }
            action(
                R.string.pref_lock,
                getString(
                    when (Lock.mode(this)) {
                        Lock.DEVICE -> R.string.lock_device
                        Lock.PASSWORD -> R.string.lock_password
                        else -> R.string.lock_off_summary
                    }
                ),
            ) { chooseProtection() }
            concealSwitch()
        }
        action(R.string.pref_clear_recents, null) {
            app.store.clearRecents()
            toast(R.string.toast_recents_cleared)
        }
        action(R.string.pref_reset_counters, getString(R.string.pref_reset_counters_summary)) {
            confirm(R.string.pref_reset_counters) {
                app.store.clearUsage()
                toast(R.string.toast_counters_reset)
            }
        }
        action(R.string.pref_export, getString(R.string.pref_export_summary)) {
            Lock.authenticate(this) { startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, "appsearch-backup.json"),
                REQUEST_EXPORT,
            ) }
        }
        action(R.string.pref_import, getString(R.string.pref_import_summary)) {
            Lock.authenticate(this) { startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
                REQUEST_IMPORT,
            ) }
        }

        header(R.string.section_about)
        val (about, _) = row(
            getString(R.string.app_name),
            getString(R.string.about_summary, BuildConfig.VERSION_NAME, app.repo.apps.size),
        )
        about.background = null // no touch feedback: the taps below are meant to be unnoticeable
        about.setOnClickListener { onAboutTap() }
    }

    // --- feature toggles -----------------------------------------------------------------

    /** Says what root is used for before anything is run as root. */
    private fun explainRoot() {
        AlertDialog.Builder(this)
            .setTitle(R.string.root_title)
            .setMessage(R.string.root_message)
            .setPositiveButton(R.string.root_continue) { _, _ -> enablePositions(allowRoot = true) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> positionsOff() }
            .setOnCancelListener { positionsOff() }
            .show()
    }

    private fun positionsOff() {
        app.prefs.sp.edit().putBoolean(Prefs.SHOW_POSITION, false).putBoolean(Prefs.POSITION_ROOT, false).apply()
        LauncherPositions.clear(this)
        if (!isDestroyed) build()
    }

    /** First call is without root. Root is tried only from the explanation dialog. */
    private fun enablePositions(allowRoot: Boolean) {
        toast(R.string.toast_position_reading)
        App.io.execute {
            val result = LauncherPositions.refresh(app, allowRoot)
            App.main.post {
                when (result) {
                    is LauncherPositions.Result.Ok -> {
                        app.prefs.sp.edit()
                            .putBoolean(Prefs.SHOW_POSITION, true)
                            .putBoolean(Prefs.POSITION_ROOT, result.usedRoot)
                            .apply()
                        if (!isDestroyed) build()
                        val message = if (result.usedRoot) R.string.toast_position_ok_root else R.string.toast_position_ok
                        Toast.makeText(this, getString(message, result.count), Toast.LENGTH_LONG).show()
                    }
                    LauncherPositions.Result.RootDenied -> {
                        // Keep the setting on: every start tries again, so it begins to
                        // work as soon as root is granted, without coming back here.
                        app.prefs.sp.edit()
                            .putBoolean(Prefs.SHOW_POSITION, true)
                            .putBoolean(Prefs.POSITION_ROOT, true)
                            .apply()
                        if (!isDestroyed) {
                            build()
                            AlertDialog.Builder(this)
                                .setTitle(R.string.root_denied_title)
                                .setMessage(R.string.root_denied_message)
                                .setPositiveButton(android.R.string.ok, null)
                                .show()
                        }
                    }
                    LauncherPositions.Result.NeedsRoot -> {
                        positionsOff()
                        if (!isDestroyed) explainRoot()
                    }
                    is LauncherPositions.Result.Failed -> {
                        positionsOff()
                        if (!isDestroyed) {
                            AlertDialog.Builder(this)
                                .setTitle(R.string.root_failed_title)
                                .setMessage(result.reason)
                                .setPositiveButton(android.R.string.ok, null)
                                .show()
                        }
                    }
                }
            }
        }
    }

    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, SearchTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_search),
            mainExecutor,
        ) { }
    }

    private fun manageHidden() {
        Lock.authenticate(this) {
            inHiddenList = true
            startActivityForResult(Intent(this, HiddenAppsActivity::class.java), REQUEST_HIDDEN)
        }
    }

    /** Seven taps on the About row reveal the concealed part. Deliberately gives no hint. */
    private fun onAboutTap() {
        if (!Lock.concealed(this) || revealed) return
        if (++aboutTaps >= REVEAL_TAPS) {
            aboutTaps = 0
            revealed = true
            build()
        }
    }

    private fun concealSwitch() {
        val (row, _) = row(getString(R.string.pref_conceal), getString(R.string.pref_conceal_summary))
        val sw = Switch(this).apply {
            isChecked = Lock.concealed(this@SettingsActivity)
            isClickable = false
            isFocusable = false
        }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@SettingsActivity, 12)
        })
        row.setOnClickListener {
            if (sw.isChecked) {
                Lock.setConcealed(this, false)
                sw.isChecked = false
            } else {
                AlertDialog.Builder(this)
                    .setTitle(R.string.pref_conceal)
                    .setMessage(R.string.conceal_message)
                    .setPositiveButton(R.string.conceal_confirm) { _, _ ->
                        Lock.setConcealed(this, true)
                        revealed = true // stays visible until this page is left
                        sw.isChecked = true
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_REVEALED, revealed && isChangingConfigurations)
    }

    override fun onStop() {
        super.onStop()
        // Leaving the page conceals the part again; visiting the hidden list itself does not count.
        if (!inHiddenList && !isChangingConfigurations) {
            revealed = false
            aboutTaps = 0
        }
    }

    /** Changing the protection first asks for the current fingerprint or password. */
    private fun chooseProtection() {
        Lock.authenticate(this) {
            val values = listOf(Lock.OFF, Lock.DEVICE, Lock.PASSWORD)
            val labels = listOf(R.string.lock_off, R.string.lock_device, R.string.lock_password).map(::getString)
            AlertDialog.Builder(this)
                .setTitle(R.string.pref_lock)
                .setSingleChoiceItems(labels.toTypedArray(), values.indexOf(Lock.mode(this))) { dialog, which ->
                    dialog.dismiss()
                    when (values[which]) {
                        Lock.OFF -> { Lock.setOff(this); build() }
                        // Proving it works once before saving avoids locking yourself out.
                        Lock.DEVICE -> Lock.devicePrompt(this) { Lock.setDevice(this); build() }
                        Lock.PASSWORD -> Lock.choosePassword(this) { build() }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    override fun onRestart() {
        super.onRestart()
        // Coming back from the hidden list is handled in onActivityResult, which knows how it was left.
        if (!inHiddenList) build()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode != REQUEST_NOTIFICATIONS) return
        if (!LauncherNotification.canPost(this)) {
            app.prefs.sp.edit().putBoolean(Prefs.NOTIFICATION, false).apply()
            toast(R.string.toast_notification_denied)
            build()
        }
        LauncherNotification.sync(this)
    }

    // --- backup --------------------------------------------------------------------------

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_HIDDEN) {
            inHiddenList = false
            if (resultCode != RESULT_OK) {
                // The list was left some other way than Back (Home, Recents, screen off).
                revealed = false
                aboutTaps = 0
            }
            build()
            return
        }
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQUEST_EXPORT -> try {
                val json = JSONObject()
                    .put("format", BACKUP_FORMAT)
                    .put("settings", app.prefs.toJson())
                    .put("data", app.store.toJson())
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString(2).toByteArray()) }
                toast(R.string.toast_export_ok)
            } catch (e: Exception) {
                toast(R.string.toast_export_failed)
            }
            REQUEST_IMPORT -> try {
                val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val json = JSONObject(text)
                require(json.optInt("format") == BACKUP_FORMAT)
                // Read both parts before changing anything, so a broken file changes nothing.
                val settings = json.getJSONObject("settings")
                val data = json.getJSONObject("data")
                // Using root is only ever switched on by hand, never by a backup file.
                settings.put(Prefs.SHOW_POSITION, app.prefs.showPosition)
                settings.put(Prefs.POSITION_ROOT, app.prefs.positionRoot)
                app.prefs.fromJson(settings)
                app.store.restore(data)
                app.icons.setIconPack(app.prefs.iconPack)
                LauncherNotification.sync(this)
                if (app.prefs.showPosition) App.io.execute { LauncherPositions.refresh(app, app.prefs.positionRoot) } else LauncherPositions.clear(this)
                toast(R.string.toast_import_ok)
                recreate()
            } catch (e: Exception) {
                toast(R.string.toast_import_failed)
            }
        }
    }

    // --- row builders --------------------------------------------------------------------

    private fun header(titleRes: Int) {
        val tv = TextView(this)
        tv.setText(titleRes)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        tv.setTextColor(themeColor(android.R.attr.colorAccent))
        tv.typeface = android.graphics.Typeface.DEFAULT_BOLD
        tv.setPadding(Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 6))
        content.addView(tv)
    }

    private fun row(title: CharSequence, summary: CharSequence?): Pair<LinearLayout, LinearLayout> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@SettingsActivity, 56)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 10), Ui.dp(context, 20), Ui.dp(context, 10))
            val outValue = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(themeColor(android.R.attr.textColorPrimary))
        })
        if (!summary.isNullOrEmpty()) {
            texts.addView(TextView(this).apply {
                text = summary
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(themeColor(android.R.attr.textColorSecondary))
            })
        }
        row.addView(texts)
        content.addView(row)
        return row to texts
    }

    private fun switch(titleRes: Int, summaryRes: Int, key: String, default: Boolean, onChange: ((Boolean) -> Unit)? = null) {
        val (row, _) = row(getString(titleRes), if (summaryRes != 0) getString(summaryRes) else null)
        val sw = Switch(this).apply {
            isChecked = app.prefs.sp.getBoolean(key, default)
            isClickable = false
            isFocusable = false
        }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@SettingsActivity, 12)
        })
        row.setOnClickListener {
            val on = !sw.isChecked
            sw.isChecked = on
            app.prefs.sp.edit().putBoolean(key, on).apply()
            onChange?.invoke(on)
        }
    }

    private fun choice(
        titleRes: Int, key: String, current: String, values: List<String>, labels: List<String>,
        onChange: (() -> Unit)? = null,
    ) {
        val index = values.indexOf(current).coerceAtLeast(0)
        val (row, _) = row(getString(titleRes), labels[index])
        row.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setSingleChoiceItems(labels.toTypedArray(), index) { dialog, which ->
                    app.prefs.sp.edit().putString(key, values[which]).apply()
                    dialog.dismiss()
                    build()
                    onChange?.invoke()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun action(titleRes: Int, summary: CharSequence?, onClick: (() -> Unit)?) {
        val (row, _) = row(getString(titleRes), summary)
        if (onClick != null) row.setOnClickListener { onClick() } else row.background = null
    }

    private fun confirm(titleRes: Int, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setMessage(R.string.confirm_cannot_undo)
            .setPositiveButton(android.R.string.ok) { _, _ -> onYes() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toast(resId: Int) = Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()

    private fun themeColor(attr: Int): Int {
        val a = obtainStyledAttributes(intArrayOf(attr))
        try { return a.getColor(0, 0) } finally { a.recycle() }
    }

    private companion object {
        const val REQUEST_NOTIFICATIONS = 1
        const val REQUEST_EXPORT = 2
        const val REQUEST_IMPORT = 3
        const val BACKUP_FORMAT = 1
        const val REVEAL_TAPS = 7
        const val REQUEST_HIDDEN = 4
        const val STATE_REVEALED = "revealed"
    }
}
