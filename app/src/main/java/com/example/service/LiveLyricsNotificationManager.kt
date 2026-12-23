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

    private val CREDIT_METADATA_REGEX = Regex(
        """^(?:(?:詞|曲|作詞|作曲|詞曲|編曲|製作人?|演唱|主唱|歌手|原唱|和聲|混音|錄音|母帶|監製|出品|發行|Lyricist|Composer|Arranger|Producer)(?:\s*[/／&＆、·]\s*(?:詞|曲|作詞|作曲|編曲|製作人?|演唱|混音|錄音|監製))*)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    internal fun resolveEffectiveDurationMs(state: LyricsPlaybackState): Long {
        if (state.durationMs > 1L) return state.durationMs
        return state.document?.lines?.lastOrNull()?.endMs?.takeIf { it > 1L } ?: 0L
    }

    /**
     * Formats the notification track header as "歌名 - 歌手" (never injecting artist into lyric slots).
     */
    fun formatTrackHeader(state: LyricsPlaybackState): String {
        val title = state.displayTitle.trim()
        val artist = state.displayArtist.trim()
        return when {
            title.isNotBlank() && artist.isNotBlank() && artist != "選擇歌曲或連結播放器" -> "$title - $artist"
            title.isNotBlank() -> title
            else -> "詞韻"
        }
    }

    /**
     * Returns the active lyric line for system status bar / Live Updates display.
     * Never returns artist metadata or leading lyricist credits ("詞：...") as the lyric body.
     */
    fun resolveSystemScrollText(state: LyricsPlaybackState): String {
        if (state.isCurrentInstrumental) return "♪"
        val activeLine = state.currentLine
        if (activeLine != null) {
            if (activeLine.isInstrumental) return "♪"
            val converted = com.example.data.lyrics.ChineseConverter.convert(
                activeLine.text,
                state.preferences.chineseMode
            ).trim()
            if (converted.isNotBlank() && !CREDIT_METADATA_REGEX.containsMatchIn(converted)) {
                return converted
            }
            return "♪"
        }
        val firstReal = state.document?.lines
            ?.firstOrNull { !it.isInstrumental && !CREDIT_METADATA_REGEX.containsMatchIn(it.text.trim()) }
            ?.let { com.example.data.lyrics.ChineseConverter.convert(it.text, state.preferences.chineseMode).trim() }
        if (!firstReal.isNullOrBlank()) {
            return if (state.document != null && state.effectivePositionMs < (state.document.lines.firstOrNull()?.startMs ?: 0L)) {
                "♪"
            } else {
                firstReal
            }
        }
        return when {
            state.isFetchingLyrics -> "正在同步歌詞…"
            state.document?.formatLabel == "未找到逐字歌詞" -> "未找到逐字歌詞"
            state.document?.formatLabel == "未找到歌詞" -> "未找到同步歌詞"
            else -> "♪"
        }
    }

    /**
     * Builds a word-by-word highlighted CharSequence for real word-timed lyrics (TTML/QRC/YRC).
     * Line-synced lyrics NEVER receive fake word-by-word splitting — they display uniformly bright.
     */
    fun buildWordHighlightedText(state: LyricsPlaybackState, plainFallback: String): CharSequence {
        if (state.isCurrentInstrumental) return plainFallback
        val line = state.currentLine ?: return plainFallback
        val prefs = state.preferences
        val syllables = line.syllables
        if (!prefs.wordByWordEnabled || syllables.isEmpty()) {
            return plainFallback
        }

        val posMs = state.effectivePositionMs
        val sungColor = android.graphics.Color.parseColor("#FFFDF5")
        val unsungColor = android.graphics.Color.parseColor("#80FFFFFF")
        val ssb = android.text.SpannableStringBuilder()

        for (i in syllables.indices) {
            val syl = syllables[i]
            val converted = com.example.data.lyrics.ChineseConverter.convert(syl.text, prefs.chineseMode)
            val start = ssb.length
            ssb.append(converted)
            val end = ssb.length

            val color = when {
                posMs >= syl.endMs -> sungColor
                posMs >= syl.startMs -> {
                    val dur = (syl.endMs - syl.startMs).coerceAtLeast(1L)
                    val frac = ((posMs - syl.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    if (frac >= 0.25f) sungColor else unsungColor
                }
                else -> unsungColor
            }
            if (end > start) {
                ssb.setSpan(
                    android.text.style.ForegroundColorSpan(color),
                    start,
                    end,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (syl.spaceAfter && i < syllables.lastIndex) {
                ssb.append(" ")
            }
        }
        return if (ssb.isNotBlank()) ssb else plainFallback
    }

    private fun buildCompactRemoteViews(
        context: Context,
        state: LyricsPlaybackState,
        highlightedLyric: CharSequence,
        secondaryLine: String,
        coverRounded: Bitmap?,
        playPauseIcon: Int,
        prevPendingIntent: PendingIntent,
        playPausePendingIntent: PendingIntent,
        nextPendingIntent: PendingIntent
    ): android.widget.RemoteViews {
        val views = android.widget.RemoteViews(context.packageName, R.layout.notification_live_lyrics_compact)
        val trackMeta = formatTrackHeader(state)
        views.setTextViewText(R.id.notif_track_meta, trackMeta)
        views.setTextViewText(R.id.notif_current_lyric, highlightedLyric)
        if (secondaryLine.isNotBlank()) {
            views.setViewVisibility(R.id.notif_next_lyric, android.view.View.VISIBLE)
            views.setTextViewText(R.id.notif_next_lyric, secondaryLine)
        } else {
            views.setViewVisibility(R.id.notif_next_lyric, android.view.View.GONE)
        }
        val effectiveCover = coverRounded ?: com.example.widget.WidgetBackgroundRenderer.renderCoverOrVinylThumb(
            coverBitmap = null,
            isVinyl = false,
            sizePx = 128
        )
        views.setImageViewBitmap(R.id.notif_cover, effectiveCover)
        views.setImageViewResource(R.id.notif_btn_play_pause, playPauseIcon)
        val iconTint = android.graphics.Color.parseColor("#FFFDF5")
        views.setInt(R.id.notif_btn_prev, "setColorFilter", iconTint)
        views.setInt(R.id.notif_btn_play_pause, "setColorFilter", iconTint)
        views.setInt(R.id.notif_btn_next, "setColorFilter", iconTint)
        views.setOnClickPendingIntent(R.id.notif_btn_prev, prevPendingIntent)
        views.setOnClickPendingIntent(R.id.notif_btn_play_pause, playPausePendingIntent)
        views.setOnClickPendingIntent(R.id.notif_btn_next, nextPendingIntent)
        return views
    }

    private fun buildExpandedRemoteViews(
        context: Context,
        state: LyricsPlaybackState,
        highlightedLyric: CharSequence,
        translation: String?,
        nextLyric: String?,
        coverRounded: Bitmap?,
        playPauseIcon: Int,
        prevPendingIntent: PendingIntent,
        playPausePendingIntent: PendingIntent,
        nextPendingIntent: PendingIntent
    ): android.widget.RemoteViews {
        val views = android.widget.RemoteViews(context.packageName, R.layout.notification_live_lyrics_expanded)
        views.setTextViewText(R.id.notif_track_title, state.displayTitle)
        views.setTextViewText(R.id.notif_track_artist, state.displayArtist)
        views.setTextViewText(R.id.notif_current_lyric, highlightedLyric)

        if (!translation.isNullOrBlank() && state.preferences.showTranslation) {
            views.setViewVisibility(R.id.notif_translation_lyric, android.view.View.VISIBLE)
            views.setTextViewText(R.id.notif_translation_lyric, translation)
        } else {
            views.setViewVisibility(R.id.notif_translation_lyric, android.view.View.GONE)
        }

        if (!nextLyric.isNullOrBlank()) {
            views.setViewVisibility(R.id.notif_next_lyric, android.view.View.VISIBLE)
            views.setTextViewText(R.id.notif_next_lyric, nextLyric)
        } else {
            views.setViewVisibility(R.id.notif_next_lyric, android.view.View.GONE)
        }

        val effectiveDurationMs = resolveEffectiveDurationMs(state)
        if (state.preferences.showProgressInNotification && effectiveDurationMs > 1L) {
            views.setViewVisibility(R.id.notif_progress, android.view.View.VISIBLE)
            val progressVal = ((state.positionMs.coerceAtLeast(0L).toFloat() / effectiveDurationMs.toFloat()) * 1000f)
                .toInt()
                .coerceIn(0, 1000)
            views.setProgressBar(R.id.notif_progress, 1000, progressVal, false)
        } else {
            views.setViewVisibility(R.id.notif_progress, android.view.View.GONE)
        }

        val effectiveCover = coverRounded ?: com.example.widget.WidgetBackgroundRenderer.renderCoverOrVinylThumb(
            coverBitmap = null,
            isVinyl = false,
            sizePx = 128
        )
        views.setImageViewBitmap(R.id.notif_cover, effectiveCover)
        views.setImageViewResource(R.id.notif_btn_play_pause, playPauseIcon)
        val iconTint = android.graphics.Color.parseColor("#FFFDF5")
        views.setInt(R.id.notif_btn_prev, "setColorFilter", iconTint)
        views.setInt(R.id.notif_btn_play_pause, "setColorFilter", iconTint)
        views.setInt(R.id.notif_btn_next, "setColorFilter", iconTint)
        views.setOnClickPendingIntent(R.id.notif_btn_prev, prevPendingIntent)
        views.setOnClickPendingIntent(R.id.notif_btn_play_pause, playPausePendingIntent)
        views.setOnClickPendingIntent(R.id.notif_btn_next, nextPendingIntent)
        return views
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
        val highlightedLyric = buildWordHighlightedText(state, currentLyric)
        val nextLyric = state.displayNextLine
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "♪" }
        val translation = if (state.preferences.showTranslation) {
            state.displayCurrentTranslation?.trim()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val trackHeader = formatTrackHeader(state)

        val secondaryLyric = when {
            !translation.isNullOrBlank() -> translation
            !nextLyric.isNullOrBlank() -> nextLyric
            else -> null
        }
        val bodyText = buildString {
            append(currentLyric)
            if (!secondaryLyric.isNullOrBlank() && secondaryLyric != currentLyric) {
                append("\n")
                append(secondaryLyric)
            }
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
        val coverRounded = coverSquare?.let {
            com.example.widget.WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = it,
                isVinyl = false,
                sizePx = 128
            )
        }

        // Mode 2: Rich Media Notification Style (MediaStyle + MediaSession)
        if (state.preferences.notificationStyleMode == NotificationStyleMode.MEDIA) {
            return buildMediaStyleNotification(
                context = context,
                state = state,
                trackHeader = trackHeader,
                currentLyric = currentLyric,
                highlightedLyric = highlightedLyric,
                coverSquare = coverSquare,
                contentPendingIntent = contentPendingIntent,
                prevPendingIntent = prevPendingIntent,
                playPausePendingIntent = playPausePendingIntent,
                nextPendingIntent = nextPendingIntent,
                playPauseIcon = playPauseIcon,
                playPauseLabel = playPauseLabel
            )
        }

        // Mode 1: Default Live Updates with Custom RemoteViews (album art + word-highlighted lyric + next line + controls)
        if (state.preferences.bluetoothLyricsEnabled) {
            val session = ensureMediaSession(context.applicationContext)
            updateMediaSessionState(session, state, currentLyric, trackHeader, coverSquare)
        } else {
            releaseMediaSession()
        }

        val compactViews = buildCompactRemoteViews(
            context = context,
            state = state,
            highlightedLyric = highlightedLyric,
            secondaryLine = secondaryLyric.orEmpty(),
            coverRounded = coverRounded,
            playPauseIcon = playPauseIcon,
            prevPendingIntent = prevPendingIntent,
            playPausePendingIntent = playPausePendingIntent,
            nextPendingIntent = nextPendingIntent
        )
        val expandedViews = buildExpandedRemoteViews(
            context = context,
            state = state,
            highlightedLyric = highlightedLyric,
            translation = translation,
            nextLyric = nextLyric,
            coverRounded = coverRounded,
            playPauseIcon = playPauseIcon,
            prevPendingIntent = prevPendingIntent,
            playPausePendingIntent = playPausePendingIntent,
            nextPendingIntent = nextPendingIntent
        )

        if (Build.VERSION.SDK_INT >= 36) {
            return buildNativeLiveUpdateNotification(
                context = context,
                state = state,
                trackHeader = trackHeader,
                currentLyric = currentLyric,
                highlightedLyric = highlightedLyric,
                chipText = currentLyric,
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

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(trackHeader)
            .setContentText(highlightedLyric)
            .setTicker(currentLyric)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setColorized(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compactViews)
            .setCustomBigContentView(expandedViews)

        if (coverSquare != null) {
            builder.setLargeIcon(coverSquare)
        }

        builder.addExtras(Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
        })

        return builder.build()
    }

    private fun buildMediaStyleNotification(
        context: Context,
        state: LyricsPlaybackState,
        trackHeader: String,
        currentLyric: String,
        highlightedLyric: CharSequence,
        coverSquare: Bitmap?,
        contentPendingIntent: PendingIntent,
        prevPendingIntent: PendingIntent,
        playPausePendingIntent: PendingIntent,
        nextPendingIntent: PendingIntent,
        playPauseIcon: Int,
        playPauseLabel: String
    ): Notification {
        val session = ensureMediaSession(context.applicationContext)
        updateMediaSessionState(session, state, currentLyric, trackHeader, coverSquare)

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyric_wave)
            .setContentTitle(trackHeader)
            .setContentText(highlightedLyric)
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
            val effectiveDurationMs = resolveEffectiveDurationMs(state).coerceAtLeast(1L)
            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentLyric)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, bodyText)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, state.displayTitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, effectiveDurationMs)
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
        trackHeader: String,
        currentLyric: String,
        highlightedLyric: CharSequence,
        chipText: String,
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
            .setContentTitle(trackHeader)
            .setContentText(highlightedLyric)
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

        val largeCover = coverSquare ?: com.example.widget.WidgetBackgroundRenderer.renderCoverOrVinylThumb(
            coverBitmap = null,
            isVinyl = false,
            sizePx = 192
        )
        builder.setLargeIcon(largeCover)

        val effectiveDurationMs = resolveEffectiveDurationMs(state)
        if (state.preferences.showProgressInNotification && effectiveDurationMs > 1L) {
            val progressVal = ((state.positionMs.coerceAtLeast(0L).toFloat() / effectiveDurationMs.toFloat()) * 1000f)
                .toInt()
                .coerceIn(0, 1000)
            val progressStyle = Notification.ProgressStyle()
                .setProgress(progressVal)
                .setProgressSegments(
                    listOf(Notification.ProgressStyle.Segment(1000))
                )
            builder.setStyle(progressStyle)
            builder.setCategory(Notification.CATEGORY_PROGRESS)
        } else {
            val bigTextStyle = Notification.BigTextStyle()
                .setBigContentTitle(trackHeader)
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
