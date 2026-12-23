package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.LyricFlowApp

/**
 * Unified BroadcastReceiver for Play/Pause, Previous Track, and Next Track controls
 * dispatched from the Home Screen App Widget, Live Notification, and PiP RemoteActions.
 */
class LiveLyricsControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LyricFlowApp ?: return
        val engine = app.lyricsEngine

        when (intent.action) {
            ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            ACTION_PREV_TRACK -> engine.previousTrack()
            ACTION_NEXT_TRACK -> engine.nextTrack()
            ACTION_REFRESH_LYRICS -> engine.refreshCurrentPlaybackAndLyrics()
            ACTION_STOP_LIVE_NOTIFICATION -> {
                engine.setLiveNotificationEnabled(false)
                LiveLyricsService.stop(context)
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.example.action.LYRIC_PLAY_PAUSE"
        const val ACTION_PREV_TRACK = "com.example.action.LYRIC_PREV_TRACK"
        const val ACTION_NEXT_TRACK = "com.example.action.LYRIC_NEXT_TRACK"
        const val ACTION_REFRESH_LYRICS = "com.example.action.LYRIC_REFRESH"
        const val ACTION_STOP_LIVE_NOTIFICATION = "com.example.action.STOP_LIVE_NOTIF"
    }
}
