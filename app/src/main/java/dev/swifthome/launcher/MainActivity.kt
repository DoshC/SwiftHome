package dev.swifthome.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedDispatcher
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

/**
 * SwiftHome home screen.
 *
 * Plain Activity + RecyclerView on purpose: no AppCompat, no Compose and no
 * Leanback library, to keep memory usage and startup time as low as possible.
 */
class MainActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var adapter: AppAdapter
    private lateinit var appRow: RecyclerView
    private lateinit var store: TemplateStore
    private var applied: Template? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = TemplateStore(this)

        adapter = AppAdapter(::launch)
        appRow = findViewById<RecyclerView>(R.id.app_row).apply {
            setHasFixedSize(true)
            adapter = this@MainActivity.adapter
        }

        findViewById<View>(R.id.search_bar).apply {
            setOnClickListener { openSearch() }
            setOnLongClickListener { openTemplatePicker(); true }
        }

        ignoreBack()
        if (store.selected == null) openTemplatePicker()
    }

    override fun onResume() {
        super.onResume()
        applyTemplate(store.current)
        refreshApps()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    // API 33+ uses OnBackInvokedCallback (registered in onCreate); KEYCODE_BACK is
    // only the fallback for older TVs, which have no back gesture.
    @SuppressLint("GestureBackNavigation")
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MENU -> {
                openTemplatePicker()
                return true
            }
            // A launcher is the bottom of the stack: Back does nothing (API < 33).
            KeyEvent.KEYCODE_BACK -> return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun ignoreBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            ) { /* Home screen: nothing to go back to. */ }
        }
    }

    private fun applyTemplate(t: Template) {
        if (t == applied) return
        applied = t

        findViewById<View>(R.id.root).background = Styles.background(t)
        findViewById<View>(R.id.search_bar).background = Styles.focusable(this, t, cornerDp = 28, strokeDp = 2)
        findViewById<ImageView>(R.id.search_icon).setColorFilter(t.textDim)
        findViewById<TextView>(R.id.search_hint).setTextColor(t.textDim)
        findViewById<TextView>(R.id.row_title).setTextColor(t.text)
        findViewById<TextView>(R.id.hint_templates).setTextColor(t.textDim)
        findViewById<TextClock>(R.id.clock).apply {
            setTextColor(t.text)
            textSize = t.clockSp
        }

        appRow.layoutManager = when (t.layout) {
            AppLayout.ROW -> LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
            AppLayout.GRID -> GridLayoutManager(this, gridColumns(t))
        }
        adapter.setTemplate(t)
    }

    /** Columns that fit the screen width for the template's tile size. */
    private fun gridColumns(t: Template): Int {
        val metrics = resources.displayMetrics
        val usable = metrics.widthPixels - Styles.dp(this, 96)
        val cell = Styles.dp(this, t.tileWidthDp + 20)
        return (usable / cell).coerceAtLeast(1)
    }

    private fun refreshApps() {
        io.execute {
            val apps = AppRepository(applicationContext).loadApps()
            runOnUiThread { if (!isDestroyed) adapter.submit(apps) }
        }
    }

    private fun openTemplatePicker() {
        startActivity(Intent(this, TemplatePickerActivity::class.java))
    }

    private fun launch(entry: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(entry.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSearch() {
        val intents = listOf(
            Intent(Intent.ACTION_ASSIST),
            Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH),
        )
        for (intent in intents) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next option.
            } catch (_: SecurityException) {
                // Try the next option.
            }
        }
        Toast.makeText(this, R.string.error_search, Toast.LENGTH_SHORT).show()
    }
}
