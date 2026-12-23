package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.NotificationStyleMode
import com.example.engine.LyricsPlaybackState

/**
 * Builds and updates synchronized lyrics notifications in 2 selectable categories:
 * 1. LIVE_UPDATES (預設): Android 16+ promoted Live Updates notification where the full
 *    active lyric line is passed directly to the system for native status bar scrolling.
 * 2. MEDIA (媒體通知版): Platform Notification.MediaStyle card backed by a MediaSession,
 *    displaying rich album art, timeline scrubber, and transport controls.
 */
object LiveLyricsNotificationManager {

    const val CHANNEL_ID = "live_lyrics_promoted_v3"
    private const val LEGACY_CHANNEL_1 = "live_lyrics_channel"
    private const val LEGACY_CHANNEL_2 = "live_lyrics_channel_v2"
    const val NOTIFICATION_ID = 4201

    private var mediaSession: MediaSession? = null
    private var mediaTransportListener: MediaSessionListener? = null

    interface MediaSessionListener {
        fun onPlay()
        fun onPause()
        fun onSkipToPrevious()
        fun onSkipToNext()
        fun onSeekTo(posMs: Long)
    }

    fun setMediaSessionListener(listener: MediaSessionListener?) {
        mediaTransportListener = listener
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_1) }
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_2) }

            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notif_channel_desc)
                    setShowBadge(false)
                    enableLights(false)
                    enableVibration(false)
                    setSound(null, null)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canPostPromotedNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 36) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { nm.canPostPromotedNotifications() }.getOrDefault(false)
        } else {
            hasNotificationPermission(context)
        }
    }

    fun createPromotionSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= 36) {
            Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
    }

    /**
     * Returns the full active lyric line so the Android system UI natively handles
     * marquee/scrolling in the status bar chip and ticker without app-side slicing.
     */
    fun resolveSystemScrollText(state: LyricsPlaybackState): String {
        if (state.isCurrentInstrumental) return "♪"
        return state.displayCurrentLine.trim().ifBlank { "♪" }
    }

    fun buildNotification(context: Context, state: LyricsPlaybackState): Notification {
        ensureChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPendingIntent = controlPendingIntent(context, 201, LiveLyricsControlReceiver.ACTION_PREV_TRACK)
        val playPausePendingIntent = controlPendingIntent(context, 202, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
        val nextPendingIntent = controlPendingIntent(context, 203, LiveLyricsControlReceiver.ACTION_NEXT_TRACK)

        val currentLyric = resolveSystemScrollText(state)
        val nextLyric = state.displayNextLine
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "♪" }
        val translation = state.displayCurrentTranslation
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        val trackSummary = "${state.displayTitle} · ${state.displayArtist}".trim()

        // Strictly 2-line layout on Android / One UI Live Updates & MediaStyle:
        // Line 1 (contentTitle): current lyric
        // Line 2 (contentText):  next lyric (fallback: translation -> track summary -> app name)
        // Omit subText / summaryText and keep bigBodyText single-line so no 3rd line appears.
        val secondaryLyric = when {
            !nextLyric.isNullOrBlank() -> nextLyric
            !translation.isNullOrBlank() -> translation
            else -> null
        }
        val bodyText = secondaryLyric ?: trackSummary.ifBlank {
            context.getString(R.string.app_name)
        }
        val summaryText: String? = null
        val bigBodyText = bodyText

        val playPauseIcon = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        val playPauseLabel = context.getString(
            if (state.isPlaying) R.string.notif_action_pause else R.string.notif_action_play
        )

        val coverSquare = state.coverArtBitmap
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { cropSquare(it, 256) }

        // Mode 2: Rich Media Notification Style (MediaStyle + MediaSession)
        if (state.preferences.notificationStyleMode == NotificationStyleMode.MEDIA) {
            return buildMediaStyleNotification(
                context = context,
                state = state,
                currentLyric = currentLyric,
                bodyText = bodyText,
                summaryText = null,
                coverSquare = coverSquare,
                contentPendingIntent = contentPendingIntent,
                prevPendingIntent = prevPendingIntent,
                playPausePendingIntent = playPausePendingIntent,
                nextPendingIntent = nextPendingIntent,
                playPauseIcon = playPauseIcon,
                playPauseLabel = playPauseLabel
            )
        }

        // Mode 1: Default Live Updates (Android 16+ promoted ongoing)
        // Optionally mirror synced lyrics to Bluetooth/car stereo AVRCP displays via MediaSession
        // without changing the 2-line Live Updates notification itself.
        if (state.preferences.bluetoothLyricsEnabled) {
            val session = ensureMediaSession(context.applicationContext)
            updateMediaSessionState(session, state, currentLyric, trackSummary.ifBlank { bodyText }, coverSquare)
        } else {
            releaseMediaSession()
        }

        if (Build.VERSION.SDK_INT >= 36) {
            return buildNativeLiveUpdateNotification(
                context = context,
                state = state,
                currentLyric = currentLyric,
                chipText = currentLyric,
                bodyText = bodyText,
                bigBodyText = bigBodyText,
                summaryText = summaryText,
                coverSquare = coverSquare,
                contentPendingIntent = contentPendingIntent,
                prevPendingIntent = prevPendingIntent,
                playPausePendingIntent = playPausePendingIntent,
                nextPendingIntent = nextPendingIntent,
                playPauseIcon = playPauseIcon,
                playPauseLabel = playPauseLabel
            )
        }

        val bigTextStyle = NotificationCompat.BigTextStyle()
            .setBigContentTitle(currentLyric)
            .bigText(bigBodyText)
        if (summaryText != null) {
            bigTextStyle.setSummaryText(summaryText)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(currentLyric)
            .setContentText(bodyText)
            .setTicker(currentLyric)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setColorized(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_prev_line, context.getString(R.string.notif_action_prev), prevPendingIntent)
            .addAction(playPauseIcon, playPauseLabel, playPausePendingIntent)
            .addAction(R.drawable.ic_next_line, context.getString(R.string.notif_action_next), nextPendingIntent)
            .setStyle(bigTextStyle)

        if (summaryText != null) {
            builder.setSubText(summaryText)
        }

        if (coverSquare != null) {
            builder.setLargeIcon(coverSquare)
        }

        if (state.preferences.showProgressInNotification && state.durationMs > 0L) {
            val progressMax = 1000
            val progressVal = (state.progressFraction * progressMax).toInt().coerceIn(0, progressMax)
            builder.setProgress(progressMax, progressVal, false)
        }

        builder.addExtras(Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
        })

        return builder.build()
    }

    private fun buildMediaStyleNotification(
        context: Context,
        state: LyricsPlaybackState,
        currentLyric: String,
        bodyText: String,
        summaryText: String?,
        coverSquare: Bitmap?,
        contentPendingIntent: PendingIntent,
        prevPendingIntent: PendingIntent,
        playPausePendingIntent: PendingIntent,
        nextPendingIntent: PendingIntent,
        playPauseIcon: Int,
        playPauseLabel: String
    ): Notification {
        val session = ensureMediaSession(context.applicationContext)
        updateMediaSessionState(session, state, currentLyric, bodyText, coverSquare)

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(currentLyric)
            .setContentText(bodyText)
            .setTicker(currentLyric)
            .setContentIntent(contentPendingIntent)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_prev_line),
                    context.getString(R.string.notif_action_prev),
                    prevPendingIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, playPauseIcon),
                    playPauseLabel,
                    playPausePendingIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_next_line),
                    context.getString(R.string.notif_action_next),
                    nextPendingIntent
                ).build()
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        if (summaryText != null) {
            builder.setSubText(summaryText)
        }

        if (coverSquare != null) {
            builder.setLargeIcon(coverSquare)
        }

        return builder.build()
    }

    private fun ensureMediaSession(appContext: Context): MediaSession {
        val existing = mediaSession
        if (existing != null) return existing
        return MediaSession(appContext, "LyricFlowMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    mediaTransportListener?.onPlay()
                }

                override fun onPause() {
                    mediaTransportListener?.onPause()
                }

                override fun onSkipToPrevious() {
                    mediaTransportListener?.onSkipToPrevious()
                }

                override fun onSkipToNext() {
                    mediaTransportListener?.onSkipToNext()
                }

                override fun onSeekTo(pos: Long) {
                    mediaTransportListener?.onSeekTo(pos)
                }
            })
            isActive = true
            mediaSession = this
        }
    }

    private fun updateMediaSessionState(
        session: MediaSession,
        state: LyricsPlaybackState,
        currentLyric: String,
        bodyText: String,
        coverSquare: Bitmap?
    ) {
        runCatching {
            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentLyric)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, bodyText)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, state.displayTitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs.coerceAtLeast(1L))
            if (coverSquare != null && !coverSquare.isRecycled) {
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, coverSquare)
            }
            session.setMetadata(metadataBuilder.build())

            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SEEK_TO
            val playbackState = PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    state.positionMs.coerceAtLeast(0L),
                    if (state.isPlaying) 1.0f else 0.0f
                )
                .build()
            session.setPlaybackState(playbackState)
            session.isActive = true
        }
    }

    fun releaseMediaSession() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }

    @androidx.annotation.RequiresApi(36)
    private fun buildNativeLiveUpdateNotification(
        context: Context,
        state: LyricsPlaybackState,
        currentLyric: String,
        chipText: String,
        bodyText: String,
        bigBodyText: String,
        summaryText: String?,
        coverSquare: Bitmap?,
        contentPendingIntent: PendingIntent,
        prevPendingIntent: PendingIntent,
        playPausePendingIntent: PendingIntent,
        nextPendingIntent: PendingIntent,
        playPauseIcon: Int,
        playPauseLabel: String
    ): Notification {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(currentLyric)
            .setContentText(bodyText)
            .setTicker(currentLyric)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColorized(false)
            .setGroupSummary(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(chipText)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_prev_line),
                    context.getString(R.string.notif_action_prev),
                    prevPendingIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, playPauseIcon),
                    playPauseLabel,
                    playPausePendingIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_next_line),
                    context.getString(R.string.notif_action_next),
                    nextPendingIntent
                ).build()
            )

        if (summaryText != null) {
            builder.setSubText(summaryText)
        }

        if (coverSquare != null) {
            builder.setLargeIcon(coverSquare)
        }

        if (state.preferences.showProgressInNotification && state.durationMs > 0L) {
            val progressVal = (state.progressFraction * 1000f).toInt().coerceIn(0, 1000)
            val progressStyle = Notification.ProgressStyle()
                .setProgress(progressVal)
                .setProgressSegments(
                    listOf(Notification.ProgressStyle.Segment(1000))
                )
            builder.setStyle(progressStyle)
            builder.setCategory(Notification.CATEGORY_PROGRESS)
        } else {
            val bigTextStyle = Notification.BigTextStyle()
                .setBigContentTitle(currentLyric)
                .bigText(bigBodyText)
            if (summaryText != null) {
                bigTextStyle.setSummaryText(summaryText)
            }
            builder.setStyle(bigTextStyle)
            builder.setCategory(Notification.CATEGORY_STATUS)
        }

        return builder.build()
    }

    fun buildMinimalFallbackNotification(context: Context): Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_channel_desc))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    fun postOrUpdate(context: Context, state: LyricsPlaybackState) {
        if (!state.preferences.liveNotificationEnabled) return
        if (!hasNotificationPermission(context)) return
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_ID, buildNotification(context, state))
        }
    }

    fun cancel(context: Context) {
        releaseMediaSession()
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun cropSquare(source: Bitmap, targetSize: Int): Bitmap {
        val w = source.width
        val h = source.height
        val side = minOf(w, h)
        if (side <= 0) return source
        val x = (w - side) / 2
        val y = (h - side) / 2
        val cropped = if (w == h) source else Bitmap.createBitmap(source, x, y, side, side)
        return if (side != targetSize) {
            Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        } else {
            cropped
        }
    }

    private fun controlPendingIntent(context: Context, requestCode: Int, action: String): PendingIntent {
        val intent = Intent(context, LiveLyricsControlReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
