package dev.swifthome.launcher.custom

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.swifthome.launcher.AppEntry
import dev.swifthome.launcher.AppRepository
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.Template
import dev.swifthome.launcher.TvMenu
import dev.swifthome.launcher.TvMenuItem
import dev.swifthome.launcher.TemplatePickerActivity
import dev.swifthome.launcher.YouTubeLoginActivity
import dev.swifthome.launcher.ambient.Picks
import dev.swifthome.launcher.cleanup.CleanupActivity
import dev.swifthome.launcher.perf.PerformanceActivity
import dev.swifthome.launcher.ambient.YouTubeFeed
import java.util.concurrent.Executors

/**
 * "Customize home" for the "Your way" style (MENU key): order, rename and
 * remove rows, add the picture blocks, unhide apps and pick the look.
 * Built in code like the rest of SwiftHome: no extra layouts or libraries.
 */
class CustomizeActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val t = Template.MINIMAL
    private lateinit var layout: HomeLayout
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var apps: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Styles.dp(this, 48)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, Styles.dp(this@CustomizeActivity, 32), pad, pad)
        }
        scroll = ScrollView(this).apply { addView(list) }
        setContentView(scroll)
        io.execute {
            val loaded = AppRepository(applicationContext).loadApps()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                apps = loaded
                render()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        layout = HomeLayout.load(this)
        scroll.background = Wallpapers.base(layout)
        render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun changed() {
        HomeLayout.save(this, layout)
        scroll.background = Wallpapers.base(layout)
        render()
    }

    private fun render() {
        val focusedTag = currentFocus?.tag
        list.removeAllViews()
        heading(R.string.customize_title, 30f)
        note(getString(R.string.customize_subtitle))

        heading(R.string.customize_rows, 18f)
        val counts = layout.arrange(apps).associate { (s, l) -> s.id to l.size }
        layout.sections.forEachIndexed { i, s ->
            val kind = when (s.type) {
                SectionType.APPS -> (counts[s.id] ?: 0).let { resources.getQuantityString(R.plurals.row_type_apps, it, it) }
                SectionType.PICKS -> getString(R.string.row_type_picks)
                SectionType.YOUTUBE -> getString(R.string.row_type_youtube)
                SectionType.CLOCK, SectionType.SEARCH -> getString(R.string.row_type_widget)
                SectionType.FREE -> (counts[s.id] ?: 0).let { resources.getQuantityString(R.plurals.row_type_apps, it, it) }
            }
            row("row_" + s.id, "${i + 1}.  " + titleOf(s), kind) { sectionMenu(s) }
        }
        if (!layout.has(SectionType.CLOCK)) {
            row("add_clock", getString(R.string.customize_add_clock)) {
                layout.sections.add(0, Section("clock", SectionType.CLOCK, ""))
                changed()
            }
        }
        if (!layout.has(SectionType.SEARCH)) {
            row("add_search", getString(R.string.customize_add_search)) {
                val at = layout.sections.indexOfFirst { it.type == SectionType.CLOCK } + 1
                layout.sections.add(at, Section("search", SectionType.SEARCH, ""))
                changed()
            }
        }
        if (!layout.isFree) {
            row("add_row", getString(R.string.customize_add_row)) {
                CustomHome.askName(this, "") { name ->
                    layout.newAppsRow(name)
                    changed()
                }
            }
        }
        if (!layout.has(SectionType.PICKS)) {
            row("add_picks", getString(R.string.customize_add_picks)) {
                layout.sections += Section("picks", SectionType.PICKS, "")
                changed()
            }
        }
        if (!layout.has(SectionType.YOUTUBE)) {
            row("add_yt", getString(R.string.customize_add_youtube)) {
                layout.sections += Section("youtube", SectionType.YOUTUBE, "")
                changed()
            }
        }

        heading(R.string.customize_look, 18f)
        val sizes = intArrayOf(R.string.size_small, R.string.size_medium, R.string.size_large)
        row("size", getString(R.string.customize_icon_size, getString(sizes[layout.iconSize]))) {
            layout.iconSize = (layout.iconSize + 1) % 3
            changed()
        }
        val labels = intArrayOf(R.string.labels_never, R.string.labels_focus, R.string.labels_always)
        row("labels", getString(R.string.customize_labels, getString(labels[layout.labels]))) {
            layout.labels = (layout.labels + 1) % 3
            changed()
        }
        row("bg", getString(R.string.customize_background, wallpaperName())) { chooseWallpaper() }
        row("placement", getString(R.string.customize_placement, getString(if (layout.isFree) R.string.placement_free else R.string.placement_rows))) {
            if (layout.isFree) layout.toRows() else layout.toFree(apps)
            changed()
        }

        heading(R.string.customize_other, 18f)
        row("hidden", getString(R.string.customize_visible, layout.hidden.size)) { chooseVisible() }
        if (layout.has(SectionType.YOUTUBE)) {
            val connected = YouTubeFeed(this).isConnected
            row("yt", getString(if (connected) R.string.nav_youtube_connected else R.string.nav_youtube)) {
                startActivity(Intent(this, YouTubeLoginActivity::class.java))
            }
        }
        if (layout.has(SectionType.PICKS)) {
            val hasKey = Picks(this).apiKey.isNotBlank()
            row("tmdb", getString(if (hasKey) R.string.tmdb_change else R.string.nav_tmdb)) {
                startActivity(Intent(this, dev.swifthome.launcher.TmdbKeyActivity::class.java))
            }
        }
        row("perf", getString(R.string.nav_performance)) {
            startActivity(Intent(this, PerformanceActivity::class.java))
        }
        row("cleanup", getString(R.string.nav_cleanup)) {
            startActivity(Intent(this, CleanupActivity::class.java))
        }
        row("style", getString(R.string.customize_style)) {
            startActivity(Intent(this, TemplatePickerActivity::class.java))
            finish()
        }
        row("reset", getString(R.string.customize_reset)) {
            AlertDialog.Builder(this)
                .setMessage(R.string.customize_reset_confirm)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    layout = HomeLayout.default()
                    changed()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        val again = focusedTag?.let { list.findViewWithTag<View>(it) }
        (again ?: list.findViewWithTag("row_" + layout.sections.first().id))?.requestFocus()
    }

    private fun titleOf(s: Section): String = s.title.ifBlank {
        getString(
            when (s.type) {
                SectionType.APPS -> R.string.row_apps
                SectionType.PICKS -> R.string.picks_title
                SectionType.YOUTUBE -> R.string.custom_youtube_title
                SectionType.CLOCK -> R.string.widget_clock
                SectionType.SEARCH -> R.string.widget_search
                SectionType.FREE -> R.string.free_desktop
            },
        )
    }

    private val colors = intArrayOf(R.string.bg_black, R.string.bg_graphite, R.string.bg_night, R.string.bg_forest, R.string.bg_wine)

    private fun wallpaperName(): String = when {
        layout.wallpaper == Wallpapers.PHOTO -> getString(R.string.wp_photo)
        layout.wallpaper == Wallpapers.CUSTOM -> getString(R.string.wp_custom)
        layout.wallpaper.startsWith("g") ->
            getString(Wallpapers.GRADIENT_NAMES[(layout.wallpaper.drop(1).toIntOrNull() ?: 0).coerceIn(0, 4)])
        else -> getString(colors[layout.background.mod(colors.size)])
    }

    /** Colors, gradients, today's landscape or your own picture. */
    private fun chooseWallpaper() {
        val ids = ArrayList<String>()
        val names = ArrayList<String>()
        colors.forEachIndexed { i, res ->
            ids += "c$i"
            names += getString(res)
        }
        Wallpapers.GRADIENT_NAMES.forEachIndexed { i, res ->
            ids += "g$i"
            names += getString(R.string.wp_gradient, getString(res))
        }
        ids += Wallpapers.PHOTO
        names += getString(R.string.wp_photo)
        ids += Wallpapers.CUSTOM
        names += getString(R.string.wp_custom_pick)
        val current = if (layout.wallpaper == "color") "c" + layout.background else layout.wallpaper
        TvMenu.show(
            this,
            getString(R.string.customize_background_title),
            ids.mapIndexed { i, id ->
                TvMenuItem(
                    names[i],
                    if (id == Wallpapers.PHOTO || id == Wallpapers.CUSTOM) R.drawable.ic_image else R.drawable.ic_style,
                    detail = if (id == current) "✓" else null,
                ) {
                    when {
                        id.startsWith("c") -> {
                            layout.background = id.drop(1).toInt()
                            layout.wallpaper = "color"
                            changed()
                        }
                        id == Wallpapers.CUSTOM -> pickImage()
                        else -> {
                            layout.wallpaper = id
                            changed()
                        }
                    }
                }
            },
        )
    }

    /** The TV's file picker (USB drive, downloads...). Not every TV ships one. */
    private fun pickImage() {
        val intents = listOf(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
            Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
        )
        for (intent in intents) {
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, PICK_IMAGE)
                return
            } catch (_: android.content.ActivityNotFoundException) {
                // try the next one
            }
        }
        Toast.makeText(this, R.string.wp_no_picker, Toast.LENGTH_LONG).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK || uri == null) return
        Toast.makeText(this, R.string.cleanup_working, Toast.LENGTH_SHORT).show()
        io.execute {
            val ok = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    Wallpapers.customFile(this).outputStream().use { input.copyTo(it) }
                } != null
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) {
                    layout.wallpaper = Wallpapers.CUSTOM
                    changed()
                } else {
                    Toast.makeText(this, R.string.wp_copy_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Options / Up / Down / Rename / Remove for one row. */
    private fun sectionMenu(s: Section) {
        val i = layout.sections.indexOf(s)
        val widget = s.type == SectionType.CLOCK || s.type == SectionType.SEARCH
        val actions = buildList {
            if (s.type in Section.DEFAULTS) add(R.string.row_menu_options)
            if (i > 0) add(R.string.row_menu_up)
            if (i < layout.sections.size - 1) add(R.string.row_menu_down)
            if (!widget) add(R.string.row_menu_rename)
            add(R.string.row_menu_remove)
        }
        val icons = mapOf(
            R.string.row_menu_options to R.drawable.ic_tune,
            R.string.row_menu_up to R.drawable.ic_up,
            R.string.row_menu_down to R.drawable.ic_down,
            R.string.row_menu_rename to R.drawable.ic_edit,
            R.string.row_menu_remove to R.drawable.ic_delete,
        )
        TvMenu.show(
            this,
            titleOf(s),
            actions.map { a ->
                TvMenuItem(getString(a), icons.getValue(a), danger = a == R.string.row_menu_remove) {
                    when (a) {
                        R.string.row_menu_options -> options(s)
                        R.string.row_menu_up -> move(i, i - 1)
                        R.string.row_menu_down -> move(i, i + 1)
                        R.string.row_menu_rename -> CustomHome.askName(this, s.title) { name ->
                            s.title = name
                            changed()
                        }
                        R.string.row_menu_remove -> remove(s)
                    }
                }
            },
        )
    }

    /** One setting of a block: its label with the current value, and what OK does. */
    private class Option(val label: String, val change: () -> Unit)

    /**
     * Settings of a clock, search or recommendations block. Each OK changes one
     * value (cycling through the choices) and the list opens again, so the user
     * can tweak several things in a row and see the result right after.
     */
    private fun options(s: Section) {
        fun cycle(key: String, count: Int) {
            s.opts[key] = ((s.optInt(key) + 1) % count).toString()
        }
        fun toggle(key: String) {
            s.opts[key] = if (s.flag(key)) "0" else "1"
        }
        fun yesNo(key: String) = getString(if (s.flag(key)) R.string.yes else R.string.no)
        val sizes = intArrayOf(R.string.size_small, R.string.size_medium, R.string.size_large)
        val aligns = intArrayOf(R.string.align_left, R.string.align_center, R.string.align_right)
        val align = Option(getString(R.string.opt_align, getString(aligns[s.optInt("align").coerceIn(0, 2)]))) { cycle("align", 3) }

        val opts = when (s.type) {
            SectionType.CLOCK -> listOf(
                Option(getString(R.string.opt_size, getString(sizes[s.optInt("size").coerceIn(0, 2)]))) { cycle("size", 3) },
                align,
                Option(getString(R.string.opt_date, yesNo("date"))) { toggle("date") },
                Option(getString(R.string.opt_weather, yesNo("weather"))) { toggle("weather") },
                Option(getString(R.string.opt_format, getString(if (s.flag("h24")) R.string.format_24 else R.string.format_12))) {
                    toggle("h24")
                },
            )
            SectionType.SEARCH -> listOf(
                Option(getString(R.string.opt_width, getString(if (s.flag("width")) R.string.width_full else R.string.width_compact))) {
                    toggle("width")
                },
                align,
            )
            SectionType.PICKS -> {
                val kinds = listOf("all" to R.string.kind_all, "movie" to R.string.kind_movie, "tv" to R.string.kind_tv)
                val sorts = listOf("popular" to R.string.sort_popular, "top" to R.string.sort_top, "new" to R.string.sort_new)
                fun next(key: String, choices: List<Pair<String, Int>>) {
                    val k = choices.indexOfFirst { it.first == s.opt(key) }
                    s.opts[key] = choices[(k + 1) % choices.size].first
                }
                fun label(key: String, choices: List<Pair<String, Int>>) =
                    getString(choices.firstOrNull { it.first == s.opt(key) }?.second ?: choices[0].second)
                val chosen = s.opt("pkgs").split(',').filter { it.isNotBlank() }
                listOf(
                    Option(
                        getString(
                            R.string.opt_services,
                            if (chosen.isEmpty()) getString(R.string.services_all) else chosen.size.toString(),
                        ),
                    ) { chooseServices(s) },
                    Option(getString(R.string.opt_kind, label("kind", kinds))) { next("kind", kinds) },
                    Option(getString(R.string.opt_sort, label("sort", sorts))) { next("sort", sorts) },
                )
            }
            else -> return
        }
        TvMenu.show(
            this,
            titleOf(s),
            opts.map { o ->
                // "Size: Medium" -> label "Size", value "Medium" on the right.
                val name = o.label.substringBefore(": ")
                val value = o.label.substringAfter(": ", "")
                TvMenuItem(name, R.drawable.ic_tune, detail = value.ifEmpty { null }) {
                    val before = s.opts.toMap()
                    o.change()
                    if (s.opts != before) {
                        changed()
                        options(s) // show the new value; Back closes
                    }
                }
            },
        )
    }

    /** Which streaming apps feed a recommendations block (none ticked = all installed). */
    private fun chooseServices(s: Section) {
        val services = Picks.installedServices(this)
        if (services.isEmpty()) {
            Toast.makeText(this, R.string.services_none, Toast.LENGTH_LONG).show()
            return
        }
        val chosen = s.opt("pkgs").split(',').filter { it.isNotBlank() }.toMutableSet()
        val checked = BooleanArray(services.size) { services[it].first in chosen }
        AlertDialog.Builder(this)
            .setTitle(R.string.services_title)
            .setMultiChoiceItems(services.map { it.second }.toTypedArray(), checked) { _, which, on ->
                checked[which] = on
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                s.opts["pkgs"] = services.filterIndexed { i, _ -> checked[i] }.joinToString(",") { it.first }
                changed()
                options(s)
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> options(s) }
            .show()
    }

    private fun move(from: Int, to: Int) {
        val s = layout.sections.removeAt(from)
        layout.sections.add(to, s)
        changed()
    }

    /** Removing an app row sends its apps back to the main row; the last app row stays. */
    private fun remove(s: Section) {
        if (s.type.holdsApps && layout.sections.count { it.type.holdsApps } == 1) {
            Toast.makeText(this, R.string.row_remove_last, Toast.LENGTH_LONG).show()
            return
        }
        layout.sections.remove(s)
        changed()
    }

    /** Every app with a checkbox: unticked apps are taken off the home screen. */
    private fun chooseVisible() {
        if (apps.isEmpty()) return
        val sorted = apps.sortedBy { it.label.lowercase() }
        val checked = BooleanArray(sorted.size) { sorted[it].component.packageName !in layout.hidden }
        AlertDialog.Builder(this)
            .setTitle(R.string.customize_visible_title)
            .setMultiChoiceItems(sorted.map { it.label }.toTypedArray(), checked) { _, which, on -> checked[which] = on }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                layout.hidden.clear()
                sorted.forEachIndexed { i, app -> if (!checked[i]) layout.hidden += app.component.packageName }
                changed()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun unhide() {
        val hidden = apps.filter { it.component.packageName in layout.hidden }
        // Apps hidden and later uninstalled: forget them.
        layout.hidden.retainAll(apps.map { it.component.packageName }.toSet())
        if (hidden.isEmpty()) {
            Toast.makeText(this, R.string.customize_hidden_none, Toast.LENGTH_SHORT).show()
            changed()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.customize_unhide_title)
            .setItems(hidden.map { it.label }.toTypedArray()) { _, which ->
                layout.hidden -= hidden[which].component.packageName
                changed()
            }
            .show()
    }

    // --- Views ------------------------------------------------------------------

    private fun heading(res: Int, size: Float) {
        list.addView(
            TextView(this).apply {
                setText(res)
                textSize = size
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(t.text)
                setPadding(0, Styles.dp(this@CustomizeActivity, if (size > 20f) 0 else 24), 0, Styles.dp(this@CustomizeActivity, 8))
            },
        )
    }

    private fun note(text: String) {
        list.addView(
            TextView(this).apply {
                this.text = text
                textSize = 15f
                setTextColor(t.textDim)
            },
        )
    }

    private fun row(tag: String, text: String, detail: String? = null, onClick: () -> Unit) {
        val p = Styles.dp(this, 14)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            this.tag = tag
            setPadding(p + p / 2, p, p + p / 2, p)
            background = StateListDrawable().apply {
                fun pill(c: Int) = GradientDrawable().apply {
                    cornerRadius = Styles.dp(this@CustomizeActivity, 14).toFloat()
                    setColor(c)
                }
                addState(intArrayOf(android.R.attr.state_focused), pill(0x33FFFFFF))
                addState(intArrayOf(), pill(0x0FFFFFFF))
            }
            setOnClickListener { onClick() }
        }
        row.addView(
            TextView(this).apply {
                this.text = text
                textSize = 17f
                setTextColor(t.text)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (detail != null) {
            row.addView(
                TextView(this).apply {
                    this.text = detail
                    textSize = 14f
                    setTextColor(t.textDim)
                },
            )
        }
        list.addView(
            row,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = Styles.dp(this@CustomizeActivity, 8) },
        )
    }

    private companion object {
        const val PICK_IMAGE = 41
    }
}
