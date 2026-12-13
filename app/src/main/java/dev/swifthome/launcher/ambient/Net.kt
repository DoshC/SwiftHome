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
        if (file.length() > 0) return file
        val tmp = File(file.parentFile, file.name + ".part")
        tmp.writeBytes(bytes(url))
        tmp.renameTo(file)
        return file
    }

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
        return BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            },
        )
    }

    /** Strips the HTML Wikimedia puts in author names. */
    fun plain(html: String): String =
        html.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").trim()
}
