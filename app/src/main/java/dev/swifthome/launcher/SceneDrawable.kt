package dev.swifthome.launcher

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Background art for the Classic (light waves), Modern (frosted glass) and
 * Gamer (neon streaks + gamepad) templates. Painted once, in software and at
 * half resolution, into one bitmap (so soft blurred glows are possible on any
 * TV); after that each frame is a single bitmap draw. ~2 MB at 1080p.
 */
class SceneDrawable(private val t: Template) : Drawable() {

    private var art: Bitmap? = null
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect()

    override fun onBoundsChange(bounds: Rect) {
        art?.recycle()
        art = null
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val bmp = art ?: render(b.width() / SCALE, b.height() / SCALE).also { art = it }
        dst.set(b)
        canvas.drawBitmap(bmp, null, dst, blit)
    }

    private fun render(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val W = w.toFloat()
        val H = h.toFloat()
        p.shader = LinearGradient(0f, 0f, W * 0.3f, H, t.background, t.backgroundEnd, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        when (t.scene) {
            Scene.WAVES -> waves(c, p, W, H)
            Scene.GLASS -> glass(c, p, W, H)
            Scene.NEON -> neon(c, p, W, H)
            Scene.NONE -> Unit
        }
        return bmp
    }

    private fun glow(c: Canvas, p: Paint, x: Float, y: Float, r: Float, color: Int) {
        p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        c.drawCircle(x, y, r, p)
        p.shader = null
    }

    /** A light tube: a wide blurred stroke under a thin bright one. */
    private fun tube(c: Canvas, p: Paint, path: Path, color: Int, width: Float, core: Int = color) {
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.maskFilter = BlurMaskFilter(width * 3f, BlurMaskFilter.Blur.NORMAL)
        p.strokeWidth = width * 3f
        p.color = (color and 0x00FFFFFF) or (0x99 shl 24)
        c.drawPath(path, p)
        p.maskFilter = BlurMaskFilter(width, BlurMaskFilter.Blur.NORMAL)
        p.strokeWidth = width * 1.4f
        p.color = color
        c.drawPath(path, p)
        p.maskFilter = null
        p.strokeWidth = width * 0.45f
        p.color = core
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private fun waves(c: Canvas, p: Paint, W: Float, H: Float) {
        glow(c, p, W * 0.12f, -H * 0.1f, W * 0.55f, 0x553A6BFF)
        glow(c, p, W * 0.92f, H * 1.05f, W * 0.6f, 0x66205CFF)
        glow(c, p, W * 0.5f, H * 1.1f, W * 0.5f, 0x33102A8A)
        val s = H / 540f
        // Flowing ribbons along the bottom, fading as they stack up.
        for (i in 0 until 5) {
            val dy = i * H * 0.03f
            val path = Path().apply {
                moveTo(-W * 0.05f, H * 0.80f + dy)
                cubicTo(W * 0.30f, H * 1.02f + dy, W * 0.62f, H * 0.52f + dy, W * 1.05f, H * 0.66f + dy)
            }
            val alpha = 0xE0 - i * 0x28
            tube(c, p, path, (0x3D7BFF) or (alpha shl 24), (2.2f - i * 0.3f) * s, (0xBFD6FF) or (alpha shl 24))
        }
        // A softer swoosh in the top-left corner.
        for (i in 0 until 3) {
            val d = i * W * 0.02f
            val path = Path().apply {
                moveTo(-W * 0.02f, H * 0.42f + d)
                cubicTo(W * 0.10f, H * 0.18f + d, W * 0.22f, H * 0.05f + d, W * 0.42f - d, -H * 0.02f)
            }
            tube(c, p, path, 0x2F64FF or ((0x88 - i * 0x22) shl 24), 1.4f * s, 0x99A8C4FF.toInt())
        }
    }

    private fun glass(c: Canvas, p: Paint, W: Float, H: Float) {
        glow(c, p, W * 0.22f, H * 0.05f, W * 0.65f, 0x1FFFFFFF)
        glow(c, p, W * 0.85f, H * 0.9f, W * 0.55f, 0x2A5A7CFF)
        // A diagonal sheen, like light across a pane of glass.
        p.shader = LinearGradient(W * 0.35f, 0f, W * 0.65f, H, intArrayOf(0x00FFFFFF, 0x0DFFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        val band = Path().apply {
            moveTo(W * 0.38f, 0f)
            lineTo(W * 0.62f, 0f)
            lineTo(W * 0.42f, H)
            lineTo(W * 0.18f, H)
            close()
        }
        c.drawPath(band, p)
        p.shader = LinearGradient(0f, H * 0.6f, 0f, H, 0x00000000, 0x55000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, H * 0.6f, W, H, p)
        p.shader = null
    }

    private fun neon(c: Canvas, p: Paint, W: Float, H: Float) {
        val s = H / 540f
        glow(c, p, W * 0.18f, H * 0.05f, W * 0.5f, 0x551A4BFF)
        glow(c, p, W * 0.9f, H * 0.95f, W * 0.5f, 0x55FF2BD6)
        glow(c, p, W * 0.72f, H * 0.36f, W * 0.3f, 0x33602BFF)
        fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int, width: Float) =
            tube(c, p, Path().apply { moveTo(x0, y0); lineTo(x1, y1) }, color, width * s, 0xFFFFFFFF.toInt() and (color or 0x00FFFFFF))
        // Streaks of light cutting across the screen.
        line(W * 0.08f, -H * 0.05f, W * 0.60f, H * 0.62f, 0xFF00E5FF.toInt(), 2.4f)
        line(W * 0.15f, -H * 0.05f, W * 0.66f, H * 0.58f, 0xAA2F6BFF.toInt(), 1.3f)
        line(W * 0.03f, H * 0.12f, W * 0.40f, H * 0.62f, 0x7700B3FF, 1f)
        line(W * 0.68f, H * 1.02f, W * 1.04f, H * 0.52f, 0xFFFF2BD6.toInt(), 2.4f)
        line(W * 0.80f, H * 1.02f, W * 1.04f, H * 0.70f, 0xAAB026FF.toInt(), 1.4f)
        line(W * 1.02f, H * 0.02f, W * 0.84f, H * 0.30f, 0x99B026FF.toInt(), 1.2f)
        gamepad(c, p, W * 0.70f, H * 0.36f, W * 0.24f, s)
        // Neon frame along the bottom, stepping down in the middle.
        val frame = Path().apply {
            moveTo(-W * 0.01f, H * 0.89f)
            lineTo(W * 0.10f, H * 0.89f)
            lineTo(W * 0.14f, H * 0.95f)
            lineTo(W * 0.86f, H * 0.95f)
            lineTo(W * 0.90f, H * 0.89f)
            lineTo(W * 1.01f, H * 0.89f)
        }
        tube(c, p, frame, 0xFFD62BFF.toInt(), 2f * s, 0xFFFFC8F5.toInt())
    }

    /** A gamepad outline in neon, cyan fading to magenta. */
    private fun gamepad(c: Canvas, p: Paint, cx: Float, cy: Float, cw: Float, s: Float) {
        val ch = cw * 0.62f
        val body = Path().apply {
            addRoundRect(RectF(cx - cw * 0.40f, cy - ch * 0.46f, cx + cw * 0.40f, cy + ch * 0.16f), ch * 0.30f, ch * 0.30f, Path.Direction.CW)
        }
        fun grip(sign: Float) = Path().apply {
            addOval(RectF(-cw * 0.13f, -ch * 0.40f, cw * 0.13f, ch * 0.40f), Path.Direction.CW)
            transform(Matrix().apply { postRotate(sign * -24f); postTranslate(cx + sign * cw * 0.31f, cy + ch * 0.14f) })
        }
        body.op(grip(-1f), Path.Op.UNION)
        body.op(grip(1f), Path.Op.UNION)
        p.style = Paint.Style.FILL
        p.color = 0xB30B0820.toInt()
        c.drawPath(body, p)

        val shader = LinearGradient(cx - cw / 2, cy, cx + cw / 2, cy, 0xFF00E5FF.toInt(), 0xFFFF2BD6.toInt(), Shader.TileMode.CLAMP)
        fun neonPath(path: Path, width: Float) {
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            p.strokeCap = Paint.Cap.ROUND
            p.color = 0xFFFFFFFF.toInt()
            p.shader = shader
            p.maskFilter = BlurMaskFilter(width * 3f, BlurMaskFilter.Blur.NORMAL)
            p.strokeWidth = width * 3f
            p.alpha = 0x99
            c.drawPath(path, p)
            p.maskFilter = null
            p.alpha = 0xFF
            p.strokeWidth = width
            c.drawPath(path, p)
            p.shader = null
            p.style = Paint.Style.FILL
        }
        neonPath(body, 2f * s)

        val u = cw * 0.045f
        // D-pad.
        val dx = cx - cw * 0.22f
        val dy = cy - ch * 0.14f
        val dpad = Path().apply {
            addRoundRect(RectF(dx - u * 1.6f, dy - u * 0.5f, dx + u * 1.6f, dy + u * 0.5f), u * 0.2f, u * 0.2f, Path.Direction.CW)
            op(Path().apply { addRoundRect(RectF(dx - u * 0.5f, dy - u * 1.6f, dx + u * 0.5f, dy + u * 1.6f), u * 0.2f, u * 0.2f, Path.Direction.CW) }, Path.Op.UNION)
        }
        neonPath(dpad, 1.4f * s)
        // Face buttons.
        val bx = cx + cw * 0.22f
        val buttons = Path().apply {
            for ((ox, oy) in listOf(0f to -1f, 1f to 0f, 0f to 1f, -1f to 0f)) {
                addCircle(bx + ox * u * 1.25f, dy + oy * u * 1.25f, u * 0.48f, Path.Direction.CW)
            }
        }
        neonPath(buttons, 1.4f * s)
        // Thumbsticks.
        val sticks = Path().apply {
            addCircle(cx - cw * 0.10f, cy + ch * 0.06f, u * 1.15f, Path.Direction.CW)
            addCircle(cx + cw * 0.10f, cy + ch * 0.06f, u * 1.15f, Path.Direction.CW)
        }
        neonPath(sticks, 1.4f * s)
    }

    override fun setAlpha(alpha: Int) {
        blit.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        blit.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE

    private companion object {
        const val SCALE = 2
    }
}
