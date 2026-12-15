package dev.swifthome.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable

/** Builds template-colored drawables in code (no per-template XML needed). */
object Styles {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun background(t: Template): Drawable =
        if (t.scene != Scene.NONE) {
            SceneDrawable(t)
        } else if (t.background == t.backgroundEnd) {
            GradientDrawable().apply { setColor(t.background) }
        } else {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(t.background, t.backgroundEnd),
            )
        }

    /** Focusable surface: plain when idle, highlighted + accent border when focused. */
    fun focusable(context: Context, t: Template, cornerDp: Int = t.cornerDp, strokeDp: Int = 3): Drawable {
        val radius = dp(context, cornerDp).toFloat()
        val focused = GradientDrawable().apply {
            cornerRadius = radius
            setColor(t.surfaceFocus)
            if (t.focusBorder) setStroke(dp(context, strokeDp), t.accent)
        }
        val idle = GradientDrawable().apply {
            cornerRadius = radius
            setColor(t.surface)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), idle)
        }
    }

    /** Gamer tiles: neon tube with a spark running around it while focused. */
    fun neon(context: Context, t: Template): Drawable = NeonDrawable(
        fill = t.surface,
        fillFocused = t.surfaceFocus,
        neon = t.accent,
        spark = 0xFFFF2BD6.toInt(), // magenta tail
        radius = dp(context, t.cornerDp).toFloat(),
        stroke = dp(context, 2).toFloat(),
    )

    /** Classic icon tiles: no frame at rest; focused = glass plate with a blue glow and white rim. */
    fun iconFrame(context: Context, t: Template): Drawable = NeonDrawable(
        fill = 0x00000000,
        fillFocused = t.surfaceFocus,
        neon = t.accent,
        spark = null,
        radius = dp(context, t.cornerDp).toFloat(),
        stroke = dp(context, 2).toFloat(),
        idleStroke = 0,
        core = 0xFFE6EEFF.toInt(),
    )

    /** Modern cards: frosted glass with a hairline; focused = brighter glass, blue glow, white rim. */
    fun glassCard(context: Context, t: Template): Drawable = NeonDrawable(
        fill = t.surface,
        fillFocused = t.surfaceFocus,
        neon = t.accent,
        spark = null,
        radius = dp(context, t.cornerDp).toFloat(),
        stroke = dp(context, 2).toFloat(),
        idleStroke = 0x26FFFFFF,
        core = 0xFFE6F0FF.toInt(),
    )

    /** Gamer cards: each tile has its own neon color; focused = full glow + a running spark. */
    fun neonCard(context: Context, t: Template, position: Int): Drawable {
        val color = GAMER_NEONS[position % GAMER_NEONS.size]
        return NeonDrawable(
            fill = t.surface,
            fillFocused = t.surfaceFocus,
            neon = color,
            spark = 0xFFFFFFFF.toInt(),
            radius = dp(context, t.cornerDp).toFloat(),
            stroke = dp(context, 2).toFloat(),
            idleStroke = (color and 0x00FFFFFF) or (0x8C shl 24),
        )
    }

    private val GAMER_NEONS = intArrayOf(
        0xFFFF2BD6.toInt(), // magenta
        0xFFFF3D7F.toInt(), // pink
        0xFF3D7BFF.toInt(), // blue
        0xFF00E5FF.toInt(), // cyan
        0xFFA23DFF.toInt(), // violet
    )

    /** Round header buttons (search, network, settings): glass circle + accent rim on focus. */
    fun headerButton(context: Context, t: Template): Drawable {
        val focused = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x33FFFFFF)
            setStroke(dp(context, 2), t.accent)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0) })
        }
    }

    /** Soft glass highlight for focusable widgets (the free desktop's clock). */
    fun glassFocus(context: Context): Drawable {
        fun pill(c: Int) = GradientDrawable().apply {
            cornerRadius = dp(context, 18).toFloat()
            setColor(c)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), pill(0x2EFFFFFF))
            addState(intArrayOf(), pill(0x00000000))
        }
    }

    /** "Your way" picture wallpapers: an even dark veil, a bit stronger at the bottom. */
    fun wallpaperVeil(): Drawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0x99000000.toInt(), 0x80000000.toInt(), 0xB3000000.toInt()),
    )

    /** Darkens the backdrop towards the bottom and the left so text stays readable. */
    fun heroScrim(t: Template): Drawable {
        val rgb = t.background and 0x00FFFFFF
        val bottom = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(rgb or (0x40 shl 24), rgb, rgb or (0xD9 shl 24), t.background),
        )
        val left = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(rgb or (0xCC shl 24), rgb or (0x33 shl 24), rgb),
        )
        return LayerDrawable(arrayOf(bottom, left))
    }

    /**
     * Ambient backdrop: the drawable squeezed into a tiny bitmap. When the view
     * stretches it to full screen, bilinear filtering turns it into a soft blur
     * of the app's colors - no RenderEffect, works on any API level, ~1 KB.
     */
    fun ambient(source: Drawable): Bitmap? {
        val copy = source.constantState?.newDrawable()?.mutate() ?: return null
        val big = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
        copy.setBounds(0, 0, 64, 36)
        copy.draw(Canvas(big))
        val small = Bitmap.createScaledBitmap(big, 12, 7, true)
        big.recycle()
        // Richer + darker, so white banners don't wash the screen out.
        val tone = ColorMatrix().apply { setSaturation(1.5f) }
        tone.postConcat(ColorMatrix().apply { setScale(0.5f, 0.5f, 0.5f, 1f) })
        val out = Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(small, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(tone) })
        small.recycle()
        return out
    }
}
