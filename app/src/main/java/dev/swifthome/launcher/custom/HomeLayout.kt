package dev.swifthome.launcher.custom

import android.content.Context
import androidx.core.content.edit
import dev.swifthome.launcher.AppEntry
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** What a row of the "Your way" home screen shows. */
enum class SectionType {
    /** Apps the user put here (the first one also gets every app not placed anywhere). */
    APPS,

    /** "Popular on your apps": TMDB titles on the installed streaming services. */
    PICKS,

    /** Newest uploads from the user's YouTube subscriptions. */
    YOUTUBE,

    /** Widget: clock, with optional date and weather. */
    CLOCK,

    /** Widget: the search bar. */
    SEARCH,

    /** Free desktop: apps in any cell of a grid, gaps included (see FreeGrid). */
    FREE,
}

/** Sections that hold apps (rows or the free desktop). */
val SectionType.holdsApps get() = this == SectionType.APPS || this == SectionType.FREE

/**
 * One row of the home screen. [apps] holds package names, in the user's order;
 * [opts] the block's settings (clock size, which streaming services...).
 */
class Section(
    val id: String,
    val type: SectionType,
    /** Empty = the default name for its type (translated). */
    var title: String,
    val apps: MutableList<String> = ArrayList(),
    val opts: MutableMap<String, String> = HashMap(),
    /** FREE only: package -> grid cell (column, row). */
    val cells: MutableMap<String, Pair<Int, Int>> = HashMap(),
) {
    fun opt(key: String): String = opts[key] ?: DEFAULTS[type]?.get(key).orEmpty()
    fun optInt(key: String): Int = opt(key).toIntOrNull() ?: 0
    fun flag(key: String): Boolean = opt(key) == "1"

    companion object {
        /** Option keys and default values per block type. */
        val DEFAULTS = mapOf(
            // size 0-2, align 0 left / 1 center / 2 right, h24 = 24-hour clock
            SectionType.CLOCK to mapOf("size" to "1", "align" to "0", "date" to "1", "weather" to "0", "h24" to "1"),
            // width 0 compact / 1 full
            SectionType.SEARCH to mapOf("width" to "0", "align" to "0"),
            // pkgs: comma-separated streaming apps, empty = all installed; kind all/movie/tv; sort popular/top/new
            SectionType.PICKS to mapOf("pkgs" to "", "kind" to "all", "sort" to "popular"),
        )
    }
}

/**
 * The editable home screen: rows in the user's order, hidden apps and a few
 * looks. Stored as one small JSON string; everything stays on the TV.
 */
