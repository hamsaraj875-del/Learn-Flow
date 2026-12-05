package com.example.learnflow.signup

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class OrbitView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private class Item(val view: ImageView, val orbit: Int, val startAngle: Float)

    private val items = mutableListOf<Item>()

    // Ring radius as a fraction of the available radius
    private val orbitRadius = floatArrayOf(0.36f, 0.68f, 1f)

    // Revolutions per full cycle. Use whole numbers so the loop is seamless.
    // Positive = clockwise, negative = anticlockwise.
    private val orbitSpeed = floatArrayOf(0f, 2f, -1f)

    private var phase = 0f
    private var cx = 0f
    private var cy = 0f
    private var maxR = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private var ringShader: SweepGradient? = null
    private val shaderMatrix = Matrix()

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 36000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            updatePositions()
            ringShader?.let { s ->
                shaderMatrix.setRotate(phase, cx, cy)
                s.setLocalMatrix(shaderMatrix)
            }
            invalidate()
        }
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun addOrbitItem(
        @DrawableRes res: Int,
        orbit: Int,          // 1 = middle ring, 2 = outer ring
        startAngle: Float,   // degrees
        sizeDp: Int = 64
    ) {
        val iv = ImageView(context).apply {
            setImageResource(res)
            layoutParams = LayoutParams(dp(sizeDp.toFloat()).toInt(), dp(sizeDp.toFloat()).toInt(), Gravity.CENTER)
            alpha = 0f
            scaleX = 0f
            scaleY = 0f
        }
        addView(iv)
        items += Item(iv, orbit, startAngle)

        iv.animate()
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setStartDelay(300L + items.size * 120L)
            .setDuration(600)
            .setInterpolator(OvershootInterpolator())
            .start()

        updatePositions()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        maxR = min(w, h) / 2f - dp(36f)

        ringShader = SweepGradient(
            cx, cy,
            intArrayOf(
                0xFFE040FB.toInt(), // purple/pink
                0xFFFF9800.toInt(), // orange
                0x33FF9800,         // fades out
                0xFFE040FB.toInt()
            ),
            floatArrayOf(0f, 0.45f, 0.75f, 1f)
        )
        ringPaint.shader = ringShader
        updatePositions()
    }

    override fun dispatchDraw(canvas: Canvas) {
        for (r in orbitRadius) canvas.drawCircle(cx, cy, r * maxR, ringPaint)
        super.dispatchDraw(canvas) // children on top of the rings
    }

    private fun updatePositions() {
        for (item in items) {
            val r = orbitRadius[item.orbit] * maxR
            val angle = Math.toRadians((item.startAngle + phase * orbitSpeed[item.orbit]).toDouble())
            // small floating "bob" so the icons feel alive
            val bob = sin(Math.toRadians((phase * 10 + item.startAngle).toDouble())) * dp(4f)
            item.view.translationX = (r * cos(angle)).toFloat()
            item.view.translationY = (r * sin(angle) + bob).toFloat()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}