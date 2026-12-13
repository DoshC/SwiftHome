package dev.swifthome.launcher

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dev.swifthome.launcher.ambient.YouTubeFeed

/**
 * Floating glass navigation panel on the left edge (HERO templates).
 *
 * Built in code into a plain LinearLayout: a handful of views, no fragments,
 * no extra libraries. It slides in with a GPU-only translation.
 */
class SidePanel(
    private val panel: LinearLayout,
    private val actions: Actions,
) {
    interface Actions {
        fun onSearch()
        fun onHome()
        fun onStyle()
        fun onTvSettings()
        fun onYouTube()
        fun onCleanup()
        fun onPerformance()
        fun onTmdb()
        fun onLaunch(entry: AppEntry)
    }



    private val ctx: Context = panel.context
    private var template: Template = Template.DEFAULT
    private var favorites: List<AppEntry> = emptyList()
    private var allApps: List<AppEntry> = emptyList()

    // "All apps" expands the list right here in the panel instead of opening a new screen.
    private var expanded = false
    private lateinit var homeRow: View
    private lateinit var allAppsRow: View
    private lateinit var listTitle: TextView
    private lateinit var list: LinearLayout
    private lateinit var scroller: ScrollView

    var isOpen = false
        private set

    fun bind(t: Template, apps: List<AppEntry>) {
        template = t
        allApps = apps
        favorites = pickFavorites(apps)
        rebuild()
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        panel.visibility = View.VISIBLE
        panel.translationX = -panel.width.toFloat().coerceAtLeast(dp(PANEL_WIDTH_DP).toFloat())
        panel.alpha = 0f
        panel.animate().translationX(0f).alpha(1f).setDuration(ANIM_MS).withLayer().start() // GPU layer while sliding
        (if (expanded) allAppsRow else homeRow).requestFocus()
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        panel.animate()
            .translationX(-panel.width.toFloat())
            .alpha(0f)
            .setDuration(ANIM_MS)
            .withLayer()
            .withEndAction {
                if (!isOpen) {
                    panel.visibility = View.GONE
                    setExpanded(false)
                }
            }
            .start()
    }

    /** Re-focuses the current section row (e.g. after [bind] rebuilt the rows). */
    fun focusCurrent() {
        if (isOpen) (if (expanded) allAppsRow else homeRow).requestFocus()
    }

    /** Back inside the panel: first folds "all apps" back to favorites. True if handled. */
    fun handleBack(): Boolean {
        if (!expanded) return false
        setExpanded(false)
        allAppsRow.requestFocus()
        return true
    }

    private fun setExpanded(value: Boolean) {
        if (value == expanded) return
        expanded = value
        fillList()
    }

    private fun rebuild() {
        panel.removeAllViews()
        val t = template
        panel.background = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            setColor(PANEL_GLASS)
            setStroke(dp(1), 0x1FFFFFFF)
        }

        // Header: product name + time.
        panel.addView(
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(2), dp(10), dp(10))
                addView(
                    TextView(ctx).apply {
                        setText(R.string.app_name)
                        setTextColor(t.text)
                        textSize = 17f
                        paint.isFakeBoldText = true
                    },
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
                addView(
                    TextClock(ctx).apply {
                        format12Hour = "h:mm"
                        format24Hour = "HH:mm"
                        setTextColor(t.textDim)
                        textSize = 15f
                    },
                )
            },
        )

        addNav(R.drawable.ic_search, R.string.nav_search) { actions.onSearch() }
        homeRow = addNav(R.drawable.ic_home, R.string.nav_home) { actions.onHome() }
        allAppsRow = addNav(R.drawable.ic_apps, R.string.nav_all_apps) {
            setExpanded(!expanded)
            // Jump straight into the list so the user can start scrolling.
            if (expanded) list.getChildAt(0)?.requestFocus()
        }
        addNav(R.drawable.ic_style, R.string.nav_style) { actions.onStyle() }
        addNav(R.drawable.ic_settings, R.string.nav_tv_settings) { actions.onTvSettings() }
        val yt = YouTubeFeed(ctx)
        if (yt.isConfigured) {
            val label = if (yt.isConnected) R.string.nav_youtube_connected else R.string.nav_youtube
            addNav(R.drawable.ic_play, label) { actions.onYouTube() }
        }
        addNav(R.drawable.ic_clean, R.string.nav_cleanup) { actions.onCleanup() }
        addNav(R.drawable.ic_speed, R.string.nav_performance) { actions.onPerformance() }
        // Recommendations need each person's own free TMDB key: shown until one is set.
        if (dev.swifthome.launcher.ambient.Picks(ctx).apiKey.isBlank()) {
            addNav(R.drawable.ic_play, R.string.nav_tmdb) { actions.onTmdb() }
        }

        listTitle = TextView(ctx).apply {
            setTextColor(t.textDim)
            textSize = 13f
            setPadding(dp(14), dp(12), dp(14), dp(4))
        }
        panel.addView(listTitle)

        // Only the app list scrolls; the header and navigation stay put.
        list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroller = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            addView(list, -1, -2)
        }
        panel.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        fillList()
    }

    /** Favorites when folded; every installed app when "all apps" is expanded. */
    private fun fillList() {
        list.removeAllViews()
        val apps = if (expanded) allApps else favorites
        listTitle.text = if (expanded) {
            ctx.getString(R.string.nav_all_apps_count, allApps.size)
        } else {
            ctx.getString(R.string.nav_your_apps)
        }
        listTitle.visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
        apps.forEach(::addApp)
        scroller.scrollTo(0, 0)
        homeRow.isSelected = !expanded
        allAppsRow.isSelected = expanded
    }

    private fun addNav(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit): View {
        val row = newRow()
        row.addView(
            ImageView(ctx).apply {
                setImageResource(icon)
                imageTintList = rowTint()
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isDuplicateParentStateEnabled = true
            },
            LinearLayout.LayoutParams(dp(22), dp(22)),
        )
        row.addView(rowLabel(ctx.getString(label)), labelParams())
        row.setOnClickListener { onClick() }
        panel.addView(row, rowParams())
        return row
    }

    private fun addApp(app: AppEntry) {
        val row = newRow()
        row.addView(
            ImageView(ctx).apply {
                setImageDrawable(app.icon)
                scaleType = if (app.isBanner) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply { cornerRadius = dp(5).toFloat(); setColor(0x22FFFFFF) }
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(38), dp(22)),
        )
        row.addView(rowLabel(app.label), labelParams())
        row.setOnClickListener { actions.onLaunch(app) }
        list.addView(row, rowParams())
    }


    private fun newRow() = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        setPadding(dp(14), 0, dp(14), 0)
        background = rowBackground()
    }

    private fun rowLabel(text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 16f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(rowTint())
        isDuplicateParentStateEnabled = true
    }

    private fun labelParams() = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) }

    private fun rowParams() = LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(2) }

    /** Focused: solid light pill with dark content. Selected (current section): soft glass. */
    private fun rowBackground(): StateListDrawable {
        fun pill(color: Int) = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(color) }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), pill(0xF2F4F4F6.toInt()))
            addState(intArrayOf(android.R.attr.state_selected), pill(0x26FFFFFF))
            addState(intArrayOf(), pill(0x00000000))
        }
    }

    private fun rowTint() = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(0xFF111114.toInt(), template.text),
    )

    /** Well-known streaming apps first, then whatever else is installed. */
    private fun pickFavorites(apps: List<AppEntry>): List<AppEntry> {
        val byPackage = apps.associateBy { it.component.packageName }
        val known = POPULAR.mapNotNull { byPackage[it] }
        return (known + apps.filter { it !in known }).take(MAX_FAVORITES)
    }

    private fun dp(v: Int) = Styles.dp(ctx, v)

    private companion object {
        const val PANEL_WIDTH_DP = 260
        const val ANIM_MS = 180L
        const val MAX_FAVORITES = 4
        const val PANEL_GLASS = 0xF5161619.toInt()
        val POPULAR = listOf(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.amazon.amazonvideo.livingroom",
            "com.hbo.hbonow",
            "com.spotify.tv.android",
            "com.valvesoftware.steamlink",
        )
    }
}
