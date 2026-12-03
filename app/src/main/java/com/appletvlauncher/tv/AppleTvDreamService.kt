package com.appletvlauncher.tv

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal Apple-style clock screensaver: just the time on a pure black canvas with gentle anti-burn-in drift.
 */
class AppleTvDreamService : DreamService() {

    private val handler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private lateinit var tvTime: TextView
    private var driftIndex = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            tvTime.text = timeFmt.format(Date())
            driftIndex = (driftIndex + 1) % 4
            val dx = when (driftIndex) {
                0 -> -40f
                1 -> 40f
                2 -> 24f
                else -> -24f
            }
            val dy = when (driftIndex) {
                0 -> -20f
                1 -> 16f
                2 -> -16f
                else -> 20f
            }
            tvTime.animate()
                .translationX(dx)
                .translationY(dy)
                .setDuration(4000)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true

        val typography = Typography(this)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        tvTime = TextView(this).apply {
            typeface = typography.displayRoundedSemibold
            fontFeatureSettings = "tnum"
            textSize = 132f
            setTextColor(Color.parseColor("#EBFFFFFF"))
            gravity = Gravity.CENTER
            letterSpacing = -0.03f
        }

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        root.addView(tvTime, lp)
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        handler.removeCallbacks(tickRunnable)
    }
}
