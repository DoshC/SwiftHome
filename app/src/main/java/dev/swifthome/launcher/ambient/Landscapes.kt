package dev.swifthome.launcher.ambient

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** One full-screen landscape photo plus the credit its license requires. */
data class Landscape(val url: String, val title: String, val credit: String)

/**
 * Landscapes from Wikimedia Commons' "Featured pictures of landscapes":
 * curated, freely licensed photos, no API key. The list is cached for a day
 * and only a few downloaded photos are kept on disk.
 */
internal class Landscapes(context: Context) {

    private val dir = File(context.cacheDir, "landscapes").apply { mkdirs() }
    private val listFile = File(dir, "list.json")
    private var pool: List<Landscape> = emptyList()
    private val recent = ArrayDeque<String>()

    fun next(): Pair<Landscape, File>? {
        if (pool.isEmpty()) pool = load()
        if (pool.isEmpty()) return null
        // Avoid repeating any of the last few photos.
        val choice = pool.filter { it.url !in recent }.ifEmpty { pool }.random()
        recent.addLast(choice.url)
        if (recent.size > RECENT) recent.removeFirst()
        val file = File(dir, "p_" + Integer.toHexString(choice.url.hashCode()) + ".jpg")
        Net.cached(choice.url, file)
        trimCache(keep = file)
        return choice to file
    }

    private fun load(): List<Landscape> {
        val fresh = listFile.exists() && System.currentTimeMillis() - listFile.lastModified() < DAY_MS
        val json = if (fresh) {
            JSONArray(listFile.readText())
        } else {
            fetch().also { listFile.writeText(it.toString()) }
        }
        return (0 until json.length()).map { i ->
            json.getJSONObject(i).let { Landscape(it.getString("u"), it.getString("t"), it.getString("c")) }
        }
    }

    /** Pulls a few pages of the category and keeps only TV-shaped (roughly 16:9) photos. */
    private fun fetch(): JSONArray {
        val out = JSONArray()
        var cont: String? = null
        repeat(PAGES) {
            var url = API + "&gcmtitle=" + URLEncoder.encode(CATEGORY, "UTF-8")
            if (cont != null) url += "&gcmcontinue=" + URLEncoder.encode(cont, "UTF-8")
            val root = Net.json(url)
            val pages = root.optJSONObject("query")?.optJSONArray("pages") ?: return out
            for (i in 0 until pages.length()) toEntry(pages.getJSONObject(i))?.let(out::put)
            cont = root.optJSONObject("continue")?.optString("gcmcontinue")?.takeIf { it.isNotEmpty() }
                ?: return out
        }
        return out
    }

    private fun toEntry(page: JSONObject): JSONObject? {
        val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return null
        val w = info.optInt("thumbwidth")
        val h = info.optInt("thumbheight")
        if (h == 0 || w.toFloat() / h !in 1.4f..2.0f) return null
        val meta = info.optJSONObject("extmetadata")
        val artist = Net.plain(meta?.optJSONObject("Artist")?.optString("value").orEmpty())
        val license = meta?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
        val title = page.optString("title").removePrefix("File:").substringBeforeLast('.')
            .replace('_', ' ')
        return JSONObject()
            .put("u", info.getString("thumburl"))
            .put("t", title)
            .put("c", listOf(artist, license).filter { it.isNotBlank() }.joinToString(" · "))
    }

    private fun trimCache(keep: File) {
        val photos = dir.listFiles { f -> f.name.startsWith("p_") }?.sortedByDescending { it.lastModified() } ?: return
        photos.drop(MAX_FILES).filter { it != keep }.forEach { it.delete() }
    }

    private companion object {
        const val CATEGORY = "Category:Featured pictures of landscapes"
        const val API = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=categorymembers&gcmtype=file&gcmlimit=200" +
            "&prop=imageinfo&iiprop=url|extmetadata&iiextmetadatafilter=Artist|LicenseShortName&iiurlwidth=1920"
        const val PAGES = 3
        const val RECENT = 8
        const val MAX_FILES = 6
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
