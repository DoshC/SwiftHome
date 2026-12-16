package dev.swifthome.launcher.ambient

import android.content.Context
import dev.swifthome.launcher.R
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * "Games right now" shelf for the Gamer template: this week's free game on the
 * Epic Games Store and the Steam top sellers. Both are public store feeds that
 * need no key or account. Selecting a game only says where to get it;
 * nothing is opened.
 */
object Games {

    private const val TTL_MS = 3 * 60 * 60_000L
    private const val MAX = 14

    @Volatile private var cache: List<Pick>? = null
    @Volatile private var cachedAt = 0L

    /** Blocking: call from a background thread. Empty when offline. */
    fun cached(context: Context): List<Pick> {
        cache?.takeIf { System.currentTimeMillis() - cachedAt < TTL_MS }?.let { return it }
        val ctx = context.applicationContext
        val list = (safe { epicFree(ctx) } + safe { steamTop(ctx) }).take(MAX)
        if (list.isNotEmpty()) {
            cache = list
            cachedAt = System.currentTimeMillis()
        }
        return list
    }

    private inline fun safe(block: () -> List<Pick>): List<Pick> = try {
        block()
    } catch (_: Exception) {
        emptyList()
    }

    private fun country(context: Context): String =
        context.getSharedPreferences("ambient", Context.MODE_PRIVATE)
            .getString("loc_country", null)?.takeIf { it.length == 2 }
            ?: Locale.getDefault().country.ifEmpty { "US" }

    /** Steam top sellers (store hardware like the Steam Deck left out). */
    private fun steamTop(context: Context): List<Pick> {
        val cc = country(context)
        val lang = if (Locale.getDefault().language == "es") "spanish" else "english"
        val items = Net.json("https://store.steampowered.com/api/featuredcategories?cc=$cc&l=$lang")
            .getJSONObject("top_sellers").getJSONArray("items")
        val seen = HashSet<Int>()
        val out = ArrayList<Pick>()
        for (i in 0 until items.length()) {
            val it = items.getJSONObject(i)
            val id = it.optInt("id")
            val name = it.optString("name")
            val image = it.optString("header_image")
            if (!seen.add(id) || name.isBlank() || image.isBlank()) continue
            val noPrice = it.optInt("final_price") == 0 && it.optInt("original_price", 0) == 0
            if (noPrice && name.startsWith("Steam ")) continue // Deck, Frame, Machine...
            val discount = it.optInt("discount_percent")
            out += Pick(
                title = if (discount > 0) "$name · -$discount%" else name,
                year = "",
                backdropPath = "",
                overview = context.getString(R.string.games_steam_where, name),
                providerName = null,
                providerPackage = null,
                image = image,
            )
        }
        return out
    }

    /** Games given away right now on the Epic Games Store. */
    private fun epicFree(context: Context): List<Pick> {
        val cc = country(context)
        val locale = Locale.getDefault().toLanguageTag()
        val elements = Net.json(
            "https://store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions" +
                "?locale=$locale&country=$cc&allowCountries=$cc",
        ).getJSONObject("data").getJSONObject("Catalog").getJSONObject("searchStore")
            .getJSONArray("elements")
        val out = ArrayList<Pick>()
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val offer = currentFreeOffer(e) ?: continue
            val image = wideImage(e) ?: continue
            val title = e.optString("title")
            if (title.isBlank()) continue
            val until = shortDate(offer.optString("endDate"))
            out += Pick(
                title = context.getString(R.string.games_free_title, title),
                year = "",
                backdropPath = "",
                overview = if (until.isEmpty()) context.getString(R.string.games_epic_where_nodate, title)
                else context.getString(R.string.games_epic_where, title, until),
                providerName = null,
                providerPackage = null,
                image = image,
            )
        }
        return out
    }

    /** The running promotion that makes [e] free (100% off), if any. */
    private fun currentFreeOffer(e: JSONObject): JSONObject? {
        val groups = e.optJSONObject("promotions")?.optJSONArray("promotionalOffers") ?: return null
        for (g in 0 until groups.length()) {
            val offers = groups.getJSONObject(g).optJSONArray("promotionalOffers") ?: continue
            for (o in 0 until offers.length()) {
                val offer = offers.getJSONObject(o)
                if (offer.optJSONObject("discountSetting")?.optInt("discountPercentage", -1) == 0) return offer
            }
        }
        return null
    }

    private fun wideImage(e: JSONObject): String? {
        val images = e.optJSONArray("keyImages") ?: return null
        for (type in listOf("OfferImageWide", "DieselStoreFrontWide")) {
            for (i in 0 until images.length()) {
                val img = images.getJSONObject(i)
                if (img.optString("type") == type) {
                    // Epic's CDN resizes on request: no need to download a 2560 px poster.
                    val url = img.optString("url").ifBlank { null } ?: return null
                    return url + (if ('?' in url) "&" else "?") + "h=270&w=480&resize=1"
                }
            }
        }
        return null
    }

    private fun shortDate(iso: String): String = try {
        val parse = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        SimpleDateFormat("d MMM", Locale.getDefault()).format(parse.parse(iso.take(19))!!)
    } catch (_: Exception) {
        ""
    }
}
