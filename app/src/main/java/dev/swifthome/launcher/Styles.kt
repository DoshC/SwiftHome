package dev.swifthome.launcher

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable

/** Builds template-colored drawables in code (no per-template XML needed). */
object Styles {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun background(t: Template): Drawable =
        if (t.background == t.backgroundEnd) {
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
            setStroke(dp(context, strokeDp), t.accent)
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
}
