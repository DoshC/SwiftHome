package dev.swifthome.launcher.custom

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.content.edit
import dev.swifthome.launcher.R
import dev.swifthome.launcher.ambient.Landscapes
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backgrounds for the "Your way" home: plain colors ([HomeLayout.BACKGROUNDS]),
 * dark gradients (drawn in code, free), a landscape photo that changes every
 * day (the screensaver's Wikimedia set) or the user's own picture.
 *
 * [HomeLayout.wallpaper] holds "color", "g0".."g4", "photo" or "custom".
 */
object Wallpapers {

    /** Dark enough for white text and icons on top. */
    private val GRADIENTS = listOf(
        intArrayOf(0xFF0B1026.toInt(), 0xFF2B1055.toInt(), 0xFF0E4D64.toInt()), // aurora
        intArrayOf(0xFF1A0B2E.toInt(), 0xFF4A1838.toInt(), 0xFF8A3A2E.toInt()), // sunset
        intArrayOf(0xFF021B2B.toInt(), 0xFF04364A.toInt(), 0xFF0A5A68.toInt()), // ocean
        intArrayOf(0xFF07160F.toInt(), 0xFF12352A.toInt(), 0xFF2A5238.toInt()), // forest
        intArrayOf(0xFF0D0D10.toInt(), 0xFF1E1F26.toInt(), 0xFF34343C.toInt()), // graphite
    )
    val GRADIENT_NAMES = intArrayOf(R.string.wp_aurora, R.string.wp_sunset, R.string.wp_ocean, R.string.wp_forest, R.string.wp_steel)

    const val PHOTO = "photo"
    const val CUSTOM = "custom"

    fun isImage(id: String) = id == PHOTO || id == CUSTOM

    /** Color or gradient for [layout]; photos get their base color under the picture. */
    fun base(layout: HomeLayout): Drawable {
        val g = layout.wallpaper.removePrefix("g").toIntOrNull()
        return if (layout.wallpaper.startsWith("g") && g != null && g in GRADIENTS.indices) {
            GradientDrawable(GradientDrawable.Orientation.TL_BR, GRADIENTS[g])
        } else {
            ColorDrawable(layout.backgroundColor)
        }
    }

    /** The user's own picture, copied into private storage. */
    fun customFile(context: Context) = File(context.filesDir, "wallpaper_custom.jpg")

    /**
     * Today's landscape: one photo per day, kept in private storage so the
     * screensaver's cache trimming cannot delete it. Blocking (may download).
     */
    fun photoOfTheDay(context: Context): File? {
        val prefs = context.getSharedPreferences("custom_home", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val file = File(context.filesDir, "wallpaper_day.jpg")
        if (prefs.getString("wp_day", null) == today && file.length() > 0) return file
        val (_, fresh) = Landscapes(context.applicationContext).next() ?: return file.takeIf { it.length() > 0 }
        fresh.copyTo(file, overwrite = true)
        prefs.edit { putString("wp_day", today) }
        return file
    }

    /** Picture for an image wallpaper, or null (offline / none chosen). Blocking. */
    fun imageFile(context: Context, layout: HomeLayout): File? = when (layout.wallpaper) {
        PHOTO -> try {
            photoOfTheDay(context)
        } catch (_: Exception) {
            null
        }
        CUSTOM -> customFile(context).takeIf { it.length() > 0 }
        else -> null
    }
}
