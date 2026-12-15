package dev.swifthome.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

/**
 * Makes SwiftHome the real home screen on Google TV, which ignores the
 * "default home app" setting:
 *  - the remote's HOME key opens SwiftHome instead of the stock launcher;
 *  - whenever the stock launcher shows up (boot, waking from standby, leaving
 *    an app) SwiftHome is brought back on top of it.
 *
 * A bound accessibility service is also one of the few things Android allows
 * to start an activity from the background, which is what makes this work.
 * It reads no screen content: it only looks at which package came to the front.
 */
class HomeService : AccessibilityService() {

    private var lastLaunch = 0L

    // Waking from standby resumes whatever app was open; greet with SwiftHome instead.
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lastLaunch = 0L
            openHome(fromBoot = true)
        }
    }
    private var receiverRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        ContextCompat.registerReceiver(
            this,
            screenOn,
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        // Warm up the floating panel so holding LEFT opens it instantly and smoothly.
        overlay = PanelOverlay(this).also { it.preload() }
        // Connected at boot: show SwiftHome (with its ambient intro) right away.
        openHome(fromBoot = true)
    }

    override fun onDestroy() {
        if (receiverRegistered) unregisterReceiver(screenOn)
        receiverRegistered = false
        ui.removeCallbacks(openPanelAfterHold)
        overlay?.release()
        overlay = null
        super.onDestroy()
    }

    // Holding LEFT for a few seconds opens the side panel over any app.
    private val ui = Handler(Looper.getMainLooper())
    private var overlay: PanelOverlay? = null
    private var leftHeld = false
    private var swallowLeft = false
    private val openPanelAfterHold = Runnable {
        if (!leftHeld) return@Runnable
        swallowLeft = true // the rest of this press belongs to the panel, not the app
        (overlay ?: PanelOverlay(this).also { overlay = it }).show()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_HOME -> {
            if (event.action == KeyEvent.ACTION_UP) {
                overlay?.hide()
                openHome(fromBoot = false)
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> onLeft(event)
        else -> false
    }

    /**
     * Normal LEFT presses go straight to the app. A press held for [HOLD_MS]
     * (remotes may or may not auto-repeat, so a timer decides) opens the panel.
     */
    private fun onLeft(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                leftHeld = true
                swallowLeft = false
                ui.removeCallbacks(openPanelAfterHold)
                if (overlay?.isShowing != true) ui.postDelayed(openPanelAfterHold, HOLD_MS)
            }
            KeyEvent.ACTION_UP -> {
                leftHeld = false
                ui.removeCallbacks(openPanelAfterHold)
                if (swallowLeft) {
                    swallowLeft = false
                    return true
                }
            }
        }
        return swallowLeft
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName?.toString() !in STOCK_LAUNCHERS) return
        // Google TV hosts the account/profile pickers (used by our YouTube
        // sign-in) inside launcherx: those are not its home screen, leave them.
        val cls = event.className?.toString().orEmpty().lowercase()
        if (NOT_HOME.any { it in cls }) return
        openHome(fromBoot = false)
    }

    override fun onInterrupt() = Unit

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Running apps (the video being watched) come first on a 2 GB TV.
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_RUNNING_LOW) overlay?.trim()
    }

    private fun openHome(fromBoot: Boolean) {
        // The stock launcher can fire several window events in a row.
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunch < DEBOUNCE_MS) return
        lastLaunch = now
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_AMBIENT, fromBoot)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Nothing sensible to do; the stock launcher stays.
        }
    }

    internal companion object {
        const val DEBOUNCE_MS = 800L
        const val HOLD_MS = 2_000L
        val STOCK_LAUNCHERS = setOf(
            "com.google.android.apps.tv.launcherx", // Google TV
            "com.google.android.tvlauncher", // Android TV
            "com.google.android.leanbacklauncher", // older Android TV
        )
        val NOT_HOME = listOf(".profile.", "account", "auth", "consent", "signin")
    }
}
