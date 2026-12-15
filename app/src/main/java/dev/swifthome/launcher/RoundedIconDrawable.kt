package dev.swifthome.launcher

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * An app icon as a rounded square, whatever mask the TV's launcher uses
 * (some Google TV builds turn adaptive icons into circles). Adaptive icons are
 * drawn from their two layers clipped to our own shape; legacy icons are drawn
 * as they are. With [glyph] it is instead a plain tile with a centered symbol
 * (the "All apps" tile).
 */
class RoundedIconDrawable private constructor(
    private val src: Drawable?,
    private val glyph: Drawable?,
    private val fill: Int,
    /** Corner radius as a fraction of the side. */
    private val corner: Float,
) : Drawable() {

    private val clip = Path()
    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val layerBounds = Rect()

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        val r = minOf(bounds.width(), bounds.height()) * corner
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        if (fill ushr 24 != 0) {
            paint.color = fill
            canvas.drawPath(clip, paint)
        }
        glyph?.let {
            val side = minOf(b.width(), b.height()) * GLYPH_SIZE
            val l = b.exactCenterX() - side / 2
            val t = b.exactCenterY() - side / 2
            it.setBounds(l.toInt(), t.toInt(), (l + side).toInt(), (t + side).toInt())
            it.draw(canvas)
            return
        }
        val icon = src ?: return
        val save = canvas.save()
        canvas.clipPath(clip)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && icon is AdaptiveIconDrawable) {
            // Layers are 108dp with the visible 72dp in the middle: grow them by 1/4 per side.
            val dx = b.width() / 4
            val dy = b.height() / 4
            layerBounds.set(b.left - dx, b.top - dy, b.right + dx, b.bottom + dy)
            icon.background?.let { it.bounds = layerBounds; it.draw(canvas) }
            icon.foreground?.let { it.bounds = layerBounds; it.draw(canvas) }
        } else {
            icon.bounds = b
            icon.draw(canvas)
        }
        canvas.restoreToCount(save)
    }

    override fun getIntrinsicWidth() = src?.intrinsicWidth?.takeIf { it > 0 } ?: -1

    override fun getIntrinsicHeight() = src?.intrinsicHeight?.takeIf { it > 0 } ?: -1

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        src?.alpha = alpha
        glyph?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val GLYPH_SIZE = 0.42f
        private const val CORNER = 0.24f

        fun of(icon: Drawable) = RoundedIconDrawable(icon, null, 0, CORNER)

        /** A tile with a white symbol on [fill] (transparent fill = just the symbol). */
        fun glyph(symbol: Drawable, fill: Int) =
            RoundedIconDrawable(null, symbol.mutate(), fill, CORNER)
    }
}
