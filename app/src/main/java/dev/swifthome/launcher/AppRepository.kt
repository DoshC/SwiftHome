package dev.swifthome.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Loads launchable apps. TV (Leanback) entries are preferred and use the app
 * banner when available; regular launcher entries fill the gaps.
 */
class AppRepository(private val context: Context) {

    /** [squareIcons]: skip banners and load app icons (Classic / Modern / Gamer tiles). */
    fun loadApps(squareIcons: Boolean = false): List<AppEntry> {
        val pm = context.packageManager
        val self = context.packageName
        val seen = HashSet<String>()
        val result = ArrayList<AppEntry>()

        fun query(category: String, preferBanner: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)) {
                val ai = info.activityInfo
                if (ai.packageName == self || !seen.add(ai.packageName)) continue
                val banner = if (preferBanner && !squareIcons) ai.loadBanner(pm) else null
                result += AppEntry(
                    label = info.loadLabel(pm).toString(),
                    component = ComponentName(ai.packageName, ai.name),
                    icon = banner ?: ai.loadIcon(pm),
                    isBanner = banner != null,
                )
            }
        }

        query(Intent.CATEGORY_LEANBACK_LAUNCHER, preferBanner = true)
        query(Intent.CATEGORY_LAUNCHER, preferBanner = false)
        return result.sortedBy { it.label.lowercase() }
    }
}
