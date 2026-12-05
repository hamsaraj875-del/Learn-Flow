package com.example.learnflow.signup

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.AttributeSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatTextView

/**
 * Headline TextView that reveals words sequentially with a smooth fade
 * and applies a subtle periodic shimmer sweep across the text.
 */
class PromoTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private class WordAlphaSpan(var alphaFactor: Float = 0f) : CharacterStyle(), UpdateAppearance {
        override fun updateDrawState(tp: TextPaint) {
            tp.alpha = (alphaFactor.coerceIn(0f, 1f) * 255).toInt()
        }
    }

    private val wordSpans = mutableListOf<WordAlphaSpan>()
    private var spannable: SpannableString? = null

    private var shimmerGradient: LinearGradient? = null
    private val shimmerMatrix = Matrix()
    private var shimmerProgress = -1f
    private var revealComplete = false

    private val revealAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1100L
        startDelay = 950L
        interpolator = DecelerateInterpolator()
        addUpdateListener { anim ->
            val p = anim.animatedValue as Float
            val count = wordSpans.size
            if (count > 0) {
                val window = 0.42f
                val step = (1f - window) / count.coerceAtLeast(1)
                for (i in 0 until count) {
                    val start = i * step
                    val local = ((p - start) / window).coerceIn(0f, 1f)
                    wordSpans[i].alphaFactor = local
                }
                invalidate()
            }
            if (p >= 1f && !revealComplete) {
                revealComplete = true
                startShimmerIfReady()
            }
        }
    }

    private val shimmerAnimator = ValueAnimator.ofFloat(-0.5f, 1.5f).apply {
        duration = 1800L
        startDelay = 2400L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        interpolator = LinearInterpolator()
        addUpdateListener { anim ->
            shimmerProgress = anim.animatedValue as Float
            val w = width.toFloat()
            if (w > 0f && shimmerGradient != null) {
                shimmerMatrix.setTranslate(shimmerProgress * w, 0f)
                shimmerGradient?.setLocalMatrix(shimmerMatrix)
                paint.shader = if (shimmerProgress in -0.45f..1.45f) shimmerGradient else null
                invalidate()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            val band = w * 0.45f
            shimmerGradient = LinearGradient(
                -band, 0f, 0f, h * 0.25f,
                intArrayOf(
                    Color.WHITE,
                    0xFFF8BBD0.toInt(),
                    Color.WHITE,
                    0xFFFFE0B2.toInt(),
                    Color.WHITE
                ),
                floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    fun startReveal() {
        val raw = text?.toString() ?: return
        wordSpans.clear()
        val sp = SpannableString(raw)
        var i = 0
        while (i < raw.length) {
            if (raw[i].isWhitespace()) {
                i++
                continue
            }
            var end = i
            while (end < raw.length && !raw[end].isWhitespace()) {
                end++
            }
            val span = WordAlphaSpan(0f)
            sp.setSpan(span, i, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            wordSpans.add(span)
            i = end
        }
        spannable = sp
        setText(sp, BufferType.SPANNABLE)
        revealComplete = false
        if (!revealAnimator.isStarted) {
            revealAnimator.start()
        }
    }

    private fun startShimmerIfReady() {
        if (!shimmerAnimator.isStarted) {
            shimmerAnimator.start()
        }
    }

    fun pauseAnimations() {
        if (revealAnimator.isStarted && !revealAnimator.isPaused) revealAnimator.pause()
        if (shimmerAnimator.isStarted && !shimmerAnimator.isPaused) shimmerAnimator.pause()
    }

    fun resumeAnimations() {
        if (revealAnimator.isPaused) revealAnimator.resume()
        if (shimmerAnimator.isPaused) shimmerAnimator.resume()
    }

    fun cancelAnimations() {
        revealAnimator.cancel()
        shimmerAnimator.cancel()
    }

    override fun onDetachedFromWindow() {
        cancelAnimations()
        super.onDetachedFromWindow()
    }
}
