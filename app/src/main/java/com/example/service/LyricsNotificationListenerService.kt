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
            val controller = activeController ?: return false
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
            return true
        }

        override fun skipToPrevious(): Boolean {
            val controller = activeController ?: return false
            controller.transportControls.skipToPrevious()
            return true
        }

        override fun skipToNext(): Boolean {
            val controller = activeController ?: return false
            controller.transportControls.skipToNext()
            return true
        }

        override fun seekTo(positionMs: Long): Boolean {
            val controller = activeController ?: return false
            return runCatching {
                controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
                true
            }.getOrDefault(false)
        }

        override fun requestResync(): Boolean {
            val controller = activeController ?: return false
            lastPushedTrackKey = null
            lastPushedCoverFingerprint = 0L
            pushActiveSessionState(controller)
            return true
        }
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushActiveSessionState(activeController)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushActiveSessionState(activeController)
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachBestController(controllers.orEmpty())
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val app = application as? LyricFlowApp
        app?.lyricsEngine?.updateSystemMediaConnection(true)
        app?.lyricsEngine?.registerMediaTransportBridge(transportBridge)
        setupMediaSessionMonitoring()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        detachController()
        val app = application as? LyricFlowApp
        app?.lyricsEngine?.registerMediaTransportBridge(null)
        app?.lyricsEngine?.updateSystemMediaConnection(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg == packageName) return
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
        (application as? LyricFlowApp)?.lyricsEngine?.registerMediaTransportBridge(null)
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
    }

    private fun setupMediaSessionMonitoring() {
        runCatching {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return
            mediaSessionManager = manager
            val component = ComponentName(this, LyricsNotificationListenerService::class.java)
            manager.removeOnActiveSessionsChangedListener(activeSessionsListener)
            manager.addOnActiveSessionsChangedListener(activeSessionsListener, component)
            val controllers = manager.getActiveSessions(component)
            attachBestController(controllers)
        }
    }

    private fun attachBestController(controllers: List<MediaController>) {
        val candidate = controllers
            .filter { it.packageName != packageName }
            .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull { it.packageName != packageName }

        if (candidate?.sessionToken == activeController?.sessionToken) {
            pushActiveSessionState(candidate)
            return
        }

        detachController()
        activeController = candidate
        activeController?.registerCallback(controllerCallback)
        pushActiveSessionState(activeController)
    }

    private fun detachController() {
        runCatching {
            activeController?.unregisterCallback(controllerCallback)
        }
        activeController = null
    }

    private fun pushActiveSessionState(controller: MediaController?) {
        controller ?: return
        val metadata = controller.metadata ?: return
        val playbackState = controller.playbackState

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
