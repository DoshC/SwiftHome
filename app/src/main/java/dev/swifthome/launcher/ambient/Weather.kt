package dev.swifthome.launcher.ambient

import android.content.Context
import androidx.annotation.StringRes
import dev.swifthome.launcher.R
import kotlin.math.roundToInt

data class WeatherNow(val city: String, val tempC: Int, @StringRes val label: Int, val symbol: String)

/**
 * Current weather from Open-Meteo (free, no key). The approximate location
 * comes from the public IP (ipwho.is) and is cached for a day.
 */
internal class Weather(context: Context) {

    private val prefs = context.getSharedPreferences("ambient", Context.MODE_PRIVATE)

    fun now(): WeatherNow {
        val (lat, lon, city) = location()
        val cur = Net.json(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day&timezone=auto",
        ).getJSONObject("current")
        val code = cur.getInt("weather_code")
        val day = cur.optInt("is_day", 1) == 1
        val (label, symbol) = describe(code, day)
        return WeatherNow(city, cur.getDouble("temperature_2m").roundToInt(), label, symbol)
    }

    private fun location(): Triple<Double, Double, String> {
        val age = System.currentTimeMillis() - prefs.getLong("loc_time", 0)
        if (age < DAY_MS && prefs.contains("loc_lat")) {
            return Triple(
                prefs.getFloat("loc_lat", 0f).toDouble(),
                prefs.getFloat("loc_lon", 0f).toDouble(),
                prefs.getString("loc_city", "").orEmpty(),
            )
        }
        val ip = Net.json("https://ipwho.is/?fields=success,city,country_code,latitude,longitude")
        if (!ip.optBoolean("success")) throw java.io.IOException("location lookup failed")
        val lat = ip.getDouble("latitude")
        val lon = ip.getDouble("longitude")
        val city = ip.optString("city")
        prefs.edit()
            .putFloat("loc_lat", lat.toFloat())
            .putFloat("loc_lon", lon.toFloat())
            .putString("loc_city", city)
            .putString("loc_country", ip.optString("country_code")) // for streaming catalogs
            .putLong("loc_time", System.currentTimeMillis())
            .apply()
        return Triple(lat, lon, city)
    }

    /** WMO weather codes -> short label + symbol. */
    private fun describe(code: Int, day: Boolean): Pair<Int, String> = when (code) {
        0 -> R.string.weather_clear to if (day) "☀" else "☾"
        1, 2 -> R.string.weather_partly to if (day) "⛅" else "☁"
        3 -> R.string.weather_cloudy to "☁"
        45, 48 -> R.string.weather_fog to "≋"
        in 51..57 -> R.string.weather_drizzle to "☂"
        in 61..67, in 80..82 -> R.string.weather_rain to "☔"
        in 71..77, 85, 86 -> R.string.weather_snow to "❄"
        in 95..99 -> R.string.weather_storm to "⚡"
        else -> R.string.weather_cloudy to "☁"
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
