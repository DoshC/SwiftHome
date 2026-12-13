package dev.swifthome.launcher.custom

import android.content.Context
import android.view.View
import android.view.ViewGroup

/**
 * "Free" desktop for the "Your way" home: an invisible grid of [columns] x
 * [rows] cells where each tile sits in the cell the user left it in, gaps
 * included, like icons on a computer desktop.
 *
 * Tiles are laid out at their real cell position (so D-pad focus and scrolling
 * see where they are); a move glides there with a short GPU-only animation.
 */
class FreeGrid(context: Context) : ViewGroup(context) {

    var cellWidth = 1
    var cellHeight = 1
    var columns = 1
    var rows = 1

    /** Puts [child] in cell ([col], [row]); [animate] glides it from where it is. */
    fun place(child: View, col: Int, row: Int, animate: Boolean) {
        val x = paddingLeft + col * cellWidth
        val y = paddingTop + row * cellHeight
        if (animate && child.isLaidOut) {
            // Start the glide from the current spot, then let the layout move it.
            child.animate().cancel()
            child.translationX += (child.left - x).toFloat()
            child.translationY += (child.top - y).toFloat()
            child.animate().translationX(0f).translationY(0f).setDuration(GLIDE_MS).start()
        } else {
            child.translationX = 0f
            child.translationY = 0f
        }
        child.setTag(KEY_CELL, col to row)
        child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val spec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) getChildAt(i).measure(spec, spec)
        setMeasuredDimension(
            resolveSize(paddingLeft + columns * cellWidth + paddingRight, widthMeasureSpec),
            paddingTop + rows * cellHeight + paddingBottom,
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            @Suppress("UNCHECKED_CAST")
            val (col, row) = c.getTag(KEY_CELL) as? Pair<Int, Int> ?: (0 to 0)
            val x = paddingLeft + col * cellWidth
            val y = paddingTop + row * cellHeight
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }

    private companion object {
        const val GLIDE_MS = 160L
        val KEY_CELL = dev.swifthome.launcher.R.id.free_cell
    }
}
