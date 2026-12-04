package com.appletvlauncher.tv

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal Apple-style clock screensaver: just the centered time on a pure black canvas.
 */
class AppleTvDreamService : DreamService() {

    private val handler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private lateinit var tvTime: TextView

    private val tickRunnable = object : Runnable {
        override fun run() {
            tvTime.text = timeFmt.format(Date())
            handler.postDelayed(this, 15_000L)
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
