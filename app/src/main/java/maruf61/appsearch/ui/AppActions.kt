package maruf61.appsearch.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.text.InputType
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import maruf61.appsearch.App
import maruf61.appsearch.R
import maruf61.appsearch.data.AppEntry
import maruf61.appsearch.launcher.LauncherPositions
import java.io.File

/**
 * The long-press sheet for one app. Its header answers "where is this app on my home
 * screen?"; the list below offers the other per-app actions.
 */
object AppActions {

    fun show(activity: Activity, app: App, entry: AppEntry, onChanged: () -> Unit, onLeave: () -> Unit) {
        val store = app.store
        val header = LayoutInflater.from(activity).inflate(R.layout.dialog_app_header, null)
        header.findViewById<TextView>(R.id.title).text = entry.label
        header.findViewById<TextView>(R.id.package_name).text = entry.packageName
        val icon = header.findViewById<ImageView>(R.id.icon)
        app.icons.cached(entry)?.let(icon::setImageBitmap) ?: app.icons.load(entry, icon::setImageBitmap)

        val position = if (entry.mainProfile) LauncherPositions.positions[entry.componentKey] else null
        val positionView = header.findViewById<TextView>(R.id.position)
        if (app.prefs.showPosition) {
            positionView.text = position ?: activity.getString(R.string.position_unknown)
        } else {
            positionView.visibility = android.view.View.GONE
        }

        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        fun add(label: String, action: () -> Unit) { labels.add(label); actions.add(action) }

        if (entry.mainProfile && LauncherPositions.canLocate(activity)) {
            add(activity.getString(R.string.action_locate)) {
                if (LauncherPositions.locate(activity, entry.component)) onLeave()
                else Toast.makeText(activity, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
        val pinned = store.isPinned(entry.key)
        add(activity.getString(if (pinned) R.string.action_unpin else R.string.action_pin)) {
            store.setPinned(entry.key, !pinned)
            onChanged()
        }
        add(activity.getString(R.string.action_aliases)) { editAliases(activity, app, entry, onChanged) }
        if (!Lock.concealed(activity)) add(activity.getString(R.string.action_hide)) {
            store.setHidden(entry.key, true)
            Toast.makeText(activity, R.string.toast_hidden, Toast.LENGTH_LONG).show()
            onChanged()
        }
        add(activity.getString(R.string.action_app_info)) {
            try {
                activity.getSystemService(LauncherApps::class.java)
                    .startAppDetailsActivity(entry.component, app.repo.userFor(entry), null, null)
                onLeave()
            } catch (e: Exception) {
                Toast.makeText(activity, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
        add(activity.getString(R.string.action_store)) { openStore(activity, entry.packageName, onLeave) }
        add(activity.getString(R.string.action_share_apk)) { shareApk(activity, entry) }
        add(activity.getString(R.string.action_uninstall)) {
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_DELETE, Uri.parse("package:${entry.packageName}"))
                        .putExtra(Intent.EXTRA_USER, app.repo.userFor(entry))
                )
            } catch (e: Exception) {
                Toast.makeText(activity, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
        val count = store.launchCount(entry.key)
        if (count > 0) {
            add(activity.resources.getQuantityString(R.plurals.action_reset_count, count, count)) {
                store.resetCount(entry.key)
                onChanged()
            }
        }

        AlertDialog.Builder(activity)
            .setCustomTitle(header)
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun editAliases(activity: Activity, app: App, entry: AppEntry, onChanged: () -> Unit) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(app.store.aliases(entry.key).joinToString(", "))
            setHint(R.string.alias_hint)
            setSelection(text.length)
        }
        val pad = Ui.dp(activity, 20)
        val box = FrameLayout(activity).apply { setPadding(pad, Ui.dp(activity, 8), pad, 0); addView(input) }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.alias_title, entry.label))
            .setMessage(R.string.alias_message)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                app.store.setAliases(entry.key, input.text.toString().split(','))
                onChanged()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openStore(activity: Activity, packageName: String, onLeave: () -> Unit) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
            onLeave()
        } catch (e: ActivityNotFoundException) {
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName"))
                )
                onLeave()
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(activity, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Copies the app's base APK into our cache and shares it. Split APKs are not included. */
    private fun shareApk(activity: Activity, entry: AppEntry) {
        Toast.makeText(activity, R.string.toast_preparing_apk, Toast.LENGTH_SHORT).show()
        App.io.execute {
            val shared: File? = try {
                val source = File(activity.packageManager.getApplicationInfo(entry.packageName, 0).sourceDir)
                val dir = File(activity.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
                val name = entry.label.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifEmpty { entry.packageName }
                File(dir, "$name.apk").also { source.copyTo(it, overwrite = true) }
            } catch (e: Exception) {
                null
            }
            App.main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (shared == null) {
                    Toast.makeText(activity, R.string.toast_apk_failed, Toast.LENGTH_SHORT).show()
                    return@post
                }
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", shared)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                activity.startActivity(Intent.createChooser(send, activity.getString(R.string.action_share_apk)))
            }
        }
    }
}
