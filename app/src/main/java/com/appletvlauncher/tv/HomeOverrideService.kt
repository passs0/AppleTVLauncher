package com.appletvlauncher.tv

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Keeps Google TV Launcher enabled for hardware Input/Settings keys while
 * redirecting HomeActivity immediately to AppleTVLauncher, and renders an
 * Apple TV-styled volume HUD when volume keys reach AccessibilityService.
 */
class HomeOverrideService : AccessibilityService() {

    private var wm: WindowManager? = null
    private var volumeHud: LinearLayout? = null
    private var tvVolIcon: TextView? = null
    private var tvVolPct: TextView? = null
    private var pbVol: ProgressBar? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        volumeHud?.animate()?.alpha(0f)?.setDuration(200)?.withEndAction {
            volumeHud?.visibility = View.GONE
        }?.start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evType = event?.eventType ?: return
        if (evType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            evType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()

        val action = when {
            pkg == "com.google.android.apps.tv.launcherx" && cls.contains("Dashboard", ignoreCase = true) ->
                MainActivity.ACTION_SETTINGS
            pkg == "com.google.android.apps.tv.launcherx" ->
                MainActivity.ACTION_HOME
            pkg == "com.smartdevice.dailyshortcut" ->
                MainActivity.ACTION_INPUTS
            else -> return
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_LAUNCH_ACTION, action)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        }
        startActivity(intent)
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        val ev = event ?: return false
        val code = ev.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP &&
            code != KeyEvent.KEYCODE_VOLUME_DOWN &&
            code != KeyEvent.KEYCODE_VOLUME_MUTE
        ) {
            return false
        }
        if (ev.action == KeyEvent.ACTION_DOWN) {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            when (code) {
                KeyEvent.KEYCODE_VOLUME_UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                KeyEvent.KEYCODE_VOLUME_DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                KeyEvent.KEYCODE_VOLUME_MUTE -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
            }
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val muted = am.isStreamMute(AudioManager.STREAM_MUSIC) || cur == 0
            uiHandler.post { showVolumeHud(cur, max, muted) }
        }
        return true
    }

    private fun showVolumeHud(cur: Int, max: Int, muted: Boolean) {
        val manager = wm ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager).also { wm = it }
        if (volumeHud == null) {
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(30, 18, 30, 18)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 52f
                    setColor(Color.argb(232, 24, 24, 27))
                    setStroke(2, Color.argb(55, 255, 255, 255))
                }
            }
            val icon = TextView(this).apply {
                text = "🔊"
                textSize = 15f
                setTextColor(Color.WHITE)
                setPadding(0, 0, 18, 0)
            }
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                this.max = 100
                val track = GradientDrawable().apply {
                    cornerRadius = 8f
                    setColor(Color.argb(65, 255, 255, 255))
                }
                val fill = ClipDrawable(
                    GradientDrawable().apply {
                        cornerRadius = 8f
                        setColor(Color.WHITE)
                    },
                    Gravity.START,
                    ClipDrawable.HORIZONTAL
                )
                progressDrawable = LayerDrawable(arrayOf(track, fill)).apply {
                    setId(0, android.R.id.background)
                    setId(1, android.R.id.progress)
                }
                layoutParams = LinearLayout.LayoutParams(220, 10)
            }
            val pct = TextView(this).apply {
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.argb(235, 255, 255, 255))
                setPadding(18, 0, 0, 0)
            }
            pill.addView(icon)
            pill.addView(bar)
            pill.addView(pct)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 48
                y = 44
            }
            manager.addView(pill, lp)
            volumeHud = pill
            tvVolIcon = icon
            pbVol = bar
            tvVolPct = pct
        }

        val percent = if (muted) 0 else ((cur * 100f) / max).toInt().coerceIn(0, 100)
        tvVolIcon?.text = if (muted) "🔇" else "🔊"
        pbVol?.progress = percent
        tvVolPct?.text = if (muted) "Muted" else "$percent%"

        uiHandler.removeCallbacks(hideRunnable)
        volumeHud?.animate()?.cancel()
        volumeHud?.alpha = 1f
        volumeHud?.visibility = View.VISIBLE
        uiHandler.postDelayed(hideRunnable, 1800L)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideRunnable)
        volumeHud?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        volumeHud = null
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
