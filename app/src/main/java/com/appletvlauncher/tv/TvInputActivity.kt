package com.appletvlauncher.tv

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

class TvInputActivity : Activity() {

    companion object {
        const val EXTRA_INPUT_ID = "input_id"
        const val EXTRA_INPUT_LABEL = "input_label"
    }

    private lateinit var tvView: TvView
    private lateinit var badge: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideBadge = Runnable {
        badge.animate().alpha(0f).setDuration(300).withEndAction {
            badge.visibility = View.GONE
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        tvView = TvView(this)
        root.addView(
            tvView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        badge = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 40f
                setColor(Color.argb(175, 28, 28, 30))
            }
        }
        root.addView(
            badge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = 36
                marginEnd = 48
            }
        )

        setContentView(root)
        tuneFromIntent()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        tuneFromIntent()
    }

    private fun tuneFromIntent() {
        val inputId = intent.getStringExtra(EXTRA_INPUT_ID).orEmpty()
        val label = intent.getStringExtra(EXTRA_INPUT_LABEL).orEmpty().ifEmpty { "HDMI" }
        if (inputId.isEmpty()) {
            finish()
            return
        }
        badge.text = label
        badge.alpha = 1f
        badge.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideBadge)
        uiHandler.postDelayed(hideBadge, 3000L)

        tvView.setCallback(object : TvView.TvInputCallback() {
            override fun onConnectionFailed(inputId: String?) {
                badge.text = "$label · Connection failed"
                badge.alpha = 1f
                badge.visibility = View.VISIBLE
            }

            override fun onVideoUnavailable(inputId: String?, reason: Int) {
                badge.text = "$label · No signal"
                badge.alpha = 1f
                badge.visibility = View.VISIBLE
            }

            override fun onVideoAvailable(inputId: String?) {
                badge.text = label
                uiHandler.removeCallbacks(hideBadge)
                uiHandler.postDelayed(hideBadge, 2000L)
            }
        })

        val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
        tvView.tune(inputId, uri)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_HOME) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideBadge)
        try {
            tvView.reset()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
