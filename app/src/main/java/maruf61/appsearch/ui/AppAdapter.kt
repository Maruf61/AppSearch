package maruf61.appsearch.ui

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import maruf61.appsearch.App
import maruf61.appsearch.R
import maruf61.appsearch.data.AppEntry
import maruf61.appsearch.launcher.LauncherPositions

class AppAdapter(
    private val app: App,
    private val onClick: (AppEntry) -> Unit,
    private val onLongClick: (AppEntry) -> Unit,
    private val onMenu: (AppEntry) -> Unit,
) : RecyclerView.Adapter<AppAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()

    var grid = false
    var iconPx = 0
    var textSp = 16f
    var showPosition = false

    fun submit(list: List<AppEntry>) {
        items = list
        notifyDataSetChanged()
    }

    fun first(): AppEntry? = items.firstOrNull()

    override fun getItemCount() = items.size
    override fun getItemViewType(position: Int) = if (grid) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = if (viewType == 1) R.layout.item_app_grid else R.layout.item_app_list
        return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val entry = items[position]
        holder.entry = entry
        holder.title.text = entry.label
        holder.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)

        holder.icon.layoutParams = holder.icon.layoutParams.apply { width = iconPx; height = iconPx }
        val cached = app.icons.cached(entry)
        if (cached != null) {
            holder.icon.setImageBitmap(cached)
        } else {
            holder.icon.setImageDrawable(null)
            app.icons.load(entry) { bitmap -> if (holder.entry === entry) holder.icon.setImageBitmap(bitmap) }
        }

        holder.pin?.visibility = if (app.store.isPinned(entry.key)) View.VISIBLE else View.GONE
        holder.count?.let { c ->
            val launches = app.store.launchCount(entry.key)
            if (launches > 0) {
                c.visibility = View.VISIBLE
                c.text = c.resources.getQuantityString(R.plurals.launch_count, launches, launches)
                c.contentDescription = c.resources.getQuantityString(R.plurals.launch_count_spoken, launches, launches)
            } else {
                c.visibility = View.GONE
            }
        }
        holder.subtitle?.let { sub ->
            val parts = ArrayList<String>(2)
            if (showPosition && entry.mainProfile) LauncherPositions.positions[entry.componentKey]?.let(parts::add)
            if (!entry.mainProfile) parts.add(sub.context.getString(R.string.work_profile))
            if (parts.isEmpty()) {
                sub.visibility = View.GONE
            } else {
                sub.visibility = View.VISIBLE
                sub.text = parts.joinToString(" · ")
            }
        }
    }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        var entry: AppEntry? = null
        val icon: ImageView = view.findViewById(R.id.icon)
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView? = view.findViewById(R.id.subtitle)
        val pin: View? = view.findViewById(R.id.pin)
        val count: TextView? = view.findViewById(R.id.count)

        init {
            view.findViewById<View?>(R.id.more)?.setOnClickListener { entry?.let(onMenu) }
            view.setOnClickListener { entry?.let(onClick) }
            view.setOnLongClickListener { entry?.let(onLongClick); true }
        }
    }
}
