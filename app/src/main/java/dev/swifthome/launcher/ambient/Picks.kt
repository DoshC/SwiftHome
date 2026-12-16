package dev.swifthome.launcher.ambient

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A trending movie/show and, when known, the installed app that streams it. */
data class Pick(
    val title: String,
    val year: String,
    val backdropPath: String,
    val overview: String,
    val providerName: String?,
    val providerPackage: String?,
    /** Full picture URL for non-TMDB picks (games); TMDB picks use [backdropPath]. */
    val image: String? = null,
)

/**
 * "Recommended" titles: this week's trending movies and shows from TMDB, with
 * the streaming service for the user's country (TMDB data via JustWatch).
 * Real Netflix/Prime recommendations are only readable by system launchers,
 * so this is the open alternative. Needs a free personal TMDB API key.
 */
class Picks(private val context: Context) {

    private val prefs = context.getSharedPreferences("ambient", Context.MODE_PRIVATE)

    /**
     * The user's own TMDB credential: a v4 "Read Access Token" (sent as a Bearer
     * header) or a v3 API key (sent as a query parameter). It lives only in this
     * app's private storage on the TV - never in the source code or the APK.
     */
    val apiKey: String
        get() = prefs.getString("tmdb_key", null).orEmpty().trim()

    /**
     * Titles on the installed streaming services. [only] narrows it to some apps
     * (null = all), [kind] is "all", "movie" or "tv", [sort] "popular", "top" or "new".
     */
    fun load(max: Int = 10, only: Set<String>? = null, kind: String = "all", sort: String = "popular"): List<Pick> {
        val key = apiKey
        if (key.isBlank()) return emptyList()
        val lang = Locale.getDefault().toLanguageTag()
        // Streaming catalogs are per country: prefer the detected one over the UI locale.
        val region = prefs.getString("loc_country", null)?.takeIf { it.length == 2 }
            ?: Locale.getDefault().country.ifEmpty { "US" }
        val usable: (String) -> Boolean = { installed(it) && (only == null || it in only) }
        // Only services whose TV app is installed: no cinema releases or titles you can't open.
        val services = APPS.filterValues { pkgs -> pkgs.any(usable) }.keys
        if (services.isEmpty()) return emptyList()
        // "%7C" is an encoded "|": any of these services.
        val base = "with_watch_providers=" + services.joinToString("%7C") +
            "&watch_region=$region&with_watch_monetization_types=flatrate&language=$lang"
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        fun query(type: String): String {
            val date = if (type == "movie") "primary_release_date" else "first_air_date"
            return base + "&" + when (sort) {
                "top" -> "sort_by=vote_average.desc&vote_count.gte=300"
                "new" -> "sort_by=$date.desc&$date.lte=$today&vote_count.gte=20"
                else -> "sort_by=popularity.desc"
            }
        }
        val none = JSONArray()
        val movies = if (kind == "tv") none else get(key, "/discover/movie?" + query("movie")).getJSONArray("results")
        val shows = if (kind == "movie") none else get(key, "/discover/tv?" + query("tv")).getJSONArray("results")

        // Alternate movies and shows so the shelf is mixed.
        val candidates = ArrayList<Pair<String, JSONObject>>()
        for (i in 0 until maxOf(movies.length(), shows.length())) {
            if (i < movies.length()) candidates += "movie" to movies.getJSONObject(i)
            if (i < shows.length()) candidates += "tv" to shows.getJSONObject(i)
        }

        val picks = ArrayList<Pick>()
        for ((type, r) in candidates) {
            if (picks.size >= max) break
            val backdrop = r.optString("backdrop_path").takeIf { it.isNotEmpty() && it != "null" } ?: continue
            // Double-check which installed app has it in this country.
            val provider = provider(key, type, r.getLong("id"), region, usable) ?: continue
            picks += Pick(
                title = r.optString(if (type == "movie") "title" else "name"),
                year = r.optString(if (type == "movie") "release_date" else "first_air_date").take(4),
                backdropPath = backdrop,
                overview = r.optString("overview").trim(),
                providerName = provider.first,
                providerPackage = provider.second,
            )
        }
        return picks
    }

    /** First subscription service for [region] whose TV app is installed. */
    private fun provider(
        key: String,
        type: String,
        id: Long,
        region: String,
        usable: (String) -> Boolean,
    ): Pair<String, String>? = try {
        val flat = get(key, "/$type/$id/watch/providers")
            .optJSONObject("results")?.optJSONObject(region)?.optJSONArray("flatrate")
        (0 until (flat?.length() ?: 0)).asSequence()
            .map { flat!!.getJSONObject(it) }
            .mapNotNull { p ->
                APPS[p.optInt("provider_id")]?.firstOrNull(usable)?.let { p.optString("provider_name") to it }
            }
            .firstOrNull()
    } catch (_: Exception) {
        null
    }

    /** TMDB call with either credential style. */
    private fun get(key: String, path: String) =
        if (key.contains('.')) {
            Net.json(API + path, mapOf("Authorization" to "Bearer $key"))
        } else {
            Net.json(API + path + (if ('?' in path) "&" else "?") + "api_key=$key")
        }

