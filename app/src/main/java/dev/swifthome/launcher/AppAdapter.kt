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
    private var template: Template = Template.DEFAULT

    fun submit(newItems: List<AppEntry>) {
        items = newItems
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun setTemplate(newTemplate: Template) {
        if (newTemplate == template) return
        template = newTemplate
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position], template)

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.app_icon)
        private val label: TextView = view.findViewById(R.id.app_label)
        private var bound: Template? = null

        init {
            view.setOnFocusChangeListener { v, hasFocus ->
                val t = bound ?: return@setOnFocusChangeListener
                // GPU-only animation: scale, no layout passes.
                val scale = if (hasFocus) t.focusScale else 1f
                v.animate().scaleX(scale).scaleY(scale).setDuration(FOCUS_ANIM_MS).start()
                if (t.labels == LabelMode.ON_FOCUS) {
                    label.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                }
            }
        }

        fun bind(entry: AppEntry, t: Template) {
            if (bound != t) applyTemplate(t)
            icon.setImageDrawable(entry.icon)
            icon.contentDescription = entry.label
            label.text = entry.label
            itemView.setOnClickListener { onClick(entry) }
        }

        private fun applyTemplate(t: Template) {
            bound = t
            val ctx = itemView.context
            icon.layoutParams = icon.layoutParams.apply {
                width = Styles.dp(ctx, t.tileWidthDp)
                height = Styles.dp(ctx, t.tileHeightDp)
            }
            label.layoutParams = label.layoutParams.apply { width = Styles.dp(ctx, t.tileWidthDp) }
            icon.background = Styles.focusable(ctx, t, strokeDp = if (t.glow) 4 else 3)
            label.setTextColor(t.text)
            label.visibility = when (t.labels) {
                LabelMode.ALWAYS -> View.VISIBLE
                LabelMode.ON_FOCUS -> if (itemView.hasFocus()) View.VISIBLE else View.INVISIBLE
                LabelMode.NEVER -> View.GONE
            }
            itemView.scaleX = 1f
            itemView.scaleY = 1f
        }
    }

    private companion object {
        const val FOCUS_ANIM_MS = 120L
    }
}
