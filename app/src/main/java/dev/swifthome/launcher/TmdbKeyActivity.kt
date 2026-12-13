package dev.swifthome.launcher

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import dev.swifthome.launcher.ambient.Picks
import java.util.concurrent.Executors

/**
 * Lets each person enter their own free TMDB key for the recommendations.
 * The key is saved only in this app's private storage on the TV: it is never
 * part of SwiftHome's code or APK, and is only sent to TMDB itself.
 */
class TmdbKeyActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = TemplateStore(this).current
        val prefs = getSharedPreferences("ambient", Context.MODE_PRIVATE)
        val pad = Styles.dp(this, 48)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, Styles.dp(this@TmdbKeyActivity, 40), pad, pad)
            background = Styles.background(t)
        }
        column.addView(
            TextView(this).apply {
                setText(R.string.tmdb_title)
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(t.text)
            },
        )
        column.addView(
            TextView(this).apply {
                setText(R.string.tmdb_steps)
                textSize = 16f
                setLineSpacing(0f, 1.2f)
                setTextColor(t.textDim)
                setPadding(0, Styles.dp(this@TmdbKeyActivity, 10), 0, Styles.dp(this@TmdbKeyActivity, 20))
            },
        )
        val input = EditText(this).apply {
            setText(prefs.getString("tmdb_key", "").orEmpty())
            setHint(R.string.tmdb_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(t.text)
            setHintTextColor(t.textDim)
            textSize = 18f
            val p = Styles.dp(this@TmdbKeyActivity, 14)
            setPadding(p, p, p, p)
            background = Styles.focusable(this@TmdbKeyActivity, t, cornerDp = 12, strokeDp = 2)
        }
        column.addView(input)
        val status = TextView(this).apply {
            textSize = 15f
            setTextColor(t.text)
            setPadding(0, Styles.dp(this@TmdbKeyActivity, 14), 0, Styles.dp(this@TmdbKeyActivity, 14))
        }
        val save = Button(this).apply {
            setText(R.string.tmdb_save)
            isAllCaps = false
            textSize = 17f
            setTextColor(0xFF111114.toInt())
            background = GradientDrawable().apply {
                cornerRadius = Styles.dp(this@TmdbKeyActivity, 24).toFloat()
                setColor(0xFFF4F4F6.toInt())
            }
            setOnClickListener {
                val key = input.text.toString().trim()
                prefs.edit { putString("tmdb_key", key) }
                if (key.isEmpty()) {
                    finish()
                    return@setOnClickListener
                }
                status.setText(R.string.tmdb_testing)
                io.execute {
                    // A real request tells a typo from a working key.
                    val ok = try {
                        Picks(applicationContext).load(max = 1) // throws on HTTP 401 (wrong key)
                        true
                    } catch (_: Exception) {
                        false
                    }
                    runOnUiThread {
                        if (isDestroyed) return@runOnUiThread
                        if (ok) {
                            Toast.makeText(this@TmdbKeyActivity, R.string.tmdb_ok, Toast.LENGTH_LONG).show()
                            finish()
                        } else {
                            status.setText(R.string.tmdb_bad)
                        }
                    }
                }
            }
        }
        column.addView(save, LinearLayout.LayoutParams(Styles.dp(this, 220), Styles.dp(this, 52)).apply {
            topMargin = Styles.dp(this@TmdbKeyActivity, 20)
        })
        column.addView(status)
        setContentView(column)
        input.requestFocus()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }
}