    /** The most popular title right now on the service behind app [pkg], in this country. */
    fun top(pkg: String): Pick? {
        val key = apiKey
        if (key.isBlank()) return null
        val ids = APPS.filterValues { pkg in it }.keys
        if (ids.isEmpty()) return null
        val lang = Locale.getDefault().toLanguageTag()
        val region = prefs.getString("loc_country", null)?.takeIf { it.length == 2 }
            ?: Locale.getDefault().country.ifEmpty { "US" }
        val filter = "with_watch_providers=" + ids.joinToString("%7C") +
            "&watch_region=$region&with_watch_monetization_types=flatrate" +
            "&sort_by=popularity.desc&language=$lang"
        // Best of the first movie and the first show, by TMDB popularity.
        return listOf("movie", "tv").mapNotNull { type ->
            val results = get(key, "/discover/$type?$filter").getJSONArray("results")
            (0 until results.length()).asSequence().map { results.getJSONObject(it) }
                .firstOrNull { it.optString("backdrop_path").let { b -> b.isNotEmpty() && b != "null" } }
                ?.let { type to it }
        }.maxByOrNull { it.second.optDouble("popularity") }?.let { (type, r) ->
            Pick(
                title = r.optString(if (type == "movie") "title" else "name"),
                year = r.optString(if (type == "movie") "release_date" else "first_air_date").take(4),
                backdropPath = r.getString("backdrop_path"),
                overview = r.optString("overview").trim(),
                providerName = null,
                providerPackage = pkg,
            )
        }
    }

    private fun installed(pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    companion object {
        private const val API = "https://api.themoviedb.org/3"
        private const val IMAGES = "https://image.tmdb.org/t/p"
        private const val TTL_MS = 6 * 60 * 60_000L

        // Shared by the screensaver and the home screen: TMDB is asked a few times a day at most.
        @Volatile private var cache: List<Pick>? = null
        @Volatile private var cachedAt = 0L

        /** Trending picks, from memory when fresh. Blocking: call from a background thread. */
        fun cached(context: Context): List<Pick> {
            cache?.takeIf { System.currentTimeMillis() - cachedAt < TTL_MS }?.let { return it }
            return Picks(context.applicationContext).load().also {
                cache = it
                cachedAt = System.currentTimeMillis()
            }
        }

        // "Your way" picture rows with their own filters: filter key -> (time, picks).
        private val filtered = ConcurrentHashMap<String, Pair<Long, List<Pick>>>()

        /** Like [cached], with the filters of [load]. Blocking: call from a background thread. */
        fun cachedFiltered(context: Context, only: Set<String>?, kind: String, sort: String, max: Int = 16): List<Pick> {
            val key = "${only?.sorted()}|$kind|$sort|$max"
            filtered[key]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.let { return it.second }
            return Picks(context.applicationContext).load(max, only, kind, sort).also {
                filtered[key] = System.currentTimeMillis() to it
            }
        }

        /** Installed streaming apps TMDB knows, as package -> app name (for the settings). */
        fun installedServices(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return APPS.values.flatten().distinct().mapNotNull { pkg ->
                try {
                    pkg to pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }.sortedBy { it.second.lowercase() }
        }

        // Most popular title per streaming app (Netflix, Prime...): package -> (time, pick).
        private val tops = ConcurrentHashMap<String, Pair<Long, Pick?>>()

        /** True for apps of a streaming service TMDB knows (Netflix, Prime Video, Disney+...). */
        fun isStreaming(pkg: String) = APPS.values.any { pkg in it }

        /** Cached [Picks.top] for app [pkg]. Blocking: call from a background thread. */
        fun topFor(context: Context, pkg: String): Pick? {
            tops[pkg]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.let { return it.second }
            val pick = try {
                Picks(context.applicationContext).top(pkg)
            } catch (_: Exception) {
                return null // offline: try again next time
            }
            tops[pkg] = System.currentTimeMillis() to pick
            return pick
        }

        /** TMDB image URL; [size] like "w300" (cards), "w780" (small card), "w1280" (full screen). */
        fun imageUrl(pick: Pick, size: String) = pick.image ?: "$IMAGES/$size${pick.backdropPath}"

        /** Opens the app streaming [pick]. Returns false when none is installed. */
        fun open(context: Context, pick: Pick): Boolean {
            val pkg = pick.providerPackage ?: return false
            val pm = context.packageManager
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return false
            return try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }

        /** TMDB provider id -> Android TV app packages for that service. */
        private val APPS = mapOf(
            8 to listOf("com.netflix.ninja"),
            9 to listOf("com.amazon.amazonvideo.livingroom"),
            119 to listOf("com.amazon.amazonvideo.livingroom"),
            337 to listOf("com.disney.disneyplus"),
            384 to listOf("com.wbd.stream", "com.hbo.hbonow"),
            1899 to listOf("com.wbd.stream", "com.hbo.hbonow"),
            350 to listOf("com.apple.atve.androidtv.appletv"),
            531 to listOf("com.cbs.ott"),
            283 to listOf("com.crunchyroll.crunchyroid"),
        )
    }
}
