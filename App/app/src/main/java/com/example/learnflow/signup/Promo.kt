package com.example.learnflow.signup

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.learnflow.R

class Promo : AppCompatActivity() {

    private var logoPulse: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_promo)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val orbit = findViewById<OrbitView>(R.id.orbitView)
        val logo = findViewById<View>(R.id.logo)
        val chip = findViewById<View>(R.id.tvChip)
        val title = findViewById<View>(R.id.tvTitle)
        val button = findViewById<AppCompatButton>(R.id.btnGetStarted)

        // orbit: 1 = middle ring, 2 = outer ring
        // Middle ring (spins clockwise, faster)
        orbit.addOrbitItem(R.drawable.ic_3d_atom,    orbit = 1, startAngle = -60f)
        orbit.addOrbitItem(R.drawable.ic_3d_chip,    orbit = 1, startAngle = 150f)
        orbit.addOrbitItem(R.drawable.ic_3d_shield,  orbit = 1, startAngle = 250f)

        // Outer ring (spins anticlockwise, slower)
        orbit.addOrbitItem(R.drawable.ic_3d_teacher, orbit = 2, startAngle = 0f)
        orbit.addOrbitItem(R.drawable.ic_3d_search,  orbit = 2, startAngle = 60f)
        orbit.addOrbitItem(R.drawable.ic_3d_arm,     orbit = 2, startAngle = 120f)
        orbit.addOrbitItem(R.drawable.ic_3d_brain,   orbit = 2, startAngle = 190f)
        orbit.addOrbitItem(R.drawable.ic_3d_robot,   orbit = 2, startAngle = 270f)

        // Center logo pulse
        logoPulse = ObjectAnimator.ofPropertyValuesHolder(
            logo,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.1f)
        ).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }

        // Chip, title, button slide up one after another
        listOf(chip, title, button).forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = 80f
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(900L + i * 150L)
                .setDuration(600)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        // Press feedback
        button.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(250)
                        .setInterpolator(OvershootInterpolator()).start()
            }
            false
        }

        button.setOnClickListener {
            startActivity(Intent(this@Promo, SignUp::class.java))
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    override fun onDestroy() {
        logoPulse?.cancel()
        super.onDestroy()
    }
}