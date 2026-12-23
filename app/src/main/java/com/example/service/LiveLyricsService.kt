package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.LyricFlowApp
import com.example.engine.LyricsPlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground service keeping the real-time synced lyrics notification alive
 * while the user navigates to other apps or locks the screen.
 */
class LiveLyricsService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LiveLyricsNotificationManager.cancel(this)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!LiveLyricsNotificationManager.hasNotificationPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value
        val notification = runCatching {
            if (state != null) {
                LiveLyricsNotificationManager.buildNotification(this, state)
            } else {
                LiveLyricsNotificationManager.buildMinimalFallbackNotification(this)
            }
        }.getOrElse {
            LiveLyricsNotificationManager.buildMinimalFallbackNotification(this)
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    LiveLyricsNotificationManager.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(LiveLyricsNotificationManager.NOTIFICATION_ID, notification)
            }
            isRunning = true
            _runningFlow.value = true
        }.onFailure {
            // Even if foreground promotion fails, still post the live notification directly
            if (state != null) {
                LiveLyricsNotificationManager.postOrUpdate(this, state)
            }
            stopSelf()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        _runningFlow.value = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        private val _runningFlow = MutableStateFlow(false)
        val runningFlow: StateFlow<Boolean> = _runningFlow.asStateFlow()

        private const val ACTION_START = "com.example.service.ACTION_START_LIVE_LYRICS"
        private const val ACTION_STOP = "com.example.service.ACTION_STOP_LIVE_LYRICS"

        fun start(context: Context, fallbackState: LyricsPlaybackState? = null) {
            if (!LiveLyricsNotificationManager.hasNotificationPermission(context)) return
            // Immediately post notification so the user sees it right away without waiting for service bind
            if (fallbackState != null) {
                LiveLyricsNotificationManager.postOrUpdate(context, fallbackState)
            }
            val intent = Intent(context, LiveLyricsService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                // On Android 12+, background startForegroundService may be restricted;
                // direct notification posting above ensures the lyrics notification still shows reliably.
                if (fallbackState != null) {
                    LiveLyricsNotificationManager.postOrUpdate(context, fallbackState)
                }
            }
        }

        fun stop(context: Context) {
            isRunning = false
            _runningFlow.value = false
            LiveLyricsNotificationManager.cancel(context)
            runCatching {
                context.stopService(Intent(context, LiveLyricsService::class.java))
            }
        }
    }
}
