package dev.swifthome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.edit
import dev.swifthome.launcher.cleanup.LocalAdb
import java.util.concurrent.Executors

/**
 * First-run help for Google TV / Android TV: their stock home ignores the
 * "default launcher" choice, so the remote's Home key only reaches SwiftHome
 * through [HomeService] (an accessibility service the user must switch on).
 *
 * Offers to switch it on by itself (with the TV's network debugging, the same
 * way "Clean up TV" works) or opens the Accessibility settings.
 */
object HomeSetup {

    private const val PREFS = "swifthome"
    private const val KEY_SNOOZED = "home_setup_snoozed"

    /** Asked at most once per app start. */
    private var askedThisRun = false

    fun isEnabled(context: Context): Boolean {
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return list?.split(':')?.any { it.startsWith(context.packageName + "/") } == true
    }

    /** True on TVs whose stock home would otherwise take the Home key back. */
    private fun hasStockHome(context: Context) = HomeService.STOCK_LAUNCHERS.any { pkg ->
        try {
            context.packageManager.getApplicationInfo(pkg, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun maybeAsk(activity: Activity) {
        if (askedThisRun) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SNOOZED, false) || isEnabled(activity) || !hasStockHome(activity)) return
        askedThisRun = true
        AlertDialog.Builder(activity)
            .setTitle(R.string.home_setup_title)
            .setMessage(R.string.home_setup_message)
            .setPositiveButton(R.string.home_setup_auto) { _, _ -> enableAutomatically(activity) }
            .setNeutralButton(R.string.home_setup_manual) { _, _ -> openAccessibility(activity) }
            .setNegativeButton(R.string.home_setup_never) { _, _ -> prefs.edit { putBoolean(KEY_SNOOZED, true) } }
            .show()
    }

    /** Adds HomeService to the enabled services, keeping any the user already had. */
    private fun enableAutomatically(activity: Activity) {
        val ours = activity.packageName + "/" + HomeService::class.java.name
        val current = Settings.Secure.getString(activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').filter { it.isNotBlank() && !it.startsWith(activity.packageName + "/") }
        val value = (current + ours).joinToString(":")
        Toast.makeText(activity, R.string.cleanup_working, Toast.LENGTH_SHORT).show()
        val io = Executors.newSingleThreadExecutor()
        io.execute {
            val ok = try {
                LocalAdb(activity).shell(
                    "settings put secure enabled_accessibility_services '$value'; settings put secure accessibility_enabled 1",
                )
                true
            } catch (_: Exception) {
                false
            }
            activity.runOnUiThread {
                if (activity.isDestroyed) return@runOnUiThread
                if (ok && isEnabled(activity)) {
                    Toast.makeText(activity, R.string.home_setup_done, Toast.LENGTH_LONG).show()
                } else {
                    // No network debugging: the user switches it on by hand.
                    Toast.makeText(activity, R.string.home_setup_failed, Toast.LENGTH_LONG).show()
                    openAccessibility(activity)
                }
            }
            io.shutdown()
        }
    }

    private fun openAccessibility(activity: Activity) {
        try {
            activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }
}
