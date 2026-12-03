package com.appletvlauncher.tv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Keeps Google TV Launcher enabled for hardware Input/Settings keys while
 * redirecting HomeActivity immediately to AppleTVLauncher.
 */
class HomeOverrideService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return

        val action = when {
            pkg == "com.google.android.apps.tv.launcherx" && cls.contains("HomeActivity") ->
                MainActivity.ACTION_HOME
            pkg == "com.google.android.apps.tv.launcherx" && cls.contains("Dashboard") ->
                MainActivity.ACTION_SETTINGS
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

    override fun onInterrupt() {}
}
