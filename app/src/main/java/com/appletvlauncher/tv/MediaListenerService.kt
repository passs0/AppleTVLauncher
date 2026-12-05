package com.appletvlauncher.tv

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService

/**
 * Listens to active MediaSessions in real time so Continue Watching captures
 * playback (including live/transient sessions like Disney+) before apps deactivate them.
 */
class MediaListenerService : NotificationListenerService() {

    private var listenerRegistered = false
    private val tracked = mutableMapOf<String, MediaController.Callback>()
    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        handleControllers(controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        registerSessionListener()
    }

    override fun onCreate() {
        super.onCreate()
        registerSessionListener()
    }

    private fun registerSessionListener() {
        if (listenerRegistered) return
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val cn = ComponentName(this, MediaListenerService::class.java)
            msm.addOnActiveSessionsChangedListener(sessionListener, cn)
            listenerRegistered = true
            handleControllers(msm.getActiveSessions(cn))
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun handleControllers(controllers: List<MediaController>) {
        val repo = AppRepository(applicationContext)
        for (c in controllers) {
            val pkg = c.packageName ?: continue
            if (pkg == packageName) continue
            repo.recordSessionController(c)
            if (!tracked.containsKey(pkg)) {
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        repo.recordSessionController(c)
                    }
                }
                tracked[pkg] = cb
                c.registerCallback(cb)
            }
        }
    }

    override fun onDestroy() {
        if (listenerRegistered) {
            try {
                val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                msm?.removeOnActiveSessionsChangedListener(sessionListener)
            } catch (_: Exception) {
            }
            listenerRegistered = false
        }
        super.onDestroy()
    }
}
