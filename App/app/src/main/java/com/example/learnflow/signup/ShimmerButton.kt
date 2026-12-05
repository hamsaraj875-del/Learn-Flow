package com.example.learnflow.signup

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.appcompat.widget.AppCompatButton

/**
 * Rounded CTA button with a periodic diagonal light-shine sweep and gentle pulse.
 * All Paint, Path, Matrix, and Shader objects are pre-allocated for 60fps rendering.
 */
class ShimmerButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.buttonStyle
) : AppCompatButton(context, attrs, defStyleAttr) {

    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private val boundsRect = RectF()
    private val shineMatrix = Matrix()
    private var shineGradient: LinearGradient? = null

    private var shineOffset = -1f
    private val cornerRadiusPx = 32f * resources.displayMetrics.density

    private val shineAnimator = ValueAnimator.ofFloat(-0.6f, 1.6f).apply {
        duration = 1300L
        startDelay = 2200L
        interpolator = AccelerateDecelerateInterpolator()
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        addUpdateListener { anim ->
            shineOffset = anim.animatedValue as Float
            invalidate()
        }
    }

    private val pulseAnimator = ValueAnimator.ofFloat(1f, 1.022f).apply {
        duration = 1600L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { anim ->
            if (!isPressed) {
                val s = anim.animatedValue as Float
                scaleX = s
                scaleY = s
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

        val bandWidth = w * 0.38f
        shineGradient = LinearGradient(
            0f, 0f, bandWidth, h.toFloat() * 0.6f,
            intArrayOf(
                0x00FFFFFF,
                0x55FFFFFF,
                0x99FFFFFF.toInt(),
                0x55FFFFFF,
                0x00FFFFFF
            ),
            floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        shinePaint.shader = shineGradient
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (w <= 0f || shineGradient == null) return
        if (shineOffset in -0.55f..1.55f) {
            val saveCount = canvas.save()
            canvas.clipPath(clipPath)
            shineMatrix.setTranslate(shineOffset * w - w * 0.2f, 0f)
            shineGradient?.setLocalMatrix(shineMatrix)
            canvas.drawRect(boundsRect, shinePaint)
            canvas.restoreToCount(saveCount)
        }
    }

    fun startAnimations() {
        if (!shineAnimator.isStarted) shineAnimator.start()
        if (!pulseAnimator.isStarted) pulseAnimator.start()
    }

    fun pauseAnimations() {
        if (shineAnimator.isStarted && !shineAnimator.isPaused) shineAnimator.pause()
        if (pulseAnimator.isStarted && !pulseAnimator.isPaused) pulseAnimator.pause()
    }

    fun resumeAnimations() {
        if (shineAnimator.isPaused) shineAnimator.resume()
        if (pulseAnimator.isPaused) pulseAnimator.resume()
    }

    fun cancelAnimations() {
        shineAnimator.cancel()
        pulseAnimator.cancel()
    }

    override fun onDetachedFromWindow() {
        cancelAnimations()
        super.onDetachedFromWindow()
    }
}