class HomeLayout(
    val sections: MutableList<Section>,
    val hidden: MutableSet<String>,
    /** 0 = small, 1 = medium, 2 = large. */
    var iconSize: Int,
    /** 0 = never, 1 = when focused, 2 = always. */
    var labels: Int,
    /** Index into [BACKGROUNDS]. */
    var background: Int,
    /** "color", "g0".."g4" (gradients), "photo" (landscape of the day) or "custom" (see Wallpapers). */
    var wallpaper: String = "color",
) {

    val backgroundColor: Int get() = BACKGROUNDS[background.mod(BACKGROUNDS.size)]

    /** The row that receives apps not placed anywhere (new installs land here). */
    val defaultApps: Section get() = sections.first { it.type.holdsApps }

    /** True when the apps live on the free desktop instead of rows. */
    val isFree: Boolean get() = sections.any { it.type == SectionType.FREE }

    /**
     * Rows -> free desktop: every app row becomes one desktop (apps keep their
     * order, row after row); cells are assigned on screen, where the width is known.
     */
    fun toFree(apps: List<AppEntry>) {
        if (isFree) return
        val ordered = arrange(apps).filter { it.first.type == SectionType.APPS }
            .flatMap { (_, list) -> list.map { it.component.packageName } }
        val at = sections.indexOfFirst { it.type == SectionType.APPS }
        sections.removeAll { it.type == SectionType.APPS }
        sections.add(at.coerceAtLeast(0), Section("free", SectionType.FREE, "", ordered.toMutableList()))
    }

    /** Free desktop -> one row, in reading order (top-left to bottom-right). */
    fun toRows() {
        val free = sections.firstOrNull { it.type == SectionType.FREE } ?: return
        val ordered = free.apps.sortedWith(
            compareBy({ free.cells[it]?.second ?: Int.MAX_VALUE }, { free.cells[it]?.first ?: Int.MAX_VALUE }),
        )
        val at = sections.indexOf(free)
        sections.remove(free)
        sections.add(at, Section("apps", SectionType.APPS, "", ordered.toMutableList()))
    }

    fun has(type: SectionType) = sections.any { it.type == type }

    /**
     * Rows with their apps resolved: the saved order first, then (default row
     * only) every other visible app alphabetically. Uninstalled apps drop out.
     */
    fun arrange(apps: List<AppEntry>): List<Pair<Section, List<AppEntry>>> {
        val byPkg = apps.associateBy { it.component.packageName }
        val placed = HashSet<String>()
        val rows = sections.map { s ->
            val list = if (s.type.holdsApps) {
                s.apps.filter { it !in hidden && placed.add(it) }.mapNotNull(byPkg::get)
            } else {
                emptyList()
            }
            s to list
        }.toMutableList()
        val rest = apps.filter { val p = it.component.packageName; p !in hidden && p !in placed }
        val i = rows.indexOfFirst { it.first === defaultApps }
        rows[i] = rows[i].first to (rows[i].second + rest)
        return rows
    }

    /** Removes [pkg] from every row (before placing it somewhere else). */
    fun unplace(pkg: String) = sections.forEach {
        it.apps.remove(pkg)
        it.cells.remove(pkg)
    }

    fun newAppsRow(title: String) =
        Section(UUID.randomUUID().toString().take(8), SectionType.APPS, title).also { sections += it }

    companion object {
        /** Tile size per [iconSize], in dp (16:9). */
        val TILE_WIDTHS = intArrayOf(112, 144, 192)

        /** Background presets: black, graphite, night blue, forest, wine. */
        val BACKGROUNDS = intArrayOf(
            0xFF000000.toInt(),
            0xFF16171B.toInt(),
            0xFF0A1424.toInt(),
            0xFF0B1A14.toInt(),
            0xFF1F0B12.toInt(),
        )

        private const val PREFS = "custom_home"
        private const val KEY = "layout"

        fun default() = HomeLayout(
            sections = mutableListOf(
                Section("clock", SectionType.CLOCK, ""),
                Section("search", SectionType.SEARCH, ""),
                // Free desktop by default: apps go anywhere, like icons on a computer.
                Section("free", SectionType.FREE, ""),
            ),
            hidden = HashSet(),
            iconSize = 1,
            labels = 0,
            background = 0,
        )

        fun load(context: Context): HomeLayout {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
                ?: return default()
            return try {
                parse(JSONObject(raw))
            } catch (_: Exception) {
                default()
            }
        }

        fun save(context: Context, layout: HomeLayout) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putString(KEY, toJson(layout).toString())
            }
        }

        private fun parse(o: JSONObject): HomeLayout {
            val sections = ArrayList<Section>()
            val arr = o.getJSONArray("sections")
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                val type = runCatching { SectionType.valueOf(s.getString("type")) }.getOrNull() ?: continue
                val apps = s.optJSONArray("apps")
                val opts = s.optJSONObject("opts")
                sections += Section(
                    id = s.getString("id"),
                    type = type,
                    title = s.optString("title"),
                    apps = (0 until (apps?.length() ?: 0)).mapTo(ArrayList()) { apps!!.getString(it) },
                    opts = opts?.keys()?.asSequence()?.associateWithTo(HashMap()) { opts.getString(it) } ?: HashMap(),
                    cells = s.optJSONObject("cells")?.let { c ->
                        c.keys().asSequence().mapNotNull { k ->
                            val xy = c.getString(k).split(',').mapNotNull(String::toIntOrNull)
                            if (xy.size == 2) k to (xy[0] to xy[1]) else null
                        }.toMap(HashMap())
                    } ?: HashMap(),
                )
            }
            // Always keep a row for apps, or new installs would have nowhere to go.
            if (sections.none { it.type.holdsApps }) sections.add(0, Section("apps", SectionType.APPS, ""))
            val hidden = o.optJSONArray("hidden")
            // v1 layouts (before the free desktop was the default): one plain app
            // row becomes the desktop, keeping its order. Done once.
            if (o.optInt("ver", 1) < 2 && sections.count { it.type == SectionType.APPS } == 1 &&
                sections.none { it.type == SectionType.FREE }
            ) {
                val row = sections.first { it.type == SectionType.APPS }
                sections[sections.indexOf(row)] = Section("free", SectionType.FREE, "", row.apps)
            }
            return HomeLayout(
                sections = sections,
                hidden = (0 until (hidden?.length() ?: 0)).mapTo(HashSet()) { hidden!!.getString(it) },
                iconSize = o.optInt("iconSize", 1).coerceIn(0, 2),
                labels = o.optInt("labels", 0).coerceIn(0, 2),
                background = o.optInt("background", 0),
                wallpaper = o.optString("wallpaper", "color"),
            )
        }

        private fun toJson(l: HomeLayout) = JSONObject()
            .put("ver", 2)
            .put(
                "sections",
                JSONArray().apply {
                    l.sections.forEach { s ->
                        put(
                            JSONObject()
                                .put("id", s.id)
                                .put("type", s.type.name)
                                .put("title", s.title)
                                .put("apps", JSONArray(s.apps))
                                .put("opts", JSONObject(s.opts as Map<*, *>))
                                .put("cells", JSONObject(s.cells.mapValues { (_, c) -> "${c.first},${c.second}" } as Map<*, *>)),
                        )
                    }
                },
            )
            .put("hidden", JSONArray(l.hidden.toList()))
            .put("iconSize", l.iconSize)
            .put("labels", l.labels)
            .put("background", l.background)
            .put("wallpaper", l.wallpaper)
    }
}
