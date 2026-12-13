package dev.swifthome.launcher.perf

import android.app.Activity
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.TemplateStore
import dev.swifthome.launcher.cleanup.BloatCatalog
import dev.swifthome.launcher.cleanup.CleanupActivity
import dev.swifthome.launcher.cleanup.LocalAdb
import java.util.concurrent.Executors

/**
 * "Performance check": reads the TV's settings and resources and marks each
 * one good / improvable, with a one-press fix where Android allows it.
 *
 * Fixes are plain `settings put` commands run through [LocalAdb] (the TV's own
 * network debugging, the same one "Clean up TV" uses), so they work on any
 * Android / Google TV and can be undone from the TV's settings.
 */
class PerformanceActivity : Activity() {

    private enum class State { GOOD, WARN, INFO, UNKNOWN }

    /** One line of the report. [fix] is a shell command; [open] a screen to go to instead. */
    private class Check(
        val id: String,
        val title: String,
        val state: State,
        val detail: String,
        val fix: String? = null,
        val open: (() -> Unit)? = null,
    )

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val t by lazy { TemplateStore(this).current }
    private lateinit var summary: TextView
    private lateinit var list: LinearLayout
    private var adbReady = false
    private var checks: List<Check> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Styles.dp(this, 48)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, Styles.dp(this@PerformanceActivity, 36), pad, pad)
        }
        column.addView(
            TextView(this).apply {
                setText(R.string.perf_title)
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(t.text)
            },
        )
        column.addView(
            TextView(this).apply {
                setText(R.string.perf_subtitle)
                textSize = 16f
                setTextColor(t.textDim)
                setPadding(0, dp(6), 0, dp(14))
            },
        )
        summary = TextView(this).apply {
            textSize = 16f
            setTextColor(t.text)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0x1FFFFFFF)
            }
            setText(R.string.perf_checking)
        }
        column.addView(summary)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
        }
        column.addView(list)
        setContentView(
            ScrollView(this).apply {
                background = Styles.background(t)
                isFillViewport = true
                addView(column)
            },
        )
    }

    override fun onResume() {
        super.onResume()
        refresh() // values may have changed in the TV's settings meanwhile
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun dp(v: Int) = Styles.dp(this, v)

    // --- Collecting -------------------------------------------------------------

    private fun refresh() {
        io.execute {
            val ok = try {
                LocalAdb(this).shell("echo ok").trim() == "ok"
            } catch (_: Exception) {
                false
            }
            val result = collect(ok)
            ui.post {
                if (isDestroyed) return@post
                adbReady = ok
                checks = result
                render()
            }
        }
    }

    /** Reads the hidden settings in one shell call (null when debugging is off). */
    private fun readSettings(adb: Boolean): Map<String, String>? {
        if (!adb) return null
        return try {
            val out = LocalAdb(this).shell(SETTINGS.joinToString("; ") { (ns, key) -> "settings get $ns $key" })
            val lines = out.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < SETTINGS.size) null else SETTINGS.map { it.second }.zip(lines).toMap()
        } catch (_: Exception) {
            null
        }
    }

    private fun collect(adb: Boolean): List<Check> {
        val s = readSettings(adb)
        val out = ArrayList<Check>()
        out += animations(s)
        out += scanning(s, "wifi_scan_always_enabled", R.string.perf_wifi_scan, R.string.perf_wifi_scan_desc)
        out += scanning(s, "ble_scan_always_enabled", R.string.perf_ble_scan, R.string.perf_ble_scan_desc)
        out += keepActivities(s)
        out += screensaver(s)
        out += bloat()
        out += memory()
        out += storage()
        out += network()
        out += Check("motion", getString(R.string.perf_motion), State.INFO, getString(R.string.perf_motion_desc), open = ::openSettings)
        out += Check("updates", getString(R.string.perf_updates), State.INFO, getString(R.string.perf_updates_desc), open = ::openPlayStore)
        out += Check("usage", getString(R.string.perf_usage), State.INFO, getString(R.string.perf_usage_desc), open = ::openSettings)
        return out
    }

    private fun animations(s: Map<String, String>?): Check {
        val keys = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
        val scales = keys.map { k ->
            s?.get(k)?.toFloatOrNull()
                ?: if (s != null) 1f else Settings.Global.getFloat(contentResolver, k, 1f) // public, always readable
        }
        val max = scales.max()
        val fix = keys.joinToString("; ") { "settings put global $it 0.5" }
        return Check(
            "anim",
            getString(R.string.perf_anim),
            if (max <= 0.5f) State.GOOD else State.WARN,
            getString(R.string.perf_anim_desc, scaleText(max)),
            fix = fix,
        )
    }

    private fun scaleText(v: Float) = if (v == v.toInt().toFloat()) "${v.toInt()}x" else "${v}x"

    /** "Always allow scanning": Wi-Fi/Bluetooth radios searching in the background. */
    private fun scanning(s: Map<String, String>?, key: String, title: Int, desc: Int): Check {
        val v = s?.get(key)
        val state = when (v) {
            null -> State.UNKNOWN
            "1" -> State.WARN
            else -> State.GOOD // "0" or "null" (never turned on)
        }
        return Check(key, getString(title), state, getString(desc), fix = "settings put global $key 0")
    }

    /** Developer option "Don't keep activities": makes every app restart from scratch. */
    private fun keepActivities(s: Map<String, String>?): Check {
        val v = s?.get("always_finish_activities")
        val state = when (v) {
            null -> State.UNKNOWN
            "1" -> State.WARN
            else -> State.GOOD
        }
        return Check(
            "finish",
            getString(R.string.perf_finish),
            state,
            getString(R.string.perf_finish_desc),
            fix = "settings put global always_finish_activities 0",
        )
    }

    private fun screensaver(s: Map<String, String>?): Check {
        val ours = "$packageName/.ambient.AmbientDream"
        val current = s?.get("screensaver_components")
        val state = when {
            current == null -> State.UNKNOWN
            current.contains(packageName) -> State.GOOD
            // Google's ambient mode keeps Play services busy fetching photos and ads.
            current.contains("dreamx") || current.contains("backdrop", ignoreCase = true) -> State.WARN
            else -> State.INFO
        }
        return Check(
            "dream",
            getString(R.string.perf_dream),
            state,
            getString(if (state == State.GOOD) R.string.perf_dream_ok else R.string.perf_dream_desc),
            fix = "settings put secure screensaver_components $ours; settings put secure screensaver_enabled 1",
        )
    }

    private fun bloat(): Check {
        val pm = packageManager
        val active = BloatCatalog.forThisTv(this).count { b ->
            try {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(b.pkg, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
        return Check(
            "bloat",
            getString(R.string.perf_bloat),
            if (active == 0) State.GOOD else State.WARN,
            if (active == 0) getString(R.string.perf_bloat_ok) else resources.getQuantityString(R.plurals.perf_bloat_desc, active, active),
            open = { startActivity(Intent(this, CleanupActivity::class.java)) },
        )
    }

    private fun memory(): Check {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val ownMb = Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss / 1024
        val freeShare = mi.availMem.toDouble() / mi.totalMem
        val state = when {
            mi.lowMemory || freeShare < 0.15 -> State.WARN
            else -> State.GOOD
        }
        return Check(
            "ram",
            getString(R.string.perf_ram),
            state,
            getString(
                R.string.perf_ram_desc,
                Formatter.formatShortFileSize(this, mi.availMem),
                Formatter.formatShortFileSize(this, mi.totalMem),
                ownMb,
            ),
        )
    }

    private fun storage(): Check {
        val st = StatFs(Environment.getDataDirectory().path)
        val free = st.availableBytes
        val total = st.totalBytes
        // Flash storage slows down a lot when nearly full.
        val low = free < 1_500L * 1024 * 1024 || free.toDouble() / total < 0.15
        return Check(
            "storage",
            getString(R.string.perf_storage),
            if (low) State.WARN else State.GOOD,
            getString(
                if (low) R.string.perf_storage_low else R.string.perf_storage_desc,
                Formatter.formatShortFileSize(this, free),
                Formatter.formatShortFileSize(this, total),
            ),
            open = if (low) ({ openIntent(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }) else null,
        )
    }

    private fun network(): Check {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities)
            ?: return Check("net", getString(R.string.perf_net), State.WARN, getString(R.string.perf_net_none))
        val mbps = caps.linkDownstreamBandwidthKbps / 1000
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            return Check("net", getString(R.string.perf_net), State.GOOD, getString(R.string.perf_net_cable))
        }
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Check("net", getString(R.string.perf_net), State.INFO, getString(R.string.perf_net_other, mbps))
        }
        val rssi = caps.signalStrength // dBm for Wi-Fi
        val freq = (caps.transportInfo as? WifiInfo)?.frequency ?: 0
        val band = if (freq in 2400..2500) "2.4 GHz" else if (freq > 4900) "5 GHz" else ""
        val quality = when {
            rssi == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED -> R.string.signal_unknown
            rssi >= -60 -> R.string.signal_good
            rssi >= -70 -> R.string.signal_ok
            else -> R.string.signal_weak
        }
        val weak = quality == R.string.signal_weak
        val slowBand = band == "2.4 GHz"
        val detail = buildString {
            append(getString(R.string.perf_net_wifi, getString(quality), band, mbps))
            if (weak) append(' ').append(getString(R.string.perf_net_weak_tip))
            if (slowBand) append(' ').append(getString(R.string.perf_net_band_tip))
        }
        return Check(
            "net",
            getString(R.string.perf_net),
            if (weak || slowBand) State.WARN else State.GOOD,
            detail,
            open = if (weak || slowBand) ({ openIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) }) else null,
        )
    }

    // --- Fixing -------------------------------------------------------------------

    private fun runFix(commands: List<String>) {
        if (!adbReady) {
            Toast.makeText(this, R.string.cleanup_manual, Toast.LENGTH_LONG).show()
            return
        }
        summary.setText(R.string.cleanup_working)
        io.execute {
            val ok = try {
                LocalAdb(this).shell(commands.joinToString("; "))
                true
            } catch (_: Exception) {
                false
            }
            ui.post {
                if (isDestroyed) return@post
                if (!ok) Toast.makeText(this, R.string.cleanup_failed, Toast.LENGTH_LONG).show()
                refresh()
            }
        }
    }

    private fun openIntent(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() = openIntent(Intent(Settings.ACTION_SETTINGS))

    private fun openPlayStore() {
        val store = packageManager.getLeanbackLaunchIntentForPackage("com.android.vending")
            ?: packageManager.getLaunchIntentForPackage("com.android.vending")
        if (store != null) openIntent(store) else openSettings()
    }

    // --- Drawing --------------------------------------------------------------------

    private fun render() {
        val focusedId = currentFocus?.tag
        list.removeAllViews()
        val scored = checks.filter { it.state == State.GOOD || it.state == State.WARN }
        val good = scored.count { it.state == State.GOOD }
        val fixable = checks.filter { it.state == State.WARN && it.fix != null }
        summary.text = buildString {
            append(getString(R.string.perf_score, good, scored.size))
            if (!adbReady) append("\n").append(getString(R.string.perf_need_adb))
        }

        if (fixable.isNotEmpty() && adbReady) {
            addRow("fix_all", getString(R.string.perf_fix_all, fixable.size), null, State.WARN, getString(R.string.perf_fix)) {
                runFix(fixable.mapNotNull { it.fix })
            }
        }
        for (c in checks) {
            val action = when {
                c.state == State.WARN && c.fix != null -> getString(if (adbReady) R.string.perf_fix else R.string.perf_manual)
                c.state == State.UNKNOWN -> getString(R.string.perf_unknown)
                c.open != null && c.state != State.GOOD -> getString(R.string.perf_open)
                c.open != null && c.id == "bloat" -> getString(R.string.perf_open)
                else -> null
            }
            addRow(c.id, c.title, c.detail, c.state, action) {
                when {
                    c.state == State.WARN && c.fix != null && adbReady -> runFix(listOf(c.fix))
                    c.open != null -> c.open.invoke()
                    c.fix != null && !adbReady -> Toast.makeText(this, R.string.cleanup_manual, Toast.LENGTH_LONG).show()
                }
            }
        }
        val again = focusedId?.let { list.findViewWithTag<View>(it) }
        (again ?: list.getChildAt(0))?.requestFocus()
    }

    private fun addRow(id: String, title: String, detail: String?, state: State, action: String?, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            tag = id
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = StateListDrawable().apply {
                fun pill(c: Int) = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(c)
                }
                addState(intArrayOf(android.R.attr.state_focused), pill(0x33FFFFFF))
                addState(intArrayOf(), pill(0x0FFFFFFF))
            }
            setOnClickListener { onClick() }
        }
        // Status dot: green good, amber improvable, blue tip, grey unknown.
        row.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(
                        when (state) {
                            State.GOOD -> 0xFF4ADE80.toInt()
                            State.WARN -> 0xFFFBBF24.toInt()
                            State.INFO -> 0xFF60A5FA.toInt()
                            State.UNKNOWN -> 0xFF6B7280.toInt()
                        },
                    )
                }
            },
            LinearLayout.LayoutParams(dp(12), dp(12)),
        )
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(
                TextView(this@PerformanceActivity).apply {
                    text = title
                    textSize = 17f
                    setTextColor(t.text)
                },
            )
            if (detail != null) {
                addView(
                    TextView(this@PerformanceActivity).apply {
                        text = detail
                        textSize = 13f
                        maxLines = 3
                        setTextColor(t.textDim)
                    },
                )
            }
        }
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            row.addView(
                TextView(this).apply {
                    text = action
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (state == State.WARN) 0xFFFBBF24.toInt() else t.textDim)
                },
            )
        }
        list.addView(
            row,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(8) },
        )
    }

    private companion object {
        /** Settings read through the TV's debugging, in this order (namespace to key). */
        val SETTINGS = listOf(
            "global" to "window_animation_scale",
            "global" to "transition_animation_scale",
            "global" to "animator_duration_scale",
            "global" to "wifi_scan_always_enabled",
            "global" to "ble_scan_always_enabled",
            "global" to "always_finish_activities",
            "secure" to "screensaver_components",
        )
    }
}
