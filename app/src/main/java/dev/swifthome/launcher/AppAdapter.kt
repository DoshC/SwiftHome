package dev.swifthome.launcher

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val onClick: (AppEntry) -> Unit,
    private val onFocused: (AppEntry) -> Unit = {},
) : RecyclerView.Adapter<AppAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()
    private var template: Template = Template.DEFAULT

    val firstItem: AppEntry? get() = items.firstOrNull()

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
        private var entry: AppEntry? = null

        init {
            icon.clipToOutline = true
            view.setOnFocusChangeListener { v, hasFocus ->
                val t = bound ?: return@setOnFocusChangeListener
                // GPU-only animation: scale (+ shadow lift), no layout passes.
                val scale = if (hasFocus) t.focusScale else 1f
                v.animate().scaleX(scale).scaleY(scale).setDuration(FOCUS_ANIM_MS).start()
                if (!t.focusBorder) {
                    val lift = if (hasFocus) Styles.dp(v.context, LIFT_DP).toFloat() else 0f
                    icon.animate().translationZ(lift).setDuration(FOCUS_ANIM_MS).start()
                    label.setTextColor(if (hasFocus) t.text else t.textDim)
                }
                if (t.labels == LabelMode.ON_FOCUS) {
                    label.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                }
                if (hasFocus) entry?.let(onFocused)
            }
        }

        fun bind(entry: AppEntry, t: Template) {
            this.entry = entry
            if (bound != t) applyTemplate(t)
            // Cinematic cards: banners fill the card edge to edge, plain icons float centered.
            val fill = t.layout == AppLayout.HERO && entry.isBanner
            val pad = Styles.dp(itemView.context, if (t.layout != AppLayout.HERO) 6 else if (fill) 0 else 24)
            icon.setPadding(pad, pad, pad, pad)
            icon.scaleType = if (fill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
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
            icon.translationZ = 0f
            val hero = t.layout == AppLayout.HERO
            label.gravity = if (hero) Gravity.START else Gravity.CENTER
            label.setTextColor(if (hero && !itemView.hasFocus()) t.textDim else t.text)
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
        const val FOCUS_ANIM_MS = 140L
        const val LIFT_DP = 14
    }
}
