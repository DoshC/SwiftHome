package dev.swifthome.launcher.custom

import android.app.Activity
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.Template
import dev.swifthome.launcher.ambient.Weather
import java.util.Locale
import java.util.concurrent.ExecutorService

/** The "Your way" widgets: clock and search bar, built from a block's options. */
internal object Widgets {

    private val CLOCK_SP = floatArrayOf(40f, 72f, 112f)
    private val GRAVITY = intArrayOf(Gravity.START, Gravity.CENTER_HORIZONTAL, Gravity.END)

    /** Clock with optional date and weather (Open-Meteo, refreshed when the home is rebuilt). */
    fun clock(activity: Activity, s: Section, t: Template, io: ExecutorService): View {
        val gravity = GRAVITY[s.optInt("align").coerceIn(0, 2)]
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            this.gravity = gravity
            setPadding(0, Styles.dp(activity, 4), 0, Styles.dp(activity, 8))
        }
        val time = if (s.flag("h24")) "HH:mm" else "h:mm"
        box.addView(
            TextClock(activity).apply {
                format12Hour = time
                format24Hour = time
                textSize = CLOCK_SP[s.optInt("size").coerceIn(0, 2)]
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                includeFontPadding = false
                setTextColor(t.text)
            },
        )
        if (s.flag("date")) {
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
            box.addView(
                TextClock(activity).apply {
                    format12Hour = pattern
                    format24Hour = pattern
                    textSize = 18f
                    setTextColor(t.textDim)
                },
            )
        }
        if (s.flag("weather")) {
            val line = TextView(activity).apply {
                textSize = 18f
                setTextColor(t.textDim)
                visibility = View.GONE
            }
            box.addView(line)
            io.execute {
                val now = try {
                    Weather(activity.applicationContext).now()
                } catch (_: Exception) {
                    null
                }
                activity.runOnUiThread {
                    if (now == null || activity.isDestroyed) return@runOnUiThread
                    line.text = listOf("${now.symbol}  ${now.tempC}°", activity.getString(now.label), now.city)
                        .filter { it.isNotBlank() }.joinToString("  ·  ")
                    line.visibility = View.VISIBLE
                }
            }
        }
        return box.withGravity(gravity)
    }

    /** Search pill: compact or full width, left / center / right. */
    fun search(
        activity: Activity,
        s: Section,
        t: Template,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
        /** Width for "full" on the free desktop (the grid's width); null = fill the row. */
        fullWidthPx: Int? = null,
    ): View {
        val gravity = GRAVITY[s.optInt("align").coerceIn(0, 2)]
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            this.gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            val p = Styles.dp(activity, 20)
            setPadding(p, 0, p, 0)
            // Glass under the template's pill, so it stays visible over photo wallpapers.
            background = android.graphics.drawable.LayerDrawable(
                arrayOf(
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = Styles.dp(activity, 28).toFloat()
                        setColor(0x33FFFFFF)
                    },
                    Styles.focusable(activity, t, cornerDp = 28, strokeDp = 2),
                ),
            )
            setOnClickListener { onClick() }
            setOnLongClickListener { onLongClick(); true }
            addView(
                ImageView(activity).apply {
                    setImageResource(R.drawable.ic_search)
                    setColorFilter(t.textDim)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(Styles.dp(activity, 24), Styles.dp(activity, 24)),
            )
            addView(
                TextView(activity).apply {
                    setText(R.string.search_hint)
                    textSize = 18f
                    maxLines = 1
                    setTextColor(t.textDim)
                    setPadding(Styles.dp(activity, 14), 0, 0, 0)
                },
            )
        }
        val full = s.flag("width")
        val wrap = LinearLayout(activity).apply {
            this.gravity = gravity
            setPadding(0, Styles.dp(activity, 12), Styles.dp(activity, 16), Styles.dp(activity, 4))
        }
        wrap.addView(
            bar,
            LinearLayout.LayoutParams(
                if (full) fullWidthPx ?: ViewGroup.LayoutParams.MATCH_PARENT else Styles.dp(activity, 420),
                Styles.dp(activity, 52),
            ),
        )
        return wrap
    }

    private fun LinearLayout.withGravity(g: Int): View = LinearLayout(context).also { outer ->
        outer.gravity = g
        outer.setPadding(0, 0, Styles.dp(context, 16), 0)
        outer.addView(this)
    }
}
