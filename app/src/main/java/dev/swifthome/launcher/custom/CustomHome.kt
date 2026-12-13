package dev.swifthome.launcher.custom

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.swifthome.launcher.AppAdapter
import dev.swifthome.launcher.AppEntry
import dev.swifthome.launcher.LabelMode
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import dev.swifthome.launcher.Template
import dev.swifthome.launcher.TvMenu
import dev.swifthome.launcher.TvMenuItem
import dev.swifthome.launcher.ambient.Picks
import dev.swifthome.launcher.ambient.YouTubeFeed
import java.util.concurrent.ExecutorService

/**
 * The "Your way" home screen: the user's rows, top to bottom, inside [scroll].
 * Long-press OK on an app opens a menu (move, move to another row, hide...);
 * while moving, the arrows carry the app and OK/Back drops it.
 *
 * Rows are plain horizontal RecyclerViews: nothing is drawn behind them, so
 * without picture blocks this is the lightest home screen SwiftHome has.
 */
class CustomHome(
    private val activity: Activity,
    private val scroll: ScrollView,
    private val io: ExecutorService,
    private val hint: TextView,
    private val launch: (AppEntry) -> Unit,
    private val openCustomize: () -> Unit,
    private val openSearch: () -> Unit,
) {

    private val container: LinearLayout = scroll.getChildAt(0) as LinearLayout

    init {
        // Readable over photo wallpapers too.
        hint.setShadowLayer(6f, 0f, 1f, 0xCC000000.toInt())
    }
    private var layout = HomeLayout.load(activity)
    private var apps: List<AppEntry> = emptyList()
    private var template: Template = Template.DEFAULT

    // Built rows, by section id; rebuilt only when the row structure changes.
    private val appAdapters = HashMap<String, AppAdapter>()
    private val rowViews = HashMap<String, RecyclerView>()
    private val artAdapters = ArrayList<ArtAdapter>()
    private var builtKey: String? = null

    // Free desktop: the grid and each app's tile (package -> holder) per section id.
    private val freeGrids = HashMap<String, FreeGrid>()
    private val freeTiles = HashMap<String, HashMap<String, AppAdapter.Holder>>()

    // Free desktop widgets ("@" + section id -> its section and view) and every
    // piece's size in cells (apps are 1x1, widgets bigger).
    private val freeWidgets = LinkedHashMap<String, Pair<Section, View>>()
    private val spans = HashMap<String, Pair<Int, Int>>()

    /** Section + package of the app being moved, or null. */
    private var moving: Pair<Section, String>? = null

    val isMoving: Boolean get() = moving != null

    /** Reloads the saved layout and shows [apps] in it. */
    fun bind(t: Template, apps: List<AppEntry>) {
        if (moving == null) layout = HomeLayout.load(activity)
        this.apps = apps
        template = t
        render()
    }

    fun trimImages() = artAdapters.forEach { it.trimImages() }

    private fun structureKey() = buildString {
        layout.sections.forEach { append(it.id).append(it.type).append(it.title).append(it.opts).append('|') }
        append(layout.iconSize).append(layout.labels).append(template.id)
    }

    private fun render() {
        val key = structureKey()
        if (key != builtKey) build()
        builtKey = key
        val rows = layout.arrange(apps)
        for ((section, list) in rows) {
            if (section.type == SectionType.FREE) {
                syncFree(section, list)
                continue
            }
            if (section.type != SectionType.APPS) continue
            appAdapters[section.id]?.submit(list)
            val empty = list.isEmpty()
            rowViews[section.id]?.visibility = if (empty) View.GONE else View.VISIBLE
            container.findViewWithTag<View>("empty_" + section.id)?.visibility = if (empty) View.VISIBLE else View.GONE
        }
        if (moving == null) hint.setText(R.string.custom_hint)
    }

    private fun build() {
        container.removeAllViews()
        appAdapters.clear()
        rowViews.clear()
        artAdapters.clear()
        freeGrids.clear()
        freeTiles.clear()
        freeWidgets.clear()
        val free = layout.isFree
        val width = HomeLayout.TILE_WIDTHS[layout.iconSize]
        val labels = LABELS[layout.labels]
        for (section in layout.sections) {
            // On the free desktop the clock and search bar are pieces of the grid (added below).
            if (free && (section.type == SectionType.CLOCK || section.type == SectionType.SEARCH)) continue
            if (section.type != SectionType.CLOCK && section.type != SectionType.SEARCH && section.type != SectionType.FREE) {
                container.addView(title(titleOf(section)))
            }
            when (section.type) {
                SectionType.CLOCK -> addFullWidth(Widgets.clock(activity, section, template, io))
                SectionType.SEARCH -> addFullWidth(Widgets.search(activity, section, template, openSearch, openCustomize))
                SectionType.APPS -> {
                    val adapter = AppAdapter(launch, {}, ::showAppMenu).apply {
                        setTemplate(template)
                        setTileStyle(width, labels)
                    }
                    appAdapters[section.id] = adapter
                    rowViews[section.id] = addRow(adapter)
                    container.addView(note(R.string.custom_empty_row).apply { tag = "empty_" + section.id })
                }
                SectionType.FREE -> {
                    appAdapters[section.id] = AppAdapter(launch, {}, ::showAppMenu).apply {
                        setTemplate(template)
                        setTileStyle(width, labels)
                    }
                    val grid = FreeGrid(activity).apply {
                        clipChildren = false
                        clipToPadding = false
                        cellWidth = Styles.dp(activity, width + CELL_GAP_DP)
                        cellHeight = Styles.dp(activity, width * 9 / 16 + CELL_GAP_DP + if (layout.labels == 0) 0 else LABEL_DP)
                        // Room on the left for the focused tile to grow without being cut.
                        val left = Styles.dp(activity, 16)
                        val usable = activity.resources.displayMetrics.widthPixels - Styles.dp(activity, 96) - left
                        columns = (usable / cellWidth).coerceAtLeast(1)
                        setPadding(left, Styles.dp(activity, 16), 0, Styles.dp(activity, 8))
                    }
                    freeGrids[section.id] = grid
                    freeTiles[section.id] = HashMap()
                    addFullWidth(grid)
                }
                SectionType.PICKS -> loadArt(section) { picksFor(section).map { p ->
                    ArtCard(p.title, Picks.imageUrl(p, "w300")) { Picks.open(activity, p) }
                } }
                SectionType.YOUTUBE -> loadArt(section) { YouTubeFeed(activity).latest(12).map { v ->
                    ArtCard(v.channel + " · " + v.title, "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg") {
                        YouTubeFeed.open(activity, v)
                    }
                } }
            }
        }
        if (free) addDesktopWidgets()
    }

    /** Clock and search bar as movable pieces of the free desktop. */
    private fun addDesktopWidgets() {
        val grid = layout.sections.firstOrNull { it.type == SectionType.FREE }?.let { freeGrids[it.id] } ?: return
        for (s in layout.sections) {
            val view = when (s.type) {
                SectionType.CLOCK -> Widgets.clock(activity, s, template, io).apply {
                    // Focusable so it can be picked up and moved like an app.
                    isFocusable = true
                    val p = Styles.dp(activity, 10)
                    setPadding(p, 0, p, 0)
                    background = Styles.glassFocus(activity)
                    setOnClickListener { showWidgetMenu(s) }
                    setOnLongClickListener { showWidgetMenu(s); true }
                }
                SectionType.SEARCH -> Widgets.search(
                    activity, s, template, openSearch, { showWidgetMenu(s) },
                    fullWidthPx = grid.columns * grid.cellWidth - Styles.dp(activity, CELL_GAP_DP),
                )
                else -> continue
            }
            grid.addView(view)
            freeWidgets[WIDGET + s.id] = s to view
        }
    }

    private fun showWidgetMenu(s: Section) {
        if (moving != null) return
        TvMenu.show(
            activity,
            titleOf(s),
            listOf(
                TvMenuItem(activity.getString(R.string.menu_move), R.drawable.ic_move) { startMove(WIDGET + s.id) },
                TvMenuItem(activity.getString(R.string.menu_widget_options), R.drawable.ic_tune) { openCustomize() },
                TvMenuItem(activity.getString(R.string.menu_widget_remove), R.drawable.ic_delete, danger = true) {
                    layout.sections.remove(s)
                    HomeLayout.save(activity, layout)
                    render()
                    focusFirst()
                },
            ),
        )
    }

    /**
     * Free desktop: gives new apps the first empty cell, pulls apps back inside
     * when the grid got narrower (bigger icons), then lays the tiles out.
     */
    private fun syncFree(section: Section, list: List<AppEntry>) {
        val grid = freeGrids[section.id] ?: return
        val adapter = appAdapters[section.id] ?: return
        val tiles = freeTiles[section.id] ?: return
        adapter.submit(list)
        val pkgs = list.map { it.component.packageName }
        section.cells.keys.retainAll(pkgs.toSet() + freeWidgets.keys)
        val taken = HashSet<Pair<Int, Int>>()
        var changed = false

        // Widgets first: each covers several cells. New ones go to the top-left,
        // stacked; apps already there move aside (to their right) below.
        var nextRow = 0
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        for ((key, pair) in freeWidgets) {
            val view = pair.second
            view.measure(unspecified, unspecified)
            val w = ceilDiv(view.measuredWidth, grid.cellWidth).coerceIn(1, grid.columns)
            val h = ceilDiv(view.measuredHeight, grid.cellHeight).coerceAtLeast(1)
            spans[key] = w to h
            val saved = section.cells[key]
            val cell = if (saved != null && saved.first + w <= grid.columns && rect(saved, w, h).none { it in taken }) {
                saved
            } else {
                changed = true
                (0 to nextRow).takeIf { c -> rect(c, w, h).none { it in taken } } ?: firstFreeRect(grid.columns, w, h, taken)
            }
            section.cells[key] = cell
            taken += rect(cell, w, h)
            nextRow = maxOf(nextRow, cell.second + h)
        }
        for (pkg in pkgs) {
            spans[pkg] = 1 to 1
            val cell = section.cells[pkg]
            if (cell != null && cell.first < grid.columns && cell !in taken) {
                taken += cell
                continue
            }
            val free = firstFreeCell(grid.columns, taken)
            section.cells[pkg] = free
            taken += free
            changed = true
        }
        if (changed && moving == null) HomeLayout.save(activity, layout)
        val maxRow = section.cells.entries.maxOfOrNull { (k, c) -> c.second + (spans[k]?.second ?: 1) - 1 } ?: 0
        // Always one empty row below the last app, so there is room to move into.
        grid.rows = (maxRow + 2).coerceAtLeast(MIN_ROWS).coerceAtMost(MAX_ROWS)

        tiles.keys.filter { it !in pkgs }.forEach { gone -> tiles.remove(gone)?.let { grid.removeView(it.itemView) } }
        pkgs.forEachIndexed { i, pkg ->
            val holder = tiles.getOrPut(pkg) {
                adapter.createViewHolder(grid, 0).also { grid.addView(it.itemView) }
            }
            adapter.onBindViewHolder(holder, i)
            val (c, r) = section.cells.getValue(pkg)
            // While moving, every tile whose cell changed glides (the dragged one and a swapped one).
            grid.place(holder.itemView, c, r, animate = moving != null)
        }
        for ((key, pair) in freeWidgets) {
            val (c, r) = section.cells[key] ?: continue
            grid.place(pair.second, c, r, animate = moving != null)
        }
    }

    private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b.coerceAtLeast(1)

    /** Cells covered by a piece at [cell] of [w] x [h]. */
    private fun rect(cell: Pair<Int, Int>, w: Int, h: Int): List<Pair<Int, Int>> =
        (0 until h).flatMap { dy -> (0 until w).map { dx -> cell.first + dx to cell.second + dy } }

    private fun firstFreeRect(columns: Int, w: Int, h: Int, taken: Set<Pair<Int, Int>>): Pair<Int, Int> {
        var r = 0
        while (true) {
            for (c in 0..(columns - w).coerceAtLeast(0)) {
                if (rect(c to r, w, h).none { it in taken }) return c to r
            }
            r++
        }
    }

    private fun firstFreeCell(columns: Int, taken: Set<Pair<Int, Int>>): Pair<Int, Int> {
        var r = 0
        while (true) {
            for (c in 0 until columns) if ((c to r) !in taken) return c to r
            r++
        }
    }

    /** The block's own filters: which services, movies and/or shows, and order. Blocking. */
    private fun picksFor(section: Section) = Picks.cachedFiltered(
        activity,
        only = section.opt("pkgs").split(',').filter { it.isNotBlank() }.toSet().ifEmpty { null },
        kind = section.opt("kind"),
        sort = section.opt("sort"),
    )

    /** Picture rows: filled in the background; a hint replaces them when there is nothing to show. */
    private fun loadArt(section: Section, load: () -> List<ArtCard>) {
        val adapter = ArtAdapter(io)
        artAdapters += adapter
        val row = addRow(adapter).apply { visibility = View.GONE }
        val empty = when (section.type) {
            SectionType.YOUTUBE -> if (YouTubeFeed(activity).isConnected) R.string.custom_loading else R.string.custom_yt_connect
            else -> if (Picks(activity).apiKey.isBlank()) R.string.picks_need_key else R.string.custom_loading
        }
        val note = note(empty)
        container.addView(note)
        val t = template
        val width = HomeLayout.TILE_WIDTHS[layout.iconSize] + 32
        io.execute {
            val cards = try {
                load()
            } catch (_: Exception) {
                emptyList()
            }
            activity.runOnUiThread {
                if (activity.isDestroyed || row.parent == null) return@runOnUiThread
                adapter.submit(cards, t, width)
                row.visibility = if (cards.isEmpty()) View.GONE else View.VISIBLE
                note.visibility = if (cards.isEmpty()) View.VISIBLE else View.GONE
                if (cards.isEmpty() && empty == R.string.custom_loading) note.setText(R.string.custom_nothing_now)
            }
        }
    }

    private fun addFullWidth(view: View) = container.addView(
        view,
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
    )

    private fun addRow(adapter: RecyclerView.Adapter<*>): RecyclerView {
        val rv = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false)
            this.adapter = adapter
            clipChildren = false
            clipToPadding = false
            itemAnimator = null // moving a tile must not flicker
            val pad = Styles.dp(activity, 10)
            setPadding(0, pad, 0, 0)
        }
        container.addView(
            rv,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        return rv
    }

    private fun title(text: String) = TextView(activity).apply {
        this.text = text
        textSize = 18f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(template.text)
        setPadding(0, Styles.dp(activity, 20), 0, 0)
    }

    private fun note(res: Int) = TextView(activity).apply {
        setText(res)
        textSize = 14f
        setTextColor(template.textDim)
        setPadding(0, Styles.dp(activity, 10), 0, Styles.dp(activity, 10))
        visibility = View.GONE
    }

    fun titleOf(section: Section): String = section.title.ifBlank {
        activity.getString(
            when (section.type) {
                SectionType.APPS -> R.string.row_apps
                SectionType.PICKS -> R.string.picks_title
                SectionType.YOUTUBE -> R.string.custom_youtube_title
                SectionType.CLOCK -> R.string.widget_clock
                SectionType.SEARCH -> R.string.widget_search
                SectionType.FREE -> R.string.free_desktop
            },
        )
    }

    /** Focuses the first app (or card) when nothing on the screen has focus. */
    fun focusFirst() {
        if (container.hasFocus()) return
        scroll.post {
            // Top-most app row that has apps on screen.
            val first = layout.sections.firstNotNullOfOrNull { s ->
                rowViews[s.id]?.takeIf { it.isShown && it.childCount > 0 }?.getChildAt(0)
                    ?: freeTiles[s.id]?.let { tiles ->
                        // Top-left app of the desktop.
                        tiles.entries.minWithOrNull(
                            compareBy({ s.cells[it.key]?.second ?: 0 }, { s.cells[it.key]?.first ?: 0 }),
                        )?.value?.itemView
                    }
            }
            first?.requestFocus()
        }
    }

    // --- App menu -------------------------------------------------------------

    private fun showAppMenu(entry: AppEntry) {
        if (moving != null) return
        val free = layout.isFree
        fun s(res: Int) = activity.getString(res)
        TvMenu.show(
            activity,
            entry.label,
            listOfNotNull(
                TvMenuItem(s(R.string.menu_move), R.drawable.ic_move) { startMove(entry.component.packageName) },
                if (free) null else TvMenuItem(s(R.string.menu_move_row), R.drawable.ic_rows) { chooseRow(entry) },
                TvMenuItem(s(R.string.menu_hide), R.drawable.ic_hide) { hide(entry) },
                TvMenuItem(s(R.string.menu_app_info), R.drawable.ic_info) { appInfo(entry) },
                TvMenuItem(s(R.string.menu_customize), R.drawable.ic_tune) { openCustomize() },
            ),
        )
    }

    private fun hide(entry: AppEntry) {
        layout.hidden += entry.component.packageName
        HomeLayout.save(activity, layout)
        render()
        focusFirst()
        Toast.makeText(activity, activity.getString(R.string.custom_hidden_toast, entry.label), Toast.LENGTH_LONG).show()
    }

    private fun appInfo(entry: AppEntry) {
        try {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + entry.component.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }

    /** "Move to another row": pick one of the other app rows, or make a new one. */
    private fun chooseRow(entry: AppEntry) {
        val pkg = entry.component.packageName
        val current = sectionOf(pkg)
        val targets = layout.sections.filter { it.type == SectionType.APPS && it !== current }
        TvMenu.show(
            activity,
            activity.getString(R.string.menu_move_row),
            targets.map { t -> TvMenuItem(titleOf(t), R.drawable.ic_rows) { placeAtEnd(pkg, t) } } +
                TvMenuItem(activity.getString(R.string.row_new), R.drawable.ic_add) {
                    askName(activity, "") { name -> placeAtEnd(pkg, layout.newAppsRow(name)) }
                },
            subtitle = entry.label,
        )
    }

    private fun placeAtEnd(pkg: String, target: Section) {
        layout.sections.filter { it.type == SectionType.APPS }.forEach(::materialize)
        layout.unplace(pkg)
        target.apps += pkg
        HomeLayout.save(activity, layout)
        render()
        focusApp(target, pkg)
    }

    // --- Move mode ------------------------------------------------------------

    private fun sectionOf(pkg: String): Section? =
        layout.arrange(apps).firstOrNull { (_, list) -> list.any { it.component.packageName == pkg } }?.first

    /** Saves a row's current on-screen order, so moving within it is explicit. */
    private fun materialize(section: Section) {
        val shown = layout.arrange(apps).first { it.first === section }.second.map { it.component.packageName }
        section.apps.clear()
        section.apps += shown
    }

    private fun startMove(pkg: String) {
        val section = (if (pkg.startsWith(WIDGET)) layout.sections.firstOrNull { it.type == SectionType.FREE } else sectionOf(pkg))
            ?: return
        // Every app row explicit: moving one app must not reshuffle the default row.
        layout.sections.filter { it.type == SectionType.APPS }.forEach(::materialize)
        moving = section to pkg
        appAdapters[section.id]?.moving = pkg
        showMoveHint(pkg)
        if (section.type == SectionType.FREE) render()
        focusApp(section, pkg)
    }

    private fun showMoveHint(pkg: String) {
        val label = freeWidgets[pkg]?.first?.let(::titleOf)
            ?: apps.firstOrNull { it.component.packageName == pkg }?.label ?: pkg
        val free = moving?.first?.type == SectionType.FREE
        hint.text = activity.getString(if (free) R.string.custom_moving_free else R.string.custom_moving, label)
    }

    /** Drops the app being moved where it is now (Back on Android 13+ arrives here). */
    fun finishMove() = endMove()

    private fun endMove() {
        val (section, pkg) = moving ?: return
        moving = null
        appAdapters.values.forEach { it.moving = null }
        HomeLayout.save(activity, layout)
        render()
        focusApp(section, pkg)
    }

    /** Arrow keys carry the app while moving. Returns true when the key was used. */
    fun handleKey(event: KeyEvent): Boolean {
        val (section, pkg) = moving ?: return false
        val code = event.keyCode
        val used = code in MOVE_KEYS
        if (!used || event.action != KeyEvent.ACTION_DOWN) return used
        if (section.type == SectionType.FREE && code in ARROWS) {
            moveOnDesktop(section, pkg, code)
            return true
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val i = section.apps.indexOf(pkg)
                val j = i + if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (i < 0 || j !in section.apps.indices) return true
                section.apps[i] = section.apps[j]
                section.apps[j] = pkg
                render()
                focusApp(section, pkg)
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val rows = layout.sections.filter { it.type == SectionType.APPS }
                val k = rows.indexOf(section) + if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                val target = rows.getOrNull(k) ?: return true
                val index = section.apps.indexOf(pkg).coerceAtMost(target.apps.size).coerceAtLeast(0)
                section.apps.remove(pkg)
                target.apps.add(index, pkg)
                appAdapters[section.id]?.moving = null
                appAdapters[target.id]?.moving = pkg
                moving = target to pkg
                render()
                focusApp(target, pkg)
            }
            else -> endMove() // OK, Enter or Back drop the app here
        }
        return true
    }

    /** One cell in the arrow's direction; an app already there swaps places. */
    private fun moveOnDesktop(section: Section, pkg: String, code: Int) {
        val grid = freeGrids[section.id] ?: return
        val (c, r) = section.cells[pkg] ?: return
        val (dc, dr) = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            else -> 0 to 1
        }
        val (w, h) = spans[pkg] ?: (1 to 1)
        fun fits(cell: Pair<Int, Int>) =
            cell.first >= 0 && cell.first + w <= grid.columns && cell.second >= 0 && cell.second + h <= MAX_ROWS
        val widgetCells = freeWidgets.keys.filter { it != pkg }.associateWith { k ->
            rect(section.cells[k] ?: (0 to 0), spans[k]?.first ?: 1, spans[k]?.second ?: 1).toSet()
        }
        if (!pkg.startsWith(WIDGET)) {
            // An app hops over widgets and swaps with the app it lands on.
            var target = c + dc to r + dr
            while (fits(target) && widgetCells.values.any { target in it }) target = target.first + dc to target.second + dr
            if (!fits(target)) return
            val other = section.cells.entries.firstOrNull { it.value == target && it.key != pkg && !it.key.startsWith(WIDGET) }?.key
            if (other != null) section.cells[other] = c to r
            section.cells[pkg] = target
        } else {
            // A widget slides one cell; apps under it move into the cells it left.
            val target = c + dc to r + dr
            if (!fits(target)) return
            val newCells = rect(target, w, h)
            if (widgetCells.values.any { cells -> newCells.any { it in cells } }) return
            val vacated = rect(c to r, w, h).filter { it !in newCells }.toMutableList()
            section.cells[pkg] = target
            section.cells.entries.filter { !it.key.startsWith(WIDGET) && it.value in newCells }.forEach { e ->
                e.setValue(vacated.removeFirstOrNull() ?: (c to r))
            }
        }
        render()
        (freeTiles[section.id]?.get(pkg)?.itemView ?: freeWidgets[pkg]?.second)?.let { v ->
            v.requestFocus()
            // Keep it on screen while carrying it down a long desktop.
            v.post { v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height)) }
        }
    }

    /** Scrolls [section]'s row to [pkg] and focuses it once it is laid out. */
    private fun focusApp(section: Section, pkg: String) {
        freeWidgets[pkg]?.second?.let { v ->
            v.post { v.requestFocus() }
            return
        }
        freeTiles[section.id]?.get(pkg)?.let { holder ->
            holder.itemView.post { holder.itemView.requestFocus() }
            return
        }
        val rv = rowViews[section.id] ?: return
        val pos = appAdapters[section.id]?.positionOf(pkg)?.takeIf { it >= 0 } ?: return
        rv.scrollToPosition(pos)
        rv.post {
            val holder = rv.findViewHolderForAdapterPosition(pos)
            if (holder != null) {
                holder.itemView.requestFocus()
            } else {
                rv.post { rv.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus() }
            }
        }
    }

    companion object {
        private val LABELS = listOf(LabelMode.NEVER, LabelMode.ON_FOCUS, LabelMode.ALWAYS)

        // Free desktop grid.
        private const val CELL_GAP_DP = 20
        private const val WIDGET = "@"
        private const val LABEL_DP = 30
        private const val MIN_ROWS = 3
        private const val MAX_ROWS = 40
        private val ARROWS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
        )

        private val MOVE_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK,
        )

        /** Asks for a row name with the TV keyboard. */
        fun askName(activity: Activity, current: String, done: (String) -> Unit) {
            val input = EditText(activity).apply {
                setText(current)
                setHint(R.string.row_name_hint)
                setSingleLine()
                setSelection(text.length)
            }
            val pad = Styles.dp(activity, 24)
            val frame = LinearLayout(activity).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.row_name_title)
                .setView(frame)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) done(name)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}
