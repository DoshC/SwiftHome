package dev.swifthome.launcher

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.swifthome.launcher.ambient.Net
import dev.swifthome.launcher.ambient.Pick
import dev.swifthome.launcher.ambient.Picks
import java.io.File
import java.util.concurrent.ExecutorService

/**
 * "Trending this week" shelf on the cinematic (HERO) home screen. Same card
 * look as the app shelf; artwork is small TMDB stills (w300, ~100 KB each in
 * RGB_565) loaded on [io] and kept in memory while the shelf exists.
 */
class PickAdapter(
    private val io: ExecutorService,
    private val onClick: (Pick) -> Unit,
    private val onFocused: (Pick) -> Unit,
) : RecyclerView.Adapter<PickAdapter.Holder>() {

    private val ui = Handler(Looper.getMainLooper())
    private val images = HashMap<String, Bitmap?>()
    private var items: List<Pick> = emptyList()
    private var template: Template = Template.DEFAULT

    fun submit(newItems: List<Pick>, t: Template) {
        items = newItems
        template = t
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    /** Forgets decoded artwork (cards reload it from the disk cache when shown again). */
    fun trimImages() = images.clear()

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val art: ImageView = view.findViewById(R.id.app_icon)
        private val label: TextView = view.findViewById(R.id.app_label)
        private var pick: Pick? = null

        init {
            art.clipToOutline = true
            art.scaleType = ImageView.ScaleType.CENTER_CROP
            art.setPadding(0, 0, 0, 0)
            label.gravity = Gravity.START
            label.visibility = View.VISIBLE
            view.setOnFocusChangeListener { v, hasFocus ->
                val t = template
                v.animate().scaleX(if (hasFocus) t.focusScale else 1f).scaleY(if (hasFocus) t.focusScale else 1f)
                    .setDuration(FOCUS_ANIM_MS).start()
                art.animate().translationZ(if (hasFocus) Styles.dp(v.context, 14).toFloat() else 0f)
                    .setDuration(FOCUS_ANIM_MS).start()
                label.setTextColor(if (hasFocus) t.text else t.textDim)
                if (hasFocus) pick?.let(onFocused)
            }
        }

        fun bind(p: Pick) {
            pick = p
            val t = template
            val ctx = itemView.context
            // Classic / Modern / Gamer have square app tiles: pictures get their own 16:9 card.
            val designed = t.tile != TileStyle.BANNER
            val w = Styles.dp(ctx, if (designed) DESIGNED_W_DP else t.tileWidthDp)
            val h = Styles.dp(ctx, if (designed) DESIGNED_H_DP else t.tileHeightDp)
            art.layoutParams = art.layoutParams.apply {
                width = w
                height = h
            }
            label.layoutParams = label.layoutParams.apply { width = w }
            art.background = Styles.focusable(ctx, t)
            art.contentDescription = p.title
            label.text = p.title
            label.setTextColor(if (itemView.hasFocus()) t.text else t.textDim)
            itemView.setOnClickListener { onClick(p) }

            val url = Picks.imageUrl(p, "w300")
            if (images.containsKey(url)) {
                art.setImageBitmap(images[url])
                return
            }
            art.setImageDrawable(null)
            val cacheDir = ctx.cacheDir
            io.execute {
                val bmp = try {
                    val file = File(cacheDir, "card_" + Integer.toHexString(url.hashCode()) + ".jpg")
                    Net.decode(Net.cached(url, file), CARD_W, CARD_H)
                } catch (_: Exception) {
                    null
                }
                ui.post {
                    images[url] = bmp
                    if (pick == p) art.setImageBitmap(bmp)
                }
            }
        }
    }

    private companion object {
        const val FOCUS_ANIM_MS = 140L
        const val CARD_W = 300
        const val CARD_H = 169
        const val DESIGNED_W_DP = 208
        const val DESIGNED_H_DP = 104
    }
}
