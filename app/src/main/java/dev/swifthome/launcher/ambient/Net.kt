package dev.swifthome.launcher.ambient

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Tiny HTTP helpers (HttpURLConnection + org.json from the platform): no
 * networking or image libraries, to keep the APK and RAM small.
 * Every call blocks - only use it from a background thread.
 */
internal object Net {

    // Wikimedia asks API clients for a descriptive User-Agent.
    private const val USER_AGENT = "SwiftHome/0.1 (Android TV launcher; https://github.com/DoshC/SwiftHome)"
    private const val TIMEOUT_MS = 10_000

    fun json(url: String, headers: Map<String, String> = emptyMap()): JSONObject =
        JSONObject(String(bytes(url, headers), Charsets.UTF_8))

    fun bytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code for $url")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads [url] into [file] once; later calls reuse the cached copy. */
    fun cached(url: String, file: File): File {
        if (file.length() > 0) {
            file.setLastModified(System.currentTimeMillis()) // recently used: pruned last
            return file
        }
        // Unique temp name: two threads fetching the same picture can't corrupt each other.
        val tmp = File.createTempFile(file.name, ".part", file.parentFile)
        try {
            tmp.writeBytes(bytes(url))
            if (!tmp.renameTo(file) && file.length() <= 0) throw java.io.IOException("rename failed")
        } finally {
            tmp.delete()
        }
        return file
    }

    /**
     * Keeps the picture cache small on TVs with little storage: deletes leftovers
     * of interrupted downloads, pictures unused for [MAX_AGE_MS], and then the
     * least recently used ones until the cache fits in [MAX_CACHE_BYTES].
     * Only top-level files of [dir] (the landscapes folder manages itself).
     */
    fun pruneCache(dir: File) {
        val files = dir.listFiles { f -> f.isFile && (f.name.endsWith(".jpg") || f.name.endsWith(".part")) } ?: return
        val now = System.currentTimeMillis()
        val keep = ArrayList<File>()
        for (f in files) {
            val stale = f.name.endsWith(".part") || now - f.lastModified() > MAX_AGE_MS
            if (stale) f.delete() else keep += f
        }
        var total = keep.sumOf { it.length() }
        for (f in keep.sortedBy { it.lastModified() }) {
            if (total <= MAX_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
    private const val MAX_CACHE_BYTES = 60L * 1024 * 1024

    /**
     * Decodes an image no larger than needed for [maxW]x[maxH], as RGB_565
     * (half the memory of ARGB; photos have no transparency anyway).
     */
    fun decode(file: File, maxW: Int, maxH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxW && bounds.outHeight / (sample * 2) >= maxH) sample *= 2
        // inSampleSize only halves; scale the rest of the way in the decoder so a
        // 1.9x-too-big photo doesn't stay 1.9x too big (3.6x the memory).
        val w = bounds.outWidth / sample
        val h = bounds.outHeight / sample
        val scale = maxOf(maxW.toFloat() / w, maxH.toFloat() / h) // "cover", like CENTER_CROP
        return BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
                if (scale < 0.95f) {
                    inScaled = true
                    inDensity = w
                    inTargetDensity = (w * scale).toInt().coerceAtLeast(1)
                }
            },
        )
    }

    /** Strips the HTML Wikimedia puts in author names. */
    fun plain(html: String): String =
        html.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").trim()
}
