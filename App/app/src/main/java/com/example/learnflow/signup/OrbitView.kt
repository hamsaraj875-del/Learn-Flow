package com.example.learnflow.signup

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.Gravity
import android.view.animation.AccelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Circular orbital showcase with:
 * - 52 twinkling background particles
 * - Subtle drifting radial background glow
 * - 3 round concentric gray rings with rotating sweep gradients & soft glow trails
 * - Depth-scaled, depth-dimmed, z-ordered, upright 3D icons with floating bob and soft glow
 * - Staggered spring fly-out entrance & rush-to-center exit transition
 *
 * Zero per-frame allocations in draw/update paths for 60fps performance.
 */
class OrbitView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    // ── Tuning Constants ──────────────────────────────────────────────────────────
    private val orbitRadius = floatArrayOf(0.46f, 0.73f, 1.00f)
    // Whole revolutions per 36s cycle for a 100% seamless loop (+ clockwise, - anticlockwise)
    private val orbitSpeed = floatArrayOf(3f, 2f, -1f)
    private val cycleDurationMs = 36_000L
    private val particleCount = 52
    // ──────────────────────────────────────────────────────────────────────────────

    private class Item(
        val view: ImageView,
        val orbit: Int,
        val startAngle: Float,
        val bobPhase: Float
    ) {
        var entryProgress: Float = 0f
        var screenX: Float = 0f
        var screenY: Float = 0f
        var depthScale: Float = 1f
        var depthAlpha: Float = 1f
    }

    private class Particle(
        val nx: Float,
        val ny: Float,
        val radiusPx: Float,
        val baseAlpha: Int,
        val twinkleSpeed: Float,
        val twinklePhase: Float,
        val driftSpeed: Float,
        val color: Int
    )

    private val items = mutableListOf<Item>()
    private val entryAnimators = mutableListOf<ValueAnimator>()
    private var exitAnimator: ValueAnimator? = null

    private var phase = 0f
    private var exitFactor = 1f

    private var cx = 0f
    private var cy = 0f
    private var maxR = 0f

    // Pre-allocated drawing objects
    private val shaderMatrix = Matrix()
    private val bgGlowMatrix = Matrix()
    private val iconGlowMatrix = Matrix()

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(5.5f)
        alpha = 32
    }
    private val bgGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var ringShader: SweepGradient? = null
    private var bgGlowShader: RadialGradient? = null
    private var iconGlowShader: RadialGradient? = null
    private var iconGlowRadius = dp(30f)

    private val particles: Array<Particle> = Array(particleCount) { i ->
        val rng = Random(1337 + i * 31)
        val palette = intArrayOf(0xFFFFFFFF.toInt(), 0xFFD1D1D6.toInt(), 0xFFAEAEB2.toInt())
        Particle(
            nx = rng.nextFloat(),
            ny = rng.nextFloat(),
            radiusPx = dp(0.9f + rng.nextFloat() * 1.4f),
            baseAlpha = 40 + rng.nextInt(135),
            twinkleSpeed = 2f + rng.nextFloat() * 5f,
            twinklePhase = rng.nextFloat() * (2f * PI.toFloat()),
            driftSpeed = 0.015f + rng.nextFloat() * 0.03f,
            color = palette[i % palette.size]
        )
    }

    private val orbitAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = cycleDurationMs
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { anim ->
            phase = anim.animatedValue as Float
            updatePositions()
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
        orbit: Int,
        startAngle: Float,
        sizeDp: Int = 48
    ) {
        val sizePx = dp(sizeDp.toFloat()).toInt()
        val iv = ImageView(context).apply {
            setImageResource(res)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LayoutParams(sizePx, sizePx, Gravity.CENTER)
            alpha = 0f
            scaleX = 0.2f
            scaleY = 0.2f
        }
        addView(iv)
        val item = Item(iv, orbit.coerceIn(0, orbitRadius.lastIndex), startAngle, startAngle * 0.7f)
        items += item

        val delay = 260L + items.size * 85L
        val entryAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 720L
            startDelay = delay
            interpolator = OvershootInterpolator(1.25f)
            addUpdateListener { anim ->
                item.entryProgress = anim.animatedValue as Float
                applyItemTransform(item)
            }
        }
        entryAnimators += entryAnim
        if (isAttachedToWindow) {
            entryAnim.start()
        }
        updatePositions()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        maxR = min(w, h) / 2f - dp(26f)

        ringShader = SweepGradient(
            cx, cy,
            intArrayOf(
                0xFF98989D.toInt(),
                0xFF636366.toInt(),
                0xFF48484A.toInt(),
                0x26636366,
                0xFF98989D.toInt()
            ),
            floatArrayOf(0f, 0.28f, 0.56f, 0.80f, 1f)
        )
        ringPaint.shader = ringShader
        ringGlowPaint.shader = ringShader

        val bgRadius = min(w, h) * 0.52f
        bgGlowShader = RadialGradient(
            cx, cy, bgRadius.coerceAtLeast(1f),
            intArrayOf(0x288E8E93, 0x14636366, 0x00000000),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        bgGlowPaint.shader = bgGlowShader

        iconGlowRadius = dp(30f)
        iconGlowShader = RadialGradient(
            0f, 0f, iconGlowRadius,
            intArrayOf(0x2CFFFFFF, 0x10AEAEB2, 0x00000000),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        iconGlowPaint.shader = iconGlowShader

        updatePositions()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            super.dispatchDraw(canvas)
            return
        }

        val phaseRad = Math.toRadians(phase.toDouble())

        // 1. Subtle moving radial background glow behind center
        bgGlowShader?.let { shader ->
            val driftX = (sin(phaseRad * 2.0) * dp(18f)).toFloat()
            val driftY = (cos(phaseRad * 3.0) * dp(14f)).toFloat()
            bgGlowMatrix.setTranslate(driftX, driftY)
            shader.setLocalMatrix(bgGlowMatrix)
            canvas.drawCircle(cx + driftX, cy + driftY, min(w, h) * 0.52f, bgGlowPaint)
        }

        // 2. Floating twinkling particles
        val cycleFraction = phase / 360f
        for (p in particles) {
            val py = ((p.ny - cycleFraction * p.driftSpeed * 10f) % 1f + 1f) % 1f
            val twinkle = 0.45f + 0.55f * sin(phaseRad * p.twinkleSpeed + p.twinklePhase).toFloat()
            particlePaint.color = p.color
            particlePaint.alpha = (p.baseAlpha * twinkle * exitFactor).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.nx * w, py * h, p.radiusPx, particlePaint)
        }

        // 3. Round concentric gray rings with rotating sweep gradient & soft glow trail
        ringShader?.let { shader ->
            for (i in orbitRadius.indices) {
                val r = orbitRadius[i] * maxR
                val ringRotation = phase * (if (i % 2 == 0) 1f else -1f) + i * 80f
                shaderMatrix.setRotate(ringRotation, cx, cy)
                shader.setLocalMatrix(shaderMatrix)

                ringGlowPaint.alpha = (32 * exitFactor).toInt()
                ringPaint.alpha = (225 * exitFactor).toInt()
                canvas.drawCircle(cx, cy, r, ringGlowPaint)
                canvas.drawCircle(cx, cy, r, ringPaint)
            }
        }

        // 4. Soft glow behind each orbiting icon
        iconGlowShader?.let { shader ->
            for (item in items) {
                val alphaFactor = (item.entryProgress * item.depthAlpha * exitFactor).coerceIn(0f, 1f)
                if (alphaFactor > 0.02f) {
                    val gx = cx + item.screenX
                    val gy = cy + item.screenY
                    val scale = item.depthScale * item.entryProgress.coerceAtLeast(0.1f)
                    iconGlowMatrix.setScale(scale, scale)
                    iconGlowMatrix.postTranslate(gx, gy)
                    shader.setLocalMatrix(iconGlowMatrix)
                    iconGlowPaint.alpha = (255 * alphaFactor).toInt()
                    canvas.drawCircle(gx, gy, iconGlowRadius * scale, iconGlowPaint)
                }
            }
        }

        // 5. Children (center app icon + orbiting 3D icons)
        super.dispatchDraw(canvas)
    }

    private fun updatePositions() {
        for (item in items) {
            val r = orbitRadius[item.orbit] * maxR
            val angleRad = Math.toRadians((item.startAngle + phase * orbitSpeed[item.orbit]).toDouble())

            val bob = (sin(Math.toRadians((phase * 8.0 + item.bobPhase).toDouble())) * dp(4f)).toFloat()
            val tx = (r * cos(angleRad)).toFloat()
            val ty = (r * sin(angleRad)).toFloat() + bob

            val depth = sin(angleRad).toFloat() // -1 = top, +1 = bottom
            val depthNorm = (depth + 1f) * 0.5f

            item.screenX = tx * item.entryProgress * exitFactor
            item.screenY = ty * item.entryProgress * exitFactor
            item.depthScale = 0.80f + 0.30f * depthNorm
            item.depthAlpha = 0.62f + 0.38f * depthNorm

            applyItemTransform(item, depthNorm)
        }
    }

    private fun applyItemTransform(item: Item, depthNorm: Float = 0.5f) {
        val p = item.entryProgress
        val s = item.depthScale * (0.2f + 0.8f * p) * exitFactor
        val a = (item.depthAlpha * p * exitFactor).coerceIn(0f, 1f)

        item.view.translationX = item.screenX
        item.view.translationY = item.screenY
        item.view.scaleX = s
        item.view.scaleY = s
        item.view.alpha = a
        item.view.translationZ = depthNorm * dp(10f)
    }

    fun playExitAnimation(onComplete: () -> Unit) {
        exitAnimator?.cancel()
        exitAnimator = ValueAnimator.ofFloat(exitFactor, 0f).apply {
            duration = 360L
            interpolator = AccelerateInterpolator(1.5f)
            addUpdateListener { anim ->
                exitFactor = anim.animatedValue as Float
                updatePositions()
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onComplete()
                }
            })
            start()
        }
    }

    fun pauseAnimations() {
        if (orbitAnimator.isStarted && !orbitAnimator.isPaused) orbitAnimator.pause()
        for (a in entryAnimators) {
            if (a.isStarted && !a.isPaused) a.pause()
        }
    }

    fun resumeAnimations() {
        if (orbitAnimator.isPaused) orbitAnimator.resume()
        for (a in entryAnimators) {
            if (a.isPaused) a.resume()
        }
    }

    fun cancelAnimations() {
        orbitAnimator.cancel()
        exitAnimator?.cancel()
        for (a in entryAnimators) {
            a.cancel()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!orbitAnimator.isStarted) orbitAnimator.start()
        for (a in entryAnimators) {
            if (!a.isStarted) a.start()
        }
    }

    override fun onDetachedFromWindow() {
        cancelAnimations()
        super.onDetachedFromWindow()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
