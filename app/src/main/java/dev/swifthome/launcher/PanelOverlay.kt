package dev.swifthome.launcher

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.swifthome.launcher.cleanup.CleanupActivity
import dev.swifthome.launcher.perf.PerformanceActivity
import java.util.concurrent.Executors

/**
 * The side panel floating over whatever app is on screen (Netflix, a game...),
 * opened by [HomeService] when LEFT is held for a few seconds.
 *
 * Drawn as an accessibility overlay window, so no extra permission is needed.
 * It reuses [SidePanel]; RIGHT or BACK close it and the app keeps playing.
 */
class PanelOverlay(private val context: Context) {

    private val wm = context.getSystemService(WindowManager::class.java)
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var root: FrameLayout? = null
    private var panel: SidePanel? = null

    val isShowing: Boolean get() = root != null

    // App list loaded ahead of time, so the panel is built once, before it slides in.
    @Volatile private var apps: List<AppEntry> = emptyList()

    /** Refreshes the cached app list in the background (cheap to call often). */
    fun preload() {
        io.execute { apps = AppRepository(context).loadApps() }
    }

    /**
     * The TV is short on RAM (we sit in the background while a video plays):
     * drop the preloaded banners. The next [show] loads them again.
     */
    fun trim() {
        if (root == null) apps = emptyList()
    }

    fun show() {
        if (root != null) return
        val t = TemplateStore(context).current

        // No elevation: a shadow re-rendered on every animation frame costs a lot on TV GPUs.
        val panelView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Styles.dp(context, 12)
            setPadding(pad, pad, pad, pad)
        }
        val frame = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val closeKey = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                if (closeKey) {
                    if (event.action == KeyEvent.ACTION_UP && panel?.handleBack() != true) hide()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            val m = Styles.dp(context, 20)
            setPadding(m, m, m, m)
            addView(
                panelView,
                FrameLayout.LayoutParams(Styles.dp(context, PANEL_WIDTH_DP), FrameLayout.LayoutParams.MATCH_PARENT),
            )
        }

        val sp = SidePanel(panelView, actions)
        panel = sp
        root = frame
        // Only as wide as the panel and no full-screen dim: over a playing video a
        // translucent full-screen window forces the TV to blend every pixel, every frame.
        wm.addView(
            frame,
            WindowManager.LayoutParams(
                Styles.dp(context, PANEL_WIDTH_DP + 40),
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.START or Gravity.TOP },
        )
        sp.bind(t, apps)
        sp.open()
        if (apps.isEmpty()) {
            // First use before the preload finished: fill in once it arrives.
            io.execute {
                val loaded = AppRepository(context).loadApps()
                apps = loaded
                ui.post {
                    if (panel !== sp) return@post
                    sp.bind(t, loaded)
                    sp.focusCurrent()
                }
            }
        }
    }

    fun hide() {
        val frame = root ?: return
        panel?.close()
        root = null
        panel = null
        // Remove once the panel has slid out.
        ui.postDelayed({
            try {
                wm.removeView(frame)
            } catch (_: IllegalArgumentException) {
                // Already gone.
            }
        }, ANIM_MS + 40)
        preload() // keep the list fresh for next time (new installs etc.)
    }

    fun release() {
        hide()
        io.shutdownNow()
    }

    private fun start(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // Nothing to open.
        } catch (_: SecurityException) {
            // Not allowed on this device.
        }
    }

    private val actions = object : SidePanel.Actions {
        override fun onSearch() {
            hide()
            start(Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH))
        }

        override fun onHome() {
            hide()
            start(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }

        override fun onStyle() {
            hide()
            start(Intent(context, TemplatePickerActivity::class.java))
        }

        override fun onCleanup() {
            hide()
            start(Intent(context, CleanupActivity::class.java))
        }

        override fun onTmdb() {
            hide()
            start(Intent(context, TmdbKeyActivity::class.java))
        }

        override fun onPerformance() {
            hide()
            start(Intent(context, PerformanceActivity::class.java))
        }

        override fun onYouTube() {
            hide()
            start(Intent(context, YouTubeLoginActivity::class.java))
        }

        override fun onTvSettings() {
            hide()
            start(Intent(Settings.ACTION_SETTINGS))
        }

        override fun onLaunch(entry: AppEntry) {
            hide()
            start(
                Intent(Intent.ACTION_MAIN)
                    .setComponent(entry.component)
                    .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
        }
    }

    private companion object {
        const val PANEL_WIDTH_DP = 260
        const val ANIM_MS = 180L
    }
}
