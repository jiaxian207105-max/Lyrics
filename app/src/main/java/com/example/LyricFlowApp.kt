package com.example

import android.app.Application
import com.example.data.LyricRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.LrcLibClient
import com.example.engine.AudioBeatPulseDetector
import com.example.engine.LyricsEngine
import com.example.service.LiveLyricsNotificationManager
import com.example.service.LiveLyricsService
import com.example.widget.LyricsAppWidgetProvider

class LyricFlowApp : Application() {

    lateinit var lyricsEngine: LyricsEngine
        private set

    lateinit var audioBeatPulseDetector: AudioBeatPulseDetector
        private set

    override fun onCreate() {
        super.onCreate()

        LiveLyricsNotificationManager.ensureChannel(this)

        val db = AppDatabase.getInstance(this)
        val repository = LyricRepository(
            lyricDao = db.lyricDao(),
            lrcLibApi = LrcLibClient.api
        )
        val preferencesRepository = PreferencesRepository(this)

        audioBeatPulseDetector = AudioBeatPulseDetector(this)

        lyricsEngine = LyricsEngine(
            appContext = this,
            repository = repository,
            preferencesRepository = preferencesRepository
        )

        lyricsEngine.registerSurfaceSyncCallback { state ->
            // Sync all 3 Home Screen Widgets (Lyrics / Vinyl / Playback Control)
            runCatching { LyricsAppWidgetProvider.updateAllWidgets(this, state) }

            // Sync Real-Time Live Notification
            if (state.preferences.liveNotificationEnabled) {
                if (LiveLyricsNotificationManager.hasNotificationPermission(this)) {
                    if (LiveLyricsService.isRunning) {
                        LiveLyricsNotificationManager.postOrUpdate(this, state)
                    } else {
                        LiveLyricsService.start(this, fallbackState = state)
                    }
                }
            } else {
                if (LiveLyricsService.isRunning) {
                    LiveLyricsService.stop(this)
                } else {
                    LiveLyricsNotificationManager.cancel(this)
                }
            }
        }

        lyricsEngine.registerNotificationTickCallback { state ->
            if (state.preferences.liveNotificationEnabled &&
                LiveLyricsService.isRunning &&
                LiveLyricsNotificationManager.hasNotificationPermission(this)
            ) {
                LiveLyricsNotificationManager.postOrUpdate(this, state)
            }
        }

        lyricsEngine.registerWidgetVinylTickCallback { state, angleDeg ->
            if (LyricsAppWidgetProvider.hasSpinningVinylWidgets(this, state)) {
                runCatching {
                    LyricsAppWidgetProvider.updateSpinningWidgets(this, state, angleDeg)
                }
            }
        }
    }
}
