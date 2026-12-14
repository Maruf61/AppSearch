package maruf61.appsearch.ui

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import maruf61.appsearch.App
import maruf61.appsearch.R
import maruf61.appsearch.data.AppEntry
import maruf61.appsearch.search.Normalizer

/** Full list of apps with a tick box each: ticked apps are hidden from search. */
class HiddenAppsActivity : Activity() {

    private lateinit var app: App
    private lateinit var count: TextView
    private lateinit var empty: TextView
    private lateinit var adapter: Adapter

    /** Hidden apps first, then the rest; fixed when the screen opens so rows do not jump while ticking. */
    private lateinit var all: List<AppEntry>

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as App
        setTheme(Ui.themeFor(app.prefs.theme))
        super.onCreate(savedInstanceState)
        if (Lock.enabled(this)) {
            // Keep the list out of screenshots and the recent-apps preview.
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        setContentView(R.layout.activity_hidden_apps)
        Ui.fitSystemBars(this, findViewById(R.id.root))

        setResult(RESULT_OK)
        count = findViewById(R.id.count)
        empty = findViewById(R.id.empty)
        findViewById<View>(R.id.back).setOnClickListener { finish() }

        val store = app.store
        all = app.repo.apps.sortedBy { if (store.isHidden(it.key)) 0 else 1 }

        adapter = Adapter()
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@HiddenAppsActivity)
            adapter = this@HiddenAppsActivity.adapter
            itemAnimator = null
        }
        findViewById<EditText>(R.id.filter).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter(s.toString())
        })
        findViewById<View>(R.id.show_all).setOnClickListener {
            for (entry in all) if (store.isHidden(entry.key)) store.setHidden(entry.key, false)
            adapter.notifyDataSetChanged()
            updateCount()
        }
        applyFilter("")
        updateCount()
    }

    override fun onStop() {
        super.onStop()
        // A protected list closes when left, so coming back always asks again.
        if (isChangingConfigurations) return
        // Tells Settings the list was not closed with Back, so a concealed section hides again.
        setResult(RESULT_CANCELED)
        if (Lock.enabled(this)) finish()
    }

    private fun applyFilter(text: String) {
        val query = Normalizer.foldQuery(text)
        val shown = if (query.isEmpty()) all else all.filter {
            it.doc.folded.contains(query) || it.packageName.lowercase().contains(query)
        }
        adapter.items = shown
        adapter.notifyDataSetChanged()
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun updateCount() {
        val hidden = all.count { app.store.isHidden(it.key) }
        count.text = resources.getQuantityString(R.plurals.hidden_count, hidden, hidden)
        findViewById<View>(R.id.show_all).visibility = if (hidden > 0) View.VISIBLE else View.INVISIBLE
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        var items: List<AppEntry> = emptyList()

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_app_check, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            holder.entry = entry
            holder.title.text = entry.label
            holder.subtitle.text =
                if (entry.mainProfile) entry.packageName
                else getString(R.string.work_profile) + " · " + entry.packageName
            holder.check.isChecked = app.store.isHidden(entry.key)
            val cached = app.icons.cached(entry)
            if (cached != null) {
                holder.icon.setImageBitmap(cached)
            } else {
                holder.icon.setImageDrawable(null)
                app.icons.load(entry) { bitmap -> if (holder.entry === entry) holder.icon.setImageBitmap(bitmap) }
            }
        }
    }

    private inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        var entry: AppEntry? = null
        val icon: ImageView = view.findViewById(R.id.icon)
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView = view.findViewById(R.id.subtitle)
        val check: CheckBox = view.findViewById(R.id.check)

        init {
            view.setOnClickListener {
                val e = entry ?: return@setOnClickListener
                val hide = !app.store.isHidden(e.key)
                app.store.setHidden(e.key, hide)
                check.isChecked = hide
                updateCount()
            }
        }
    }
}
