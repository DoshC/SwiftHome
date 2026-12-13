package dev.swifthome.launcher.ambient

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A recent upload from one of the user's YouTube subscriptions. */
data class YouTubeVideo(val id: String, val title: String, val channel: String, val publishedAt: String) {
    /** 1280x720 still (falls back to 480x360 when a video has no HD thumbnail). */
    val thumbHd get() = "https://i.ytimg.com/vi/$id/maxresdefault.jpg"
    val thumbSd get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
}

/**
 * "Your content" for the YouTube tile: latest uploads from the channels the user
 * subscribes to (YouTube Data API v3, read-only). Signing in uses Google's TV
 * flow: the TV shows a short code that the user types at google.com/device.
 *
 * The OAuth client id/secret and the tokens live only in this app's private
 * storage on the TV - never in the source code or the APK.
 */
class YouTubeFeed(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("youtube", Context.MODE_PRIVATE)

    private val clientId get() = prefs.getString("client_id", null).orEmpty()
    private val clientSecret get() = prefs.getString("client_secret", null).orEmpty()

    /** The OAuth client is set up (YouTube can be connected). */
    val isConfigured get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    /** The user connected their account (the TV's Google account, or a code sign-in). */
    val isConnected get() = accountName != null || prefs.getString("refresh_token", null) != null

    /** Google account already on the TV that the user allowed SwiftHome to use. */
    private val accountName get() = prefs.getString("account_name", null)

    // --- Sign-in with the TV's own Google account (AccountManager) -----------

    /**
     * Remembers [account] and returns a token. Must run on a background thread.
     * When Google still needs the user's OK, the returned [Intent] has to be
     * started by an activity (Google's "Allow" screen), then call this again.
     */
    fun connectAccount(account: Account): Pair<String?, Intent?> {
        val result = AccountManager.get(app)
            .getAuthToken(account, ACCOUNT_SCOPE, null, false, null, null)
            .getResult(30, TimeUnit.SECONDS)
        result.getString(AccountManager.KEY_AUTHTOKEN)?.let { token ->
            prefs.edit().putString("account_name", account.name).apply()
            return token to null
        }
        @Suppress("DEPRECATION")
        return null to (result.get(AccountManager.KEY_INTENT) as? Intent)
    }

    /** Token for the remembered TV account, or null (not allowed / offline). */
    private fun accountToken(): String? {
        val name = accountName ?: return null
        val account = Account(name, GOOGLE_TYPE)
        return try {
            AccountManager.get(app).getAuthToken(account, ACCOUNT_SCOPE, null, false, null, null)
                .getResult(30, TimeUnit.SECONDS).getString(AccountManager.KEY_AUTHTOKEN)
        } catch (_: Exception) {
            null
        }
    }

    private fun invalidateAccountToken(token: String) {
        AccountManager.get(app).invalidateAuthToken(GOOGLE_TYPE, token)
    }

    // --- Sign-in (OAuth 2.0 for TVs and limited-input devices) ---------------

    data class DeviceCode(val deviceCode: String, val userCode: String, val url: String, val intervalSec: Int)

    fun startLogin(): DeviceCode {
        val r = post(
            "https://oauth2.googleapis.com/device/code",
            mapOf("client_id" to clientId, "scope" to SCOPE),
        )
        return DeviceCode(
            r.getString("device_code"),
            r.getString("user_code"),
            r.optString("verification_url", "https://www.google.com/device"),
            r.optInt("interval", 5),
        )
    }

    /** One poll: true once the user approved; false while still pending. Throws if denied/expired. */
    fun pollLogin(code: DeviceCode): Boolean {
        val r = post(
            "https://oauth2.googleapis.com/token",
            mapOf(
                "client_id" to clientId,
                "client_secret" to clientSecret,
                "device_code" to code.deviceCode,
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            ),
            allowError = true,
        )
        when (r.optString("error")) {
            "" -> {
                saveTokens(r)
                return true
            }
            "authorization_pending", "slow_down" -> return false
            else -> throw java.io.IOException(r.optString("error"))
        }
    }

    fun disconnect() {
        prefs.edit().remove("refresh_token").remove("access_token").remove("access_expiry")
            .remove("account_name").apply()
        cache.clear()
    }

    // --- Latest uploads ------------------------------------------------------

    /** Newest uploads across subscriptions (cached ~1 h). Blocking: background thread only. */
    fun latest(max: Int = 4): List<YouTubeVideo> {
        cache[KEY]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.let { return it.second.take(max) }
        if (!isConnected) return emptyList()
        var token = (if (accountName != null) accountToken() else accessToken()) ?: return emptyList()

        // Channels the user subscribes to, most active first (1 quota unit).
        val subsUrl = "$API/subscriptions?part=snippet&mine=true&maxResults=$MAX_CHANNELS&order=unread"
        val subs = try {
            get(subsUrl, token)
        } catch (e: java.io.IOException) {
            // Account tokens can go stale: drop it and ask Google for a fresh one, once.
            if (accountName == null || e.message?.contains("401") != true) throw e
            invalidateAccountToken(token)
            token = accountToken() ?: return emptyList()
            get(subsUrl, token)
        }.getJSONArray("items")
        val videos = ArrayList<YouTubeVideo>()
        for (i in 0 until subs.length()) {
            val channelId = subs.getJSONObject(i).getJSONObject("snippet")
                .getJSONObject("resourceId").optString("channelId")
            if (!channelId.startsWith("UC")) continue
            // Each channel's "uploads" playlist is UU + the rest of its id (1 unit each).
            val uploads = "UU" + channelId.substring(2)
            val items = try {
                get("$API/playlistItems?part=snippet&maxResults=1&playlistId=$uploads", token).getJSONArray("items")
            } catch (_: Exception) {
                continue
            }
            if (items.length() == 0) continue
            val s = items.getJSONObject(0).getJSONObject("snippet")
            val id = s.getJSONObject("resourceId").optString("videoId")
            if (id.isEmpty()) continue
            videos += YouTubeVideo(id, s.optString("title"), s.optString("channelTitle"), s.optString("publishedAt"))
        }
        // ISO-8601 timestamps sort correctly as text.
        // Cache them all: the YouTube tile wants a few, the "Your way" row up to a dozen.
        val result = videos.sortedByDescending { it.publishedAt }
        cache[KEY] = System.currentTimeMillis() to result
        return result.take(max)
    }

    // --- Plumbing ------------------------------------------------------------

    private fun saveTokens(r: JSONObject) {
        val e = prefs.edit()
            .putString("access_token", r.getString("access_token"))
            .putLong("access_expiry", System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000 - 60_000)
        r.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { e.putString("refresh_token", it) }
        e.apply()
    }

    private fun accessToken(): String? {
        val cached = prefs.getString("access_token", null)
        if (cached != null && System.currentTimeMillis() < prefs.getLong("access_expiry", 0)) return cached
        val refresh = prefs.getString("refresh_token", null) ?: return null
        val r = post(
            "https://oauth2.googleapis.com/token",
            mapOf(
                "client_id" to clientId,
                "client_secret" to clientSecret,
                "refresh_token" to refresh,
                "grant_type" to "refresh_token",
            ),
            allowError = true,
        )
        if (r.has("error")) {
            // Revoked or expired (test-mode apps expire after 7 days): ask to connect again.
            if (r.optString("error") == "invalid_grant") disconnect()
            return null
        }
        saveTokens(r)
        return r.getString("access_token")
    }

    private fun get(url: String, token: String) = Net.json(url, mapOf("Authorization" to "Bearer $token"))

    private fun post(url: String, form: Map<String, String>, allowError: Boolean = false): JSONObject {
        val body = form.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val ok = conn.responseCode in 200..299
            if (!ok && !allowError) throw java.io.IOException("HTTP ${conn.responseCode}")
            val stream = if (ok) conn.inputStream else conn.errorStream
            return JSONObject(stream.use { String(it.readBytes(), Charsets.UTF_8) })
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val PACKAGE = "com.google.android.youtube.tv"
        private const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
        private const val ACCOUNT_SCOPE = "oauth2:$SCOPE"
        const val GOOGLE_TYPE = "com.google"
        private const val API = "https://www.googleapis.com/youtube/v3"
        private const val MAX_CHANNELS = 15
        private const val TTL_MS = 60 * 60_000L
        private const val KEY = "latest"
        private val cache = ConcurrentHashMap<String, Pair<Long, List<YouTubeVideo>>>()

        /** Opens [video] directly in the YouTube TV app. */
        fun open(context: Context, video: YouTubeVideo): Boolean {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}"))
                .setPackage(PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}
