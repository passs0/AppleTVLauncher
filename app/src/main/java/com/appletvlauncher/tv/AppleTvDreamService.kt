package com.appletvlauncher.tv

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight Apple TV-style dark Liquid Glass clock screensaver with gentle anti-burn-in drift.
 */
class AppleTvDreamService : DreamService() {

    private val handler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())

    private lateinit var clockContainer: LinearLayout
    private lateinit var tvTime: TextView
    private lateinit var tvDate: TextView
    private var driftIndex = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            tvTime.text = timeFmt.format(now)
            tvDate.text = dateFmt.format(now)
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
            clockContainer.animate()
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
            setBackgroundResource(R.drawable.bg_tvos_blurred)
        }

        clockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_status_pill)
            val padH = (36 * resources.displayMetrics.density).toInt()
            val padV = (22 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, padV)
        }

        tvTime = TextView(this).apply {
            typeface = typography.displaySemibold
            fontFeatureSettings = "tnum"
            textSize = 56f
            setTextColor(Color.parseColor("#F5FFFFFF"))
            gravity = Gravity.CENTER
            letterSpacing = -0.02f
        }

        tvDate = TextView(this).apply {
            typeface = typography.medium
            textSize = 18f
            setTextColor(Color.parseColor("#B8EBEBF5"))
            gravity = Gravity.CENTER
        }

        clockContainer.addView(tvTime)
        clockContainer.addView(tvDate)

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        root.addView(clockContainer, lp)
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
