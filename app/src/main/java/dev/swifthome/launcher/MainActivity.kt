package dev.swifthome.launcher

import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        adapter = AppAdapter(::launch)
        findViewById<RecyclerView>(R.id.app_row).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
            setHasFixedSize(true)
            adapter = this@MainActivity.adapter
        }

        findViewById<View>(R.id.search_bar).setOnClickListener { openSearch() }
    }

    override fun onResume() {
        super.onResume()
        refreshApps()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Home screen ignores Back")
    override fun onBackPressed() {
        // A launcher is the bottom of the stack: nothing to go back to.
    }

    private fun refreshApps() {
        io.execute {
            val apps = AppRepository(applicationContext).loadApps()
            runOnUiThread { if (!isDestroyed) adapter.submit(apps) }
        }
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
