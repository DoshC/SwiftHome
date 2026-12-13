package dev.swifthome.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher

/**
 * Lets the user choose one of the home screen [Template]s. Shown on first
 * launch, and later from the MENU key or a long-press on the search bar.
 */
class TemplatePickerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_template_picker)

        val store = TemplateStore(this)
        val current = store.current
        val list = findViewById<LinearLayout>(R.id.template_list)
        val inflater = LayoutInflater.from(this)
        var toFocus: View? = null

        for (t in Template.entries) {
            val card = inflater.inflate(R.layout.item_template, list, false)
            card.background = Styles.focusable(this, t, cornerDp = 18, strokeDp = 3)

            card.findViewById<View>(R.id.preview).background = Styles.background(t)
            card.findViewById<View>(R.id.preview_tile_1).background = Styles.focusable(this, t, cornerDp = 6, strokeDp = 1)
            card.findViewById<View>(R.id.preview_tile_2).background = Styles.focusable(this, t, cornerDp = 6, strokeDp = 1)
            card.findViewById<View>(R.id.preview_tile_3).background = Styles.focusable(this, t, cornerDp = 6, strokeDp = 1)
            card.findViewById<View>(R.id.preview_accent).setBackgroundColor(t.accent)

            card.findViewById<TextView>(R.id.template_title).apply {
                setText(t.title)
                setTextColor(t.text)
            }
            card.findViewById<TextView>(R.id.template_desc).apply {
                setText(t.description)
                setTextColor(t.textDim)
            }
            card.findViewById<TextView>(R.id.template_current).visibility =
                if (t == current && store.selected != null) View.VISIBLE else View.GONE

            card.setOnFocusChangeListener { v, hasFocus ->
                val scale = if (hasFocus) 1.06f else 1f
                v.animate().scaleX(scale).scaleY(scale).setDuration(120L).start()
                // Keep the focused card centered: the default "just make it visible"
                // scroll ignores the padding and the scale-up, clipping the last card.
                if (hasFocus) (list.parent as? HorizontalScrollView)?.let { sv ->
                    sv.post { sv.smoothScrollTo(v.left + v.width / 2 - sv.width / 2 + sv.paddingStart, 0) }
                }
            }
            card.setOnClickListener {
                store.select(t)
                finish()
            }
            list.addView(card)
            if (t == current) toFocus = card
        }
        toFocus?.requestFocus()
        handleBack()
    }

    // API 33+ uses OnBackInvokedCallback (registered in onCreate); KEYCODE_BACK is
    // only the fallback for older TVs, which have no back gesture.
    @SuppressLint("GestureBackNavigation")
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // API < 33: the remote's Back key arrives here.
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            close()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            ) { close() }
        }
    }

    /** Back keeps the current template; on first launch it confirms the default. */
    private fun close() {
        val store = TemplateStore(this)
        if (store.selected == null) store.select(Template.DEFAULT)
        finish()
    }
}
