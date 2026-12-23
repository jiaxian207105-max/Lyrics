package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.LyricFlowApp
import com.example.data.remote.CoverArtFetcher
import com.example.engine.MediaTransportBridge

/**
 * Listens to active Android MediaSessions (Spotify, YouTube Music, Apple Music, etc.)
 * once the user grants Notification Access:
 * - Extracts live track metadata, playback position, and album cover art (from both
 *   MediaMetadata AND the active media app's notification large icon as fallback).
 * - Bridges Play/Pause, Previous Track, and Next Track commands directly back to the
 *   active system music player.
 */
class LyricsNotificationListenerService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var lastPushedTrackKey: String? = null
    private var lastPushedCoverFingerprint: Long = 0L
    private var lastPushedArtUri: String? = null
    private val artUriOwnerTrackMap = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 24
    }

    private val transportBridge = object : MediaTransportBridge {
        override fun togglePlayPause(): Boolean {
            val controller = resolveFreshController() ?: return false
            val pbState = controller.playbackState ?: return false
            if (!supportsTransportAction(pbState.state, pbState.actions, TransportCommand.PLAY_PAUSE)) {
                return false
            }
            return runCatching {
                if (pbState.state == PlaybackState.STATE_PLAYING) {
                    controller.transportControls.pause()
                } else {
                    controller.transportControls.play()
                }
                true
            }.getOrDefault(false)
        }

        override fun skipToPrevious(): Boolean {
            val controller = resolveFreshController() ?: return false
            val pbState = controller.playbackState ?: return false
            if (!supportsTransportAction(pbState.state, pbState.actions, TransportCommand.SKIP_PREVIOUS)) {
                return false
            }
            return runCatching {
                controller.transportControls.skipToPrevious()
                true
            }.getOrDefault(false)
        }

        override fun skipToNext(): Boolean {
            val controller = resolveFreshController() ?: return false
            val pbState = controller.playbackState ?: return false
            if (!supportsTransportAction(pbState.state, pbState.actions, TransportCommand.SKIP_NEXT)) {
                return false
            }
            return runCatching {
                controller.transportControls.skipToNext()
                true
            }.getOrDefault(false)
        }

        override fun seekTo(positionMs: Long): Boolean {
            val controller = resolveFreshController() ?: return false
            val pbState = controller.playbackState ?: return false
            if (!supportsTransportAction(pbState.state, pbState.actions, TransportCommand.SEEK_TO)) {
                return false
            }
            return runCatching {
                controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
                true
            }.getOrDefault(false)
        }

        override fun requestResync(): Boolean {
            val controller = resolveFreshController() ?: return false
            lastPushedTrackKey = null
            lastPushedCoverFingerprint = 0L
            pushActiveSessionState(controller)
            return true
        }

        override fun activeSessionPackageName(): String? {
            return activeController?.packageName
        }
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushActiveSessionState(activeController)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushActiveSessionState(activeController, overridePlaybackState = state)
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachBestController(controllers.orEmpty())
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        ensureBridgeRegistered()
        setupMediaSessionMonitoring()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        detachController()
        val app = application as? LyricFlowApp
        app?.lyricsEngine?.updateControlledSessionPackage(null)
        app?.lyricsEngine?.registerMediaTransportBridge(null)
        app?.lyricsEngine?.updateSystemMediaConnection(false)
        runCatching {
            requestRebind(ComponentName(this, LyricsNotificationListenerService::class.java))
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg == packageName) return
        ensureBridgeRegistered()
        if (activeController == null) {
            setupMediaSessionMonitoring()
        } else if (pkg == activeController?.packageName) {
            // Re-push in case album art largeIcon arrived asynchronously in the notification
            pushActiveSessionState(activeController)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        detachController()
        val app = application as? LyricFlowApp
        app?.lyricsEngine?.updateControlledSessionPackage(null)
        app?.lyricsEngine?.registerMediaTransportBridge(null)
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
    }

    private fun ensureBridgeRegistered() {
        val app = application as? LyricFlowApp ?: return
        app.lyricsEngine.updateSystemMediaConnection(true)
        app.lyricsEngine.registerMediaTransportBridge(transportBridge)
    }

    private fun setupMediaSessionMonitoring() {
        ensureBridgeRegistered()
        runCatching {
            val manager = mediaSessionManager
                ?: (getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager)
                ?: return
            mediaSessionManager = manager
            val component = ComponentName(this, LyricsNotificationListenerService::class.java)
            runCatching { manager.removeOnActiveSessionsChangedListener(activeSessionsListener) }
            manager.addOnActiveSessionsChangedListener(activeSessionsListener, component)
            val controllers = manager.getActiveSessions(component)
            attachBestController(controllers)
        }
    }

    /**
     * Re-queries MediaSessionManager.getActiveSessions before every transport command so stale
     * or null cached controllers never silently drop play/pause, skip, or seek actions.
     */
    private fun resolveFreshController(): MediaController? {
        ensureBridgeRegistered()
        val refreshed = runCatching {
            val manager = mediaSessionManager
                ?: (getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager)
                ?: return@runCatching null
            mediaSessionManager = manager
            val component = ComponentName(this, LyricsNotificationListenerService::class.java)
            val controllers = manager.getActiveSessions(component)
            val best = pickBestController(controllers, packageName)
            if (best == null) {
                detachController()
            } else if (best.sessionToken != activeController?.sessionToken) {
                detachController()
                activeController = best
                runCatching { best.registerCallback(controllerCallback) }
            }
            activeController
        }.getOrNull() ?: activeController

        (application as? LyricFlowApp)?.lyricsEngine?.updateControlledSessionPackage(refreshed?.packageName)
        return refreshed
    }

    private fun attachBestController(controllers: List<MediaController>) {
        val candidate = pickBestController(controllers, packageName)

        if (candidate?.sessionToken == activeController?.sessionToken) {
            (application as? LyricFlowApp)?.lyricsEngine?.updateControlledSessionPackage(candidate?.packageName)
            pushActiveSessionState(candidate)
            return
        }

        detachController()
        activeController = candidate
        activeController?.let { runCatching { it.registerCallback(controllerCallback) } }
        (application as? LyricFlowApp)?.lyricsEngine?.updateControlledSessionPackage(activeController?.packageName)
        pushActiveSessionState(activeController)
    }

    private fun detachController() {
        runCatching {
            activeController?.unregisterCallback(controllerCallback)
        }
        activeController = null
    }

    private fun pushActiveSessionState(
        controller: MediaController?,
        overridePlaybackState: PlaybackState? = null
    ) {
        controller ?: return
        val metadata = controller.metadata ?: return
        val playbackState = overridePlaybackState ?: controller.playbackState

        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (title.isBlank()) return
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val rawPosition = playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
        val speed = playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        val lastPosUpdateElapsed = playbackState?.lastPositionUpdateTime ?: 0L
        val position = if (isPlaying && lastPosUpdateElapsed > 0L) {
            val elapsedDelta = (android.os.SystemClock.elapsedRealtime() - lastPosUpdateElapsed).coerceAtLeast(0L)
            val interpolated = rawPosition + (elapsedDelta * speed).toLong()
            if (duration > 0L) interpolated.coerceIn(0L, duration) else interpolated
        } else {
            rawPosition
        }

        val trackKey = CoverArtFetcher.cacheKeyOf(title, artist)
        val isNewTrack = lastPushedTrackKey != null && lastPushedTrackKey != trackKey

        // Extract album cover from MediaMetadata bitmaps, URIs, OR a title-matching notification large icon
        val metadataBitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val rawBitmap = metadataBitmap
            ?: extractCoverFromActiveNotification(controller.packageName, title)

        val rawArtUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)

        val incomingFingerprint = CoverArtFetcher.computeVisualFingerprint(rawBitmap)
        val isPlaceholder = CoverArtFetcher.isLikelyPlaceholderArtwork(rawBitmap)
        val isStaleFingerprint = isNewTrack && incomingFingerprint != 0L && incomingFingerprint == lastPushedCoverFingerprint
        val isMatchesOtherTrack = rawBitmap != null && CoverArtFetcher.isSignatureMatchingOtherTrack(trackKey, rawBitmap)
        val existingUriOwner = rawArtUri?.takeIf { it.isNotBlank() }?.let { artUriOwnerTrackMap[it] }
        val isStaleUri = (isNewTrack && !rawArtUri.isNullOrBlank() && rawArtUri == lastPushedArtUri) ||
            (existingUriOwner != null && existingUriOwner != trackKey)

        val safeBitmap = if (isStaleFingerprint || isPlaceholder || isMatchesOtherTrack) null else rawBitmap
        val safeArtUri = if (isStaleUri) null else rawArtUri

        lastPushedTrackKey = trackKey
        if (safeBitmap != null && incomingFingerprint != 0L) {
            lastPushedCoverFingerprint = incomingFingerprint
            CoverArtFetcher.rememberTrackSignature(trackKey, safeBitmap)
        } else if (isNewTrack) {
            // Reset until fresh bitmap arrives for the new track
            lastPushedCoverFingerprint = 0L
        }
        if (!safeArtUri.isNullOrBlank()) {
            lastPushedArtUri = safeArtUri
            artUriOwnerTrackMap[safeArtUri] = trackKey
        } else if (isNewTrack) {
            lastPushedArtUri = null
        }

        val app = application as? LyricFlowApp ?: return
        app.lyricsEngine.updateControlledSessionPackage(controller.packageName)
        app.lyricsEngine.onSystemMediaUpdated(
            packageName = controller.packageName,
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            positionMs = position,
            isPlaying = isPlaying,
            playbackSpeed = speed,
            coverBitmap = safeBitmap,
            coverUri = safeArtUri,
            fallbackCoverBitmap = rawBitmap?.takeIf { !it.isRecycled && !isPlaceholder },
            fallbackCoverUri = rawArtUri?.takeIf { it.isNotBlank() }
        )
    }

    private fun extractCoverFromActiveNotification(targetPackage: String, expectedTitle: String): Bitmap? {
        return runCatching {
            val active = activeNotifications ?: return@runCatching null
            val normExpected = expectedTitle.trim().lowercase()
            val mediaSbn = active.firstOrNull { sbn ->
                if (sbn.packageName != targetPackage || sbn.notification.getLargeIcon() == null) return@firstOrNull false
                val notifTitle = sbn.notification.extras
                    ?.getCharSequence(Notification.EXTRA_TITLE)
                    ?.toString()
                    ?.trim()
                    ?.lowercase()
                    .orEmpty()
                // Only borrow the notification largeIcon when its title matches the current track
                // so a lagged previous/next track notification never poisons the new song's cover art.
                notifTitle.isNotEmpty() && (
                    notifTitle == normExpected ||
                        notifTitle.contains(normExpected) ||
                        normExpected.contains(notifTitle)
                    )
            } ?: return@runCatching null

            val icon = mediaSbn.notification.getLargeIcon() ?: return@runCatching null
            val drawable = icon.loadDrawable(this) ?: return@runCatching null
            drawableToBitmap(drawable)
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return drawable.bitmap
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 256
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 256
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    companion object {
        enum class TransportCommand {
            PLAY_PAUSE,
            SKIP_PREVIOUS,
            SKIP_NEXT,
            SEEK_TO
        }

        data class MediaSessionCandidate(
            val packageName: String,
            val playbackState: Int?
        )

        /**
         * Selects the best external media session index:
         * 1. Excludes our own packageName
         * 2. Prefers STATE_PLAYING
         * 3. Next prefers STATE_BUFFERING
         * 4. Falls back to the first remaining external session
         */
        fun selectBestSessionIndex(
            candidates: List<MediaSessionCandidate>,
            ownPackageName: String
        ): Int {
            val external = candidates.withIndex().filter { it.value.packageName != ownPackageName }
            if (external.isEmpty()) return -1
            return external.firstOrNull { it.value.playbackState == PlaybackState.STATE_PLAYING }?.index
                ?: external.firstOrNull { it.value.playbackState == PlaybackState.STATE_BUFFERING }?.index
                ?: external.first().index
        }

        internal fun pickBestController(
            controllers: List<MediaController>,
            ownPackageName: String
        ): MediaController? {
            if (controllers.isEmpty()) return null
            val idx = selectBestSessionIndex(
                candidates = controllers.map {
                    MediaSessionCandidate(
                        packageName = it.packageName.orEmpty(),
                        playbackState = it.playbackState?.state
                    )
                },
                ownPackageName = ownPackageName
            )
            return controllers.getOrNull(idx)
        }

        /**
         * Validates PlaybackState.actions bitmask before dispatching transport commands so
         * unsupported commands return false cleanly instead of silently failing as true.
         */
        fun supportsTransportAction(
            playbackState: Int?,
            actions: Long,
            command: TransportCommand
        ): Boolean {
            if (playbackState == null || actions == 0L) return false
            return when (command) {
                TransportCommand.SEEK_TO -> (actions and PlaybackState.ACTION_SEEK_TO) != 0L
                TransportCommand.SKIP_PREVIOUS -> (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
                TransportCommand.SKIP_NEXT -> (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
                TransportCommand.PLAY_PAUSE -> {
                    val requiredMask = if (playbackState == PlaybackState.STATE_PLAYING) {
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PAUSE
                    } else {
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY
                    }
                    (actions and requiredMask) != 0L
                }
            }
        }

        fun requestRebindIfEnabled(context: Context) {
            if (!isEnabled(context)) return
            runCatching {
                requestRebind(ComponentName(context, LyricsNotificationListenerService::class.java))
            }
        }

        fun isEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val componentName = ComponentName(context, LyricsNotificationListenerService::class.java)
            return enabledListeners.contains(componentName.flattenToString()) ||
                enabledListeners.contains(componentName.flattenToShortString())
        }
    }
}
