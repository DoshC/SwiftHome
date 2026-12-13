package dev.swifthome.launcher.cleanup

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.swifthome.launcher.R
import org.json.JSONObject

/**
 * A preinstalled app that is safe to disable (it can always be restored).
 * [whyRes] is a translated reason for entries verified by SwiftHome; [whyText]
 * is the (English) description from the community list.
 */
data class Bloat(val pkg: String, val whyRes: Int = 0, val whyText: String = "")

/**
 * What "Clean up TV" may offer on any brand of TV:
 *
 * 1. [VERIFIED]: entries tested on real TVs by SwiftHome (shown even if they
 *    have a home-screen icon, e.g. brand promo apps).
 * 2. The community-reviewed list of Universal Android Debloater (next gen,
 *    GPL-3.0), "Recommended" level only, bundled as assets/debloat.json
 *    (rebuilt with tools/build-debloat-list.mjs).
 *
 * TV safety rules on top of the community list: never offer apps with a TV
 * home-screen icon (Netflix, YouTube... are the user's choice), and never
 * touch the pieces a TV needs ([NEVER]).
 */
object BloatCatalog {

    private val VERIFIED: List<Bloat> = listOf(
        // TCL (verified on a TCL Google TV, Android 12)
        Bloat("com.tcl.messagebox", R.string.bloat_messages),
        Bloat("com.tcl.waterfall.overseas", R.string.bloat_promos),
        Bloat("com.tcl.channelplus", R.string.bloat_channels),
        Bloat("com.tcl.usercenter", R.string.bloat_account),
        Bloat("com.tcl.logkit", R.string.bloat_logs),
        Bloat("com.tcl.exhibit", R.string.bloat_demo),
        Bloat("com.tcl.esticker", R.string.bloat_demo),
        Bloat("com.tcl.hotelmenu", R.string.bloat_hotel),
        Bloat("com.tcl.ocean.instructions", R.string.bloat_manual),
        Bloat("com.tcl.repairguide", R.string.bloat_manual),
        Bloat("com.mirakulo.astrotv.service", R.string.bloat_promos),
        // Any Google TV / Android TV
        Bloat("com.google.android.feedback", R.string.bloat_feedback),
        Bloat("com.google.android.play.games", R.string.bloat_games),
    )

    /** Things a TV needs to work properly: never offered, whatever any list says. */
    private val NEVER = setOf(
        "android",
        "com.android.vending", // Play Store
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.apps.tv.launcherx", // Google TV home (disabling it breaks setup)
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
        "com.google.android.katniss", // voice search / Assistant
        "com.google.android.tungsten.setupwraith",
        "com.google.android.tv.remote.service", // phone-as-remote pairing
        "com.google.android.tvrecommendations",
        "com.google.android.videos", // feeds Google TV content
        "com.android.tv.settings",
        "com.android.providers.tv",
        "com.android.systemui",
    )

    /** Everything that applies to *this* TV. Blocking: background thread only. */
    fun forThisTv(context: Context): List<Bloat> {
        val pm = context.packageManager
        val self = context.packageName
        val result = ArrayList<Bloat>()
        val seen = HashSet<String>()

        fun installed(pkg: String) = try {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        for (b in VERIFIED) if (installed(b.pkg) && seen.add(b.pkg)) result += b

        // Apps with a TV home-screen icon are the user's own choice.
        val withIcon = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            PackageManager.MATCH_DISABLED_COMPONENTS,
        ).mapTo(HashSet()) { it.activityInfo.packageName }

        val community = try {
            JSONObject(context.assets.open("debloat.json").use { String(it.readBytes(), Charsets.UTF_8) })
        } catch (_: Exception) {
            null
        }
        if (community != null) {
            val keys = community.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                if (pkg == self || pkg in NEVER || pkg in withIcon || pkg in seen || !installed(pkg)) continue
                seen += pkg
                val entry = community.getJSONArray(pkg)
                result += Bloat(pkg, whyText = entry.optString(1))
            }
        }
        return result
    }
}
