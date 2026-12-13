package dev.swifthome.launcher.cleanup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.TemplateStore
import java.util.concurrent.Executors

/**
 * "Clean up TV": lists preinstalled extras ([BloatCatalog]) that are present on
 * this TV and lets the user disable or restore each one.
 *
 * With the TV's network debugging on, SwiftHome does it itself through
 * [LocalAdb] (one-time "Allow" prompt). Without it, each row opens the system
 * "App info" page so the user can press Disable there.
 */
class CleanupActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var adbReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = TemplateStore(this).current
        val pad = Styles.dp(this, 48)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, Styles.dp(this@CleanupActivity, 36), pad, pad)
        }
        column.addView(
            TextView(this).apply {
                setText(R.string.cleanup_title)
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(t.text)
            },
        )
        column.addView(
            TextView(this).apply {
                setText(R.string.cleanup_subtitle)
                textSize = 16f
                setTextColor(t.textDim)
                setPadding(0, Styles.dp(this@CleanupActivity, 6), 0, Styles.dp(this@CleanupActivity, 14))
            },
        )
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(t.text)
            setPadding(Styles.dp(this@CleanupActivity, 16), Styles.dp(this@CleanupActivity, 12), Styles.dp(this@CleanupActivity, 16), Styles.dp(this@CleanupActivity, 12))
            background = GradientDrawable().apply {
                cornerRadius = Styles.dp(this@CleanupActivity, 12).toFloat()
                setColor(0x1FFFFFFF)
            }
            setText(R.string.cleanup_connecting)
        }
        column.addView(status)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Styles.dp(this@CleanupActivity, 16), 0, 0)
        }
        column.addView(list)

        setContentView(
            ScrollView(this).apply {
                background = Styles.background(t)
                isFillViewport = true
                addView(column)
            },
        )
        connect()
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    // What applies to this TV (verified + community list), loaded once off the main thread.
    private var catalog: List<Bloat> = emptyList()
    private var loaded = false

    /** Loads the catalog, then checks (once) whether SwiftHome can use the TV's network debugging. */
    private fun connect() {
        io.execute {
            val found = BloatCatalog.forThisTv(this)
            ui.post {
                catalog = found
                loaded = true
                render()
            }
            val ok = try {
                LocalAdb(this).shell("echo ok").trim() == "ok"
            } catch (_: Exception) {
                false
            }
            ui.post {
                adbReady = ok
                status.setText(if (ok) R.string.cleanup_ready else R.string.cleanup_manual)
                render()
            }
        }
    }

    private fun installed(): List<Pair<Bloat, ApplicationInfo>> = catalog.mapNotNull { b ->
        try {
            @Suppress("DEPRECATION")
            b to packageManager.getApplicationInfo(b.pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun render() {
        val t = TemplateStore(this).current
        val focusedPkg = (currentFocus?.tag as? String)
        list.removeAllViews()
        val apps = installed()
        if (apps.isEmpty()) {
            if (catalog.isEmpty() && !loaded) return
            list.addView(
                TextView(this).apply {
                    setText(R.string.cleanup_nothing)
                    setTextColor(t.textDim)
                    textSize = 16f
                },
            )
            return
        }
        apps.forEach { (bloat, info) ->
            val enabled = info.enabled
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                tag = bloat.pkg
                val p = Styles.dp(this@CleanupActivity, 14)
                setPadding(p, p, p, p)
                background = StateListDrawable().apply {
                    fun pill(c: Int) = GradientDrawable().apply {
                        cornerRadius = Styles.dp(this@CleanupActivity, 14).toFloat()
                        setColor(c)
                    }
                    addState(intArrayOf(android.R.attr.state_focused), pill(0x33FFFFFF))
                    addState(intArrayOf(), pill(0x0FFFFFFF))
                }
                setOnClickListener { toggle(bloat, enabled) }
            }
            row.addView(
                ImageView(this).apply {
                    setImageDrawable(info.loadIcon(packageManager))
                    alpha = if (enabled) 1f else 0.4f
                },
                LinearLayout.LayoutParams(Styles.dp(this, 40), Styles.dp(this, 40)),
            )
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Styles.dp(this@CleanupActivity, 16), 0, Styles.dp(this@CleanupActivity, 16), 0)
                addView(
                    TextView(this@CleanupActivity).apply {
                        text = info.loadLabel(packageManager)
                        textSize = 17f
                        setTextColor(t.text)
                    },
                )
                addView(
                    TextView(this@CleanupActivity).apply {
                        if (bloat.whyRes != 0) setText(bloat.whyRes) else text = bloat.whyText
                        maxLines = 2
                        textSize = 13f
                        setTextColor(t.textDim)
                    },
                )
            }
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(
                TextView(this).apply {
                    setText(
                        when {
                            !enabled -> R.string.cleanup_restore
                            adbReady -> R.string.cleanup_disable
                            else -> R.string.cleanup_open_settings
                        },
                    )
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (enabled) 0xFFFF8A80.toInt() else 0xFF7CE0A8.toInt())
                },
            )
            list.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = Styles.dp(this@CleanupActivity, 8) },
            )
            if (bloat.pkg == focusedPkg) row.requestFocus()
        }
    }

    private fun toggle(bloat: Bloat, enabled: Boolean) {
        if (!adbReady) {
            openAppInfo(bloat.pkg)
            return
        }
        val cmd = if (enabled) "pm disable-user --user 0 ${bloat.pkg}" else "pm enable ${bloat.pkg}"
        status.setText(R.string.cleanup_working)
        io.execute {
            val ok = try {
                LocalAdb(this).shell(cmd)
                true
            } catch (_: Exception) {
                false
            }
            ui.post {
                status.setText(if (ok) R.string.cleanup_ready else R.string.cleanup_failed)
                render()
            }
        }
    }

    private fun openAppInfo(pkg: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        } catch (_: ActivityNotFoundException) {
            status.setText(R.string.cleanup_failed)
        }
    }
}
