package com.appletvlauncher.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ContinueSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.appletvlauncher.tv.UPDATE_CONTINUE") return
        val pkg = intent.getStringExtra("packageName")?.takeIf { it.isNotEmpty() } ?: return
        val title = intent.getStringExtra("title")?.takeIf { it.isNotEmpty() } ?: return
        val subtitle = intent.getStringExtra("subtitle") ?: ""
        val artUrl = intent.getStringExtra("artUrl") ?: ""
        val intentUri = intent.getStringExtra("intentUri") ?: ""

        val prefs = context.getSharedPreferences("apple_tv_launcher_prefs", Context.MODE_PRIVATE)
        val safeTitle = title.replace("|", " ").replace("\n", " ").trim()
        val safeSub = subtitle.replace("|", " ").replace("\n", " ").trim()
        val existing = prefs.getString("cached_cw_list", "") ?: ""
        val keyPrefix = "$pkg|$safeTitle|"
        val entries = existing.split("\n").filter { it.isNotBlank() && !it.startsWith(keyPrefix) }.toMutableList()
        entries.add(0, "$pkg|$safeTitle|$safeSub|false")
        val ed = prefs.edit()
            .putString("cached_cw_list", entries.take(6).joinToString("\n"))
            .putLong("cached_cw_ts_${pkg}_${safeTitle.hashCode()}", System.currentTimeMillis())
        if (artUrl.isNotEmpty()) {
            ed.putString("cached_cw_art_${pkg}_${safeTitle.hashCode()}", artUrl)
        }
        if (intentUri.isNotEmpty()) {
            ed.putString("cached_cw_intent_${pkg}_${safeTitle.hashCode()}", intentUri)
        }
        ed.apply()
    }
}
