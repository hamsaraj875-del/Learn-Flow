package com.example.learnflow.signup

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Outline
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.learnflow.R

class Promo : AppCompatActivity() {

    private lateinit var orbitView: OrbitView
    private lateinit var chipView: TextView
    private lateinit var titleView: PromoTitleView
    private lateinit var getStartedButton: ShimmerButton
    private var isExiting = false

    private val features = arrayOf(
        "AI Learning",
        "Smart Flashcards",
        "Interactive Quizzes",
        "Instant Doubt Solver",
        "PDF & Notes Chat",
        "Voice Study Tutor",
        "Progress Analytics",
        "Personalized Study Plans",
        "24/7 AI Mentor"
    )
    private var featureIndex = 0
    private val featureHandler = Handler(Looper.getMainLooper())
    private var isFeatureCycling = false

    private val featureCycleRunnable = object : Runnable {
        override fun run() {
            if (!isFeatureCycling || isExiting) return
            featureIndex = (featureIndex + 1) % features.size
            chipView.animate()
                .alpha(0f)
                .translationY(-10f)
                .setDuration(180L)
                .withEndAction {
                    if (!isFeatureCycling || isExiting) return@withEndAction
                    chipView.text = features[featureIndex]
                    chipView.translationY = 12f
                    chipView.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(240L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                .start()
            featureHandler.postDelayed(this, 2200L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_promo)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        orbitView = findViewById(R.id.orbitView)
        val logo = findViewById<View>(R.id.logo)
        chipView = findViewById(R.id.tvChip)
        titleView = findViewById(R.id.tvTitle)
        getStartedButton = findViewById(R.id.btnGetStarted)

        // Clip center app icon to a true circle and place between far (0dp) and near (10dp) icons
        logo.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        logo.clipToOutline = true
        logo.translationZ = 5f * resources.displayMetrics.density

        // Inner ring (orbit = 0, fastest clockwise, 3 revs/cycle)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_bulb,    orbit = 0, startAngle = -35f, sizeDp = 38)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_chat,    orbit = 0, startAngle = 145f, sizeDp = 38)

        // Middle ring (orbit = 1, medium clockwise, 2 revs/cycle)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_atom,    orbit = 1, startAngle = -70f, sizeDp = 46)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_chip,    orbit = 1, startAngle = 50f,  sizeDp = 46)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_shield,  orbit = 1, startAngle = 170f, sizeDp = 46)

        // Outer ring (orbit = 2, slow anticlockwise, -1 rev/cycle)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_brain,   orbit = 2, startAngle = 0f,   sizeDp = 52)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_robot,   orbit = 2, startAngle = 60f,  sizeDp = 52)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_teacher, orbit = 2, startAngle = 120f, sizeDp = 50)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_search,  orbit = 2, startAngle = 180f, sizeDp = 50)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_rocket,  orbit = 2, startAngle = 240f, sizeDp = 50)
        orbitView.addOrbitItem(R.drawable.promo_ic_3d_book,    orbit = 2, startAngle = 300f, sizeDp = 48)

        // Staggered entrance for feature chip, title, and button
        chipView.text = features[0]
        chipView.alpha = 0f
        chipView.translationY = 60f
        chipView.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(780L)
            .setDuration(550L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!isExiting) startFeatureCycling()
            }
            .start()

        titleView.translationY = 50f
        titleView.animate()
            .translationY(0f)
            .setStartDelay(950L)
            .setDuration(600L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        titleView.startReveal()

        getStartedButton.alpha = 0f
        getStartedButton.translationY = 70f
        getStartedButton.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(1200L)
            .setDuration(600L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!isExiting) getStartedButton.startAnimations()
            }
            .start()

        // Spring press feedback
        getStartedButton.setOnTouchListener { v, e ->
            if (isExiting) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(280L)
                        .setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            false
        }

        // Rush icons to center and transition cleanly to SignUp
        getStartedButton.setOnClickListener {
            if (isExiting) return@setOnClickListener
            isExiting = true
            stopFeatureCycling()
            getStartedButton.isEnabled = false
            getStartedButton.cancelAnimations()
            titleView.cancelAnimations()

            listOf(chipView, titleView, getStartedButton).forEachIndexed { idx, view ->
                view.animate()
                    .alpha(0f)
                    .translationY(36f)
                    .setStartDelay(idx * 35L)
                    .setDuration(240L)
                    .start()
            }

            orbitView.playExitAnimation {
                startActivity(Intent(this@Promo, SignUp::class.java))
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }
    }

    private fun startFeatureCycling() {
        if (isFeatureCycling) return
        isFeatureCycling = true
        featureHandler.postDelayed(featureCycleRunnable, 2200L)
    }

    private fun stopFeatureCycling() {
        isFeatureCycling = false
        featureHandler.removeCallbacks(featureCycleRunnable)
    }

    override fun onPause() {
        super.onPause()
        stopFeatureCycling()
        orbitView.pauseAnimations()
        titleView.pauseAnimations()
        getStartedButton.pauseAnimations()
    }

    override fun onResume() {
        super.onResume()
        if (!isExiting && chipView.alpha >= 1f) {
            startFeatureCycling()
        }
        orbitView.resumeAnimations()
        titleView.resumeAnimations()
        getStartedButton.resumeAnimations()
    }

    override fun onDestroy() {
        stopFeatureCycling()
        orbitView.cancelAnimations()
        titleView.cancelAnimations()
        getStartedButton.cancelAnimations()
        super.onDestroy()
    }
}
