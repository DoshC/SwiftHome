package dev.swifthome.launcher.ambient

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import dev.swifthome.launcher.R
import dev.swifthome.launcher.Styles
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Drives the ambient view (layout `dream_ambient`): full-screen landscapes that
 * slowly cross-fade, a big clock with date and weather, and a glass card of
 * trending titles. Shared by the screensaver and the home screen's intro.
 *
 * Everything heavy runs on one background thread; at most two photos are held
 * in memory (RGB_565, ~4 MB each at 1080p). [stop] frees all of it.
 */
class AmbientController(private val root: View) {

    private val context: Context = root.context
    private val ui = Handler(Looper.getMainLooper())
    private var io: ExecutorService? = null

    private val photoA: ImageView = root.findViewById(R.id.photo_a)
    private val photoB: ImageView = root.findViewById(R.id.photo_b)
    private var frontIsA = true

    private var picks: List<Pick> = emptyList()
    private var pickIndex = 0

    private val nextPhoto = Runnable { loadPhoto() }
    private val nextPick = Runnable { showPick(pickIndex + 1) }
    private val refreshWeather = Runnable { loadWeather() }

    val isRunning: Boolean get() = io != null

    init {
        root.findViewById<View>(R.id.ambient_scrim).background = GradientDrawable(
            GradientDrawable.Orientation.BL_TR,
            intArrayOf(0x99000000.toInt(), 0x33000000, 0x00000000, 0x40000000),
        )
        val datePattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
        root.findViewById<TextClock>(R.id.ambient_date).apply {
            format12Hour = datePattern
            format24Hour = datePattern
        }
        root.findViewById<View>(R.id.picks_card).apply {
            background = GradientDrawable().apply {
                cornerRadius = Styles.dp(context, 18).toFloat()
                setColor(0x33FFFFFF)
            }
            clipToOutline = true
        }
        root.findViewById<View>(R.id.picks_shade).background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x00000000, 0x00000000, 0xCC000000.toInt()),
        )
    }

    fun start() {
        if (io != null) return
        io = Executors.newSingleThreadExecutor()
        loadPhoto()
        loadWeather()
        loadPicks()
    }

    fun stop() {
        ui.removeCallbacksAndMessages(null)
        io?.shutdownNow()
        io = null
        photoA.setImageDrawable(null)
        photoB.setImageDrawable(null)
        photoB.alpha = 0f
        frontIsA = true
    }

    /** LEFT/RIGHT browse titles. Returns true if the key was used. */
    fun browse(keyCode: Int): Boolean {
        if (picks.isEmpty()) return false
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> showPick(pickIndex - 1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> showPick(pickIndex + 1)
            else -> return false
        }
        return true
    }

    /** Opens the app streaming the current title. Returns true if one was opened. */
    fun openCurrentPick(): Boolean = picks.getOrNull(pickIndex)?.let { Picks.open(context, it) } ?: false

    // --- Photos -------------------------------------------------------------

    private fun loadPhoto() {
        val exec = io ?: return
        exec.execute {
            val result = try {
                Landscapes(context.applicationContext).next()?.let { (info, file) ->
                    val m = context.resources.displayMetrics
                    Net.decode(file, m.widthPixels, m.heightPixels)?.let { info to it }
                }
            } catch (_: Exception) {
                null
            }
            ui.post {
                if (io == null) return@post
                result?.let { (info, bitmap) -> crossFade(info, bitmap) }
                // Retry sooner when offline.
                ui.postDelayed(nextPhoto, if (result != null) PHOTO_MS else RETRY_MS)
            }
        }
    }

    /** photo_b sits above photo_a: fade it in or out depending on which one shows now. */
    private fun crossFade(info: Landscape, bitmap: Bitmap) {
        if (frontIsA) {
            photoB.setImageBitmap(bitmap)
            photoB.alpha = 0f
            photoB.animate().alpha(1f).setDuration(FADE_MS)
                .withEndAction { photoA.setImageDrawable(null) } // let the old photo be collected
                .start()
        } else {
            photoA.setImageBitmap(bitmap)
            photoB.animate().alpha(0f).setDuration(FADE_MS)
                .withEndAction { photoB.setImageDrawable(null) }
                .start()
        }
        frontIsA = !frontIsA
        root.findViewById<TextView>(R.id.photo_credit).text =
            if (info.credit.isBlank()) info.title
            else context.getString(R.string.photo_credit, "${info.title} — ${info.credit}")
    }

    // --- Weather ------------------------------------------------------------

    private fun loadWeather() {
        val exec = io ?: return
        exec.execute {
            val now = try {
                Weather(context.applicationContext).now()
            } catch (_: Exception) {
                null
            }
            ui.post {
                if (io == null) return@post
                root.findViewById<TextView>(R.id.ambient_weather).text = now?.let {
                    listOf("${it.symbol}  ${it.tempC}°", context.getString(it.label), it.city)
                        .filter { s -> s.isNotBlank() }.joinToString("  ·  ")
                }.orEmpty()
                ui.postDelayed(refreshWeather, WEATHER_MS)
            }
        }
    }

    // --- Trending picks -----------------------------------------------------

    private fun loadPicks() {
        val exec = io ?: return
        exec.execute {
            val list = try {
                Picks.cached(context)
            } catch (_: Exception) {
                emptyList()
            }
            ui.post {
                if (io == null) return@post
                picks = list
                if (list.isEmpty()) return@post
                buildDots(list.size)
                root.findViewById<View>(R.id.picks_column).visibility = View.VISIBLE
                showPick(0)
            }
        }
    }

    private fun showPick(index: Int) {
        if (picks.isEmpty()) return
        pickIndex = Math.floorMod(index, picks.size)
        val pick = picks[pickIndex]
        root.findViewById<TextView>(R.id.picks_name).text = pick.title
        root.findViewById<TextView>(R.id.picks_meta).text = listOfNotNull(
            pick.providerName?.let { context.getString(R.string.picks_on, it) },
            pick.year.takeIf { it.isNotBlank() },
        ).joinToString("  ·  ")
        val dots = root.findViewById<LinearLayout>(R.id.picks_dots)
        for (i in 0 until dots.childCount) dots.getChildAt(i).alpha = if (i == pickIndex) 1f else 0.35f

        val image = root.findViewById<ImageView>(R.id.picks_image)
        val exec = io ?: return
        exec.execute {
            val bmp = try {
                val url = Picks.imageUrl(pick, "w780")
                val name = "pick_" + Integer.toHexString(url.hashCode()) + ".jpg"
                Net.decode(Net.cached(url, File(context.cacheDir, name)), PICK_W, PICK_H)
            } catch (_: Exception) {
                null
            }
            ui.post {
                if (io == null || picks.getOrNull(pickIndex) != pick) return@post
                image.alpha = 0f
                image.setImageBitmap(bmp)
                image.animate().alpha(1f).setDuration(300).start()
            }
        }
        ui.removeCallbacks(nextPick)
        ui.postDelayed(nextPick, PICK_MS)
    }

    private fun buildDots(count: Int) {
        val dots = root.findViewById<LinearLayout>(R.id.picks_dots)
        dots.removeAllViews()
        val size = Styles.dp(context, 6)
        repeat(count) {
            dots.addView(
                View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(0xFFFFFFFF.toInt())
                    }
                },
                LinearLayout.LayoutParams(size, size).apply { marginStart = size / 2; marginEnd = size / 2 },
            )
        }
    }

    private companion object {
        const val PHOTO_MS = 60_000L
        const val RETRY_MS = 15_000L
        const val FADE_MS = 1_500L
        const val WEATHER_MS = 30 * 60_000L
        const val PICK_MS = 9_000L
        const val PICK_W = 800
        const val PICK_H = 450
    }
}
