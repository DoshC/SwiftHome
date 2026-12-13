package dev.swifthome.launcher.custom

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
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.Template
import dev.swifthome.launcher.ambient.Net
import java.io.File
import java.util.concurrent.ExecutorService

/** A picture card: a trending title or a YouTube video. */
class ArtCard(val title: String, val imageUrl: String, val open: () -> Unit)

/**
 * Row of picture cards for the "Your way" home. Small stills (~300x169,
 * RGB_565 ~100 KB each) cached on disk and decoded on [io].
 */
class ArtAdapter(private val io: ExecutorService) : RecyclerView.Adapter<ArtAdapter.Holder>() {

    private val ui = Handler(Looper.getMainLooper())
    private val images = HashMap<String, Bitmap?>()
    private var items: List<ArtCard> = emptyList()
    private var template: Template = Template.DEFAULT
    private var widthDp = 192

    fun submit(newItems: List<ArtCard>, t: Template, tileWidthDp: Int) {
        items = newItems
        template = t
        widthDp = tileWidthDp
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun trimImages() = images.clear()

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val art: ImageView = view.findViewById(R.id.app_icon)
        private val label: TextView = view.findViewById(R.id.app_label)
        private var card: ArtCard? = null

        init {
            art.clipToOutline = true
            art.scaleType = ImageView.ScaleType.CENTER_CROP
            art.setPadding(0, 0, 0, 0)
            label.gravity = Gravity.START
            label.visibility = View.VISIBLE
            view.setOnFocusChangeListener { v, hasFocus ->
                val s = if (hasFocus) template.focusScale else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(140L).start()
                label.setTextColor(if (hasFocus) template.text else template.textDim)
            }
        }

        fun bind(c: ArtCard) {
            card = c
            val ctx = itemView.context
            val w = Styles.dp(ctx, widthDp)
            art.layoutParams = art.layoutParams.apply {
                width = w
                height = w * 9 / 16
            }
            label.layoutParams = label.layoutParams.apply { width = w }
            art.background = Styles.focusable(ctx, template)
            art.contentDescription = c.title
            label.text = c.title
            label.setTextColor(if (itemView.hasFocus()) template.text else template.textDim)
            itemView.setOnClickListener { c.open() }

            if (images.containsKey(c.imageUrl)) {
                art.setImageBitmap(images[c.imageUrl])
                return
            }
            art.setImageDrawable(null)
            val cacheDir = ctx.cacheDir
            io.execute {
                val bmp = try {
                    val file = File(cacheDir, "art_" + Integer.toHexString(c.imageUrl.hashCode()) + ".jpg")
                    Net.decode(Net.cached(c.imageUrl, file), CARD_W, CARD_H)
                } catch (_: Exception) {
                    null
                }
                ui.post {
                    images[c.imageUrl] = bmp
                    if (card === c) art.setImageBitmap(bmp)
                }
            }
        }
    }

    private companion object {
        const val CARD_W = 320
        const val CARD_H = 180
    }
}
