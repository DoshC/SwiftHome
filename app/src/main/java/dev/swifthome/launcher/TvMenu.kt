package dev.swifthome.launcher

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One choice of a [TvMenu]. */
class TvMenuItem(
    val label: String,
    val icon: Int = 0,
    /** Shown on the right, dimmed (a current value, a count...). */
    val detail: String? = null,
    /** Destructive actions (remove, reset) are tinted red. */
    val danger: Boolean = false,
    val action: () -> Unit,
)

/**
 * SwiftHome's own pop-up menu, in place of the stock grey Android dialog:
 * a dark glass panel with icon rows; the focused row turns into a white pill
 * (like Apple TV / Google TV menus) and the panel eases in. Plain views and
 * GradientDrawables only, so it costs nothing while closed.
 */
object TvMenu {

    fun show(activity: Activity, title: String, items: List<TvMenuItem>, subtitle: String? = null): Dialog {
        fun dp(v: Int) = Styles.dp(activity, v)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(22), dp(14), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(0xF0151519.toInt())
                setStroke(dp(1), 0x26FFFFFF)
            }
        }
        panel.addView(
            TextView(activity).apply {
                text = title
                textSize = 21f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(14), 0, dp(14), if (subtitle == null) dp(14) else dp(2))
            },
        )
        if (subtitle != null) {
            panel.addView(
                TextView(activity).apply {
                    text = subtitle
                    textSize = 14f
                    setTextColor(0xFF9A9AA3.toInt())
                    setPadding(dp(14), 0, dp(14), dp(14))
                },
            )
        }

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        // Run the choice on the main window: views of the closed dialog never run posted work.
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        items.forEach { item -> list.addView(row(activity, item) { dialog.dismiss(); main.post(item.action) }) }
        // Long lists scroll inside the panel instead of growing past the screen.
        val maxList = (activity.resources.displayMetrics.heightPixels * 0.7f).toInt()
        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        panel.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (items.size > 8) maxList else ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        dialog.setContentView(panel, ViewGroup.LayoutParams(dp(460), ViewGroup.LayoutParams.WRAP_CONTENT))
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
            setGravity(Gravity.CENTER)
        }
        // Ease in: slight zoom + fade.
        panel.alpha = 0f
        panel.scaleX = 0.94f
        panel.scaleY = 0.94f
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170L)
            .setInterpolator(DecelerateInterpolator()).start()
        dialog.show()
        list.getChildAt(0)?.requestFocus()
        return dialog
    }

    private fun row(activity: Activity, item: TvMenuItem, onPick: () -> Unit): View {
        fun dp(v: Int) = Styles.dp(activity, v)
        val idleText = if (item.danger) 0xFFFF7A7A.toInt() else 0xFFECECEF.toInt()
        val focusText = if (item.danger) 0xFFC62828.toInt() else 0xFF111114.toInt()
        val pill = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(0x00000000)
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isClickable = true
            setPadding(dp(16), dp(13), dp(18), dp(13))
            background = pill
            setOnClickListener { onPick() }
        }
        val icon = ImageView(activity).apply {
            if (item.icon != 0) setImageResource(item.icon)
            setColorFilter(idleText)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (item.icon != 0) {
            row.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) })
        }
        val label = TextView(activity).apply {
            text = item.label
            textSize = 17f
            setTextColor(idleText)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val detail = item.detail?.let {
            TextView(activity).apply {
                text = it
                textSize = 14f
                setTextColor(0xFF8E8E96.toInt())
                setPadding(dp(12), 0, 0, 0)
                maxLines = 1
            }.also(row::addView)
        }
        row.setOnFocusChangeListener { v, focused ->
            pill.setColor(if (focused) 0xFFF4F4F6.toInt() else 0x00000000)
            label.setTextColor(if (focused) focusText else idleText)
            icon.setColorFilter(if (focused) focusText else idleText)
            detail?.setTextColor(if (focused) 0xFF55555E.toInt() else 0xFF8E8E96.toInt())
            label.typeface = if (focused) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            v.animate().scaleX(if (focused) 1.03f else 1f).scaleY(if (focused) 1.03f else 1f).setDuration(120L).start()
        }
        return row.also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(4) }
        }
    }
}
