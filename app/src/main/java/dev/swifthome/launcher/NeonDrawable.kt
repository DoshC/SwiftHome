package dev.swifthome.launcher

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

/**
 * Neon tile frame for the Gamer template. Idle: a faint static outline.
 * Focused: the tube lights up with a soft glow (a few wide translucent strokes,
 * no blur, so it stays on the GPU) and a bright spark races around the border.
 * Only the focused tile animates, so the cost is one small redraw per frame.
 */
class NeonDrawable(
    private val fill: Int,
    private val fillFocused: Int,
    private val neon: Int,
    /** Color of the spark that runs around the focused tile; null = no spark (static glow). */
    private val spark: Int?,
    private val radius: Float,
    private val stroke: Float,
    /** Outline while not focused (0 = none). */
    private val idleStroke: Int = withAlpha(neon, 0x66),
    /** The bright tube itself when focused (the glow around it uses [neon]). */
    private val core: Int = neon,
) : Drawable(), Animatable {

    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var sweep: SweepGradient? = null
    private var focused = false
    private var angle = 0f

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = LAP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidateSelf()
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        // Keep the whole glow (2.5 strokes past the tube) inside the bounds.
        val inset = stroke * GLOW_REACH
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)

        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = if (focused) fillFocused else fill
        canvas.drawRoundRect(rect, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        if (!focused) {
            if (idleStroke ushr 24 == 0) return
            paint.strokeWidth = stroke * 0.6f
            paint.color = idleStroke
            canvas.drawRoundRect(rect, radius, radius, paint)
            return
        }
        // Glow: wide faint strokes under the tube.
        for ((width, alpha) in GLOW) {
            paint.strokeWidth = stroke * width
            paint.color = withAlpha(neon, alpha)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
        paint.strokeWidth = stroke
        paint.color = core
        canvas.drawRoundRect(rect, radius, radius, paint)

        // The spark: a rotating sweep with a fading tail.
        val spark = spark ?: return
        val shader = sweep ?: SweepGradient(
            rect.centerX(),
            rect.centerY(),
            intArrayOf(0x00000000, 0x00000000, withAlpha(spark, 0x99), spark, 0xFFFFFFFF.toInt(), 0x00000000),
            floatArrayOf(0f, 0.62f, 0.85f, 0.95f, 0.985f, 1f),
        ).also { sweep = it }
        shaderMatrix.setRotate(angle, rect.centerX(), rect.centerY())
        shader.setLocalMatrix(shaderMatrix)
        paint.shader = shader
        paint.strokeWidth = stroke * 1.6f
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        sweep = null // centered on the tile: rebuild for the new size
    }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val now = state.any { it == android.R.attr.state_focused || it == android.R.attr.state_selected }
        if (now == focused) return false
        focused = now
        if (now) start() else stop()
        return true
    }

    override fun start() {
        if (spark != null && !animator.isStarted) animator.start()
    }

    override fun stop() {
        animator.cancel()
        invalidateSelf()
    }

    override fun isRunning() = animator.isRunning

    // Stop animating when the tile scrolls away or the screen is left.
    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (!visible) animator.cancel() else if (focused) start()
        return changed
    }

    // Full bounds: the view clips to this outline, and the glow must not be cut.
    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, radius + stroke * GLOW_REACH)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val LAP_MS = 2_400L
        private const val GLOW_REACH = 2.5f

        /** Glow passes: stroke width multiplier to alpha. */
        private val GLOW = listOf(5f to 0x14, 3.2f to 0x26, 2f to 0x4D)

        fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
    }
}
