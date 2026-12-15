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
    /** Long-press OK on a tile (the "Your way" home: move, hide...). */
    private val onLongClick: ((AppEntry) -> Unit)? = null,
    /** The "All apps" tile that ends a shortened row/grid. */
    private val onAllApps: () -> Unit = {},
) : RecyclerView.Adapter<AppAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()
    private var template: Template = Template.DEFAULT

    // "Your way" home: the user picks the tile size and when names show.
    private var widthOverride: Int? = null
    private var labelOverride: LabelMode? = null
    private var styleVersion = 0

    /** Apps shown before the "All apps" tile; Int.MAX_VALUE = all of them, no extra tile. */
    private var limit = Int.MAX_VALUE

    /** Package of the tile being moved: drawn selected (highlighted) until the move ends. */
    var moving: String? = null
        set(value) {
            field = value
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

    private val tileW get() = widthOverride ?: template.tileWidthDp
    private val tileH get() = widthOverride?.let { it * 9 / 16 } ?: template.tileHeightDp
    private val labels get() = labelOverride ?: template.labels
    private val shown get() = minOf(items.size, limit)
    private val hasAllTile get() = items.size > limit

    val firstItem: AppEntry? get() = items.firstOrNull()

    fun submit(newItems: List<AppEntry>) {
        items = newItems
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun setTemplate(newTemplate: Template) {
        if (newTemplate == template) return
        template = newTemplate
        styleVersion++
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    /** Shows only the first [max] apps followed by an "All apps" tile (Int.MAX_VALUE = all). */
    fun setLimit(max: Int) {
        if (max == limit) return
        limit = max
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    /** Overrides the template's tile width (dp, 16:9) and label mode; null = template default. */
    fun setTileStyle(widthDp: Int?, labelMode: LabelMode?) {
        if (widthDp == widthOverride && labelMode == labelOverride) return
        widthOverride = widthDp
        labelOverride = labelMode
        styleVersion++
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun positionOf(pkg: String) = items.indexOfFirst { it.component.packageName == pkg }

    override fun getItemCount() = shown + if (hasAllTile) 1 else 0

    override fun getItemViewType(position: Int) = if (template.tile == TileStyle.CARD) CARD else PLAIN

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = if (viewType == CARD) R.layout.item_app_card else R.layout.item_app
        return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
    }

    override fun onBindViewHolder(holder: Holder, position: Int) =
        holder.bind(items.getOrNull(position)?.takeIf { position < shown }, position, template)

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.app_icon)
        private val label: TextView = view.findViewById(R.id.app_label)
        private var bound: Template? = null
        private var boundVersion = -1
        private var boundPosition = -1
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
                if (labels == LabelMode.ON_FOCUS) {
                    label.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                }
                if (hasFocus) entry?.let(onFocused)
            }
        }

        /** [entry] null = the "All apps" tile. */
        fun bind(entry: AppEntry?, position: Int, t: Template) {
            this.entry = entry
            if (bound != t || boundVersion != styleVersion || (t.tile == TileStyle.CARD && boundPosition != position)) {
                applyTemplate(t, position)
            }
            val ctx = itemView.context
            when {
                entry == null -> {
                    icon.setPadding(0, 0, 0, 0)
                    icon.scaleType = ImageView.ScaleType.FIT_CENTER
                    val symbol = ctx.getDrawable(if (t.layout == AppLayout.GRID) R.drawable.ic_apps else R.drawable.ic_add)!!
                    // Classic: a glass tile like an app icon; cards: just the symbol.
                    val fill = if (t.tile == TileStyle.ICON) 0x29FFFFFF else 0
                    icon.setImageDrawable(RoundedIconDrawable.glyph(symbol, fill))
                    icon.contentDescription = ctx.getString(R.string.nav_all_apps)
                    label.text = ctx.getString(R.string.nav_all_apps)
                    itemView.setOnClickListener { onAllApps() }
                    itemView.setOnLongClickListener(null)
                    itemView.isSelected = false
                    return
                }
                t.tile == TileStyle.CARD -> {
                    icon.setPadding(0, 0, 0, 0)
                    icon.scaleType = ImageView.ScaleType.FIT_CENTER
                    icon.setImageDrawable(RoundedIconDrawable.of(entry.icon))
                }
                t.tile == TileStyle.ICON -> {
                    // Room for the glow frame around the icon.
                    val pad = Styles.dp(ctx, 9)
                    icon.setPadding(pad, pad, pad, pad)
                    icon.scaleType = ImageView.ScaleType.FIT_CENTER
                    icon.setImageDrawable(RoundedIconDrawable.of(entry.icon))
                }
                else -> {
                    // Cinematic cards: banners fill the card edge to edge, plain icons float centered.
                    val fill = t.layout == AppLayout.HERO && entry.isBanner
                    val pad = Styles.dp(ctx, if (t.layout != AppLayout.HERO) 6 else if (fill) 0 else 24)
                    icon.setPadding(pad, pad, pad, pad)
                    icon.scaleType = if (fill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                    icon.setImageDrawable(entry.icon)
                }
            }
            icon.contentDescription = entry.label
            label.text = entry.label
            itemView.setOnClickListener { onClick(entry) }
            onLongClick?.let { cb -> itemView.setOnLongClickListener { cb(entry); true } }
            itemView.isSelected = entry.component.packageName == moving
        }

        private fun applyTemplate(t: Template, position: Int) {
            bound = t
            boundVersion = styleVersion
            boundPosition = position
            val ctx = itemView.context
            icon.translationZ = 0f
            itemView.scaleX = 1f
            itemView.scaleY = 1f
            label.setTextColor(t.text)
            if (t.tile == TileStyle.CARD) {
                itemView.layoutParams = itemView.layoutParams.apply {
                    width = Styles.dp(ctx, t.tileWidthDp)
                    height = Styles.dp(ctx, t.tileHeightDp)
                }
                icon.layoutParams = icon.layoutParams.apply {
                    width = Styles.dp(ctx, t.iconDp)
                    height = Styles.dp(ctx, t.iconDp)
                }
                icon.background = null
                icon.clipToOutline = false
                itemView.background =
                    if (t.glow) Styles.neonCard(ctx, t, position) else Styles.glassCard(ctx, t)
                label.visibility = View.VISIBLE
                return
            }
            icon.layoutParams = icon.layoutParams.apply {
                width = Styles.dp(ctx, tileW)
                height = Styles.dp(ctx, tileH)
            }
            label.layoutParams = label.layoutParams.apply { width = Styles.dp(ctx, tileW) }
            icon.clipToOutline = t.tile != TileStyle.ICON
            icon.background = when {
                t.tile == TileStyle.ICON -> Styles.iconFrame(ctx, t)
                t.glow -> Styles.neon(ctx, t)
                else -> Styles.focusable(ctx, t, strokeDp = 3)
            }
            val hero = t.layout == AppLayout.HERO
            label.gravity = if (hero) Gravity.START else Gravity.CENTER
            label.setTextColor(if (hero && !itemView.hasFocus()) t.textDim else t.text)
            if (t.tile == TileStyle.ICON) label.setShadowLayer(6f, 0f, 1f, 0x99000000.toInt())
            label.visibility = when (labels) {
                LabelMode.ALWAYS -> View.VISIBLE
                LabelMode.ON_FOCUS -> if (itemView.hasFocus()) View.VISIBLE else View.INVISIBLE
                LabelMode.NEVER -> View.GONE
            }
        }
    }

    private companion object {
        const val FOCUS_ANIM_MS = 140L
        const val LIFT_DP = 14
        const val PLAIN = 0
        const val CARD = 1
    }
}
