package dev.swifthome.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val onClick: (AppEntry) -> Unit,
) : RecyclerView.Adapter<AppAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()

    fun submit(newItems: List<AppEntry>) {
        items = newItems
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.app_icon)
        private val label: TextView = view.findViewById(R.id.app_label)

        init {
            view.setOnFocusChangeListener { v, hasFocus ->
                // GPU-only animation: scale, no layout passes.
                val scale = if (hasFocus) FOCUS_SCALE else 1f
                v.animate().scaleX(scale).scaleY(scale).setDuration(FOCUS_ANIM_MS).start()
                label.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
            }
        }

        fun bind(entry: AppEntry) {
            icon.setImageDrawable(entry.icon)
            icon.contentDescription = entry.label
            label.text = entry.label
            itemView.setOnClickListener { onClick(entry) }
        }
    }

    private companion object {
        const val FOCUS_SCALE = 1.12f
        const val FOCUS_ANIM_MS = 120L
    }
}
