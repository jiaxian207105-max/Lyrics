package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import com.example.LyricFlowApp
import com.example.MainActivity
import com.example.R
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsControlReceiver

enum class WidgetSizeTemplate(val label: String, val providerClass: Class<out AppWidgetProvider>) {
    LYRICS_WIDGET("歌詞小工具", LyricsAppWidgetProvider::class.java),
    VINYL_WIDGET("黑膠轉盤小工具", VinylWidgetProvider::class.java),
    PLAYBACK_CONTROL_WIDGET("播放控制小工具", PlaybackControlWidgetProvider::class.java)
}

/**
 * Widget 1: Synced Lyrics Widget (real blurred cover art background + current / next / translation lines).
 * Also serves as the central dispatcher updating all 3 specialized widget providers in real time.
 */
open class LyricsAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        for (widgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            val views = buildLyricsRemoteViews(context, state, options)
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        val views = buildLyricsRemoteViews(context, state, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    companion object {
        private val ALL_PROVIDERS = listOf(
            LyricsAppWidgetProvider::class.java,
            VinylWidgetProvider::class.java,
            PlaybackControlWidgetProvider::class.java
        )

        fun updateAllWidgets(context: Context, state: LyricsPlaybackState) {
            val manager = AppWidgetManager.getInstance(context)
            runCatching {
                val lyricsIds = manager.getAppWidgetIds(ComponentName(context, LyricsAppWidgetProvider::class.java))
                for (id in lyricsIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildLyricsRemoteViews(context, state, options))
                }
            }
            runCatching {
                val vinylIds = manager.getAppWidgetIds(ComponentName(context, VinylWidgetProvider::class.java))
                for (id in vinylIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildVinylRemoteViews(context, state, options))
                }
            }
            runCatching {
                val controlIds = manager.getAppWidgetIds(ComponentName(context, PlaybackControlWidgetProvider::class.java))
                for (id in controlIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildPlaybackControlRemoteViews(context, state, options))
                }
            }
        }

        fun getActiveWidgetCount(context: Context): Int {
            val manager = AppWidgetManager.getInstance(context)
            return ALL_PROVIDERS.sumOf { providerClass ->
                runCatching {
                    manager.getAppWidgetIds(ComponentName(context, providerClass)).size
                }.getOrDefault(0)
            }
        }

        fun requestPinWidget(
            context: Context,
            template: WidgetSizeTemplate = WidgetSizeTemplate.VINYL_WIDGET
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, template.providerClass)
            return runCatching { manager.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
        }

        internal fun buildLyricsRemoteViews(
            context: Context,
            state: LyricsPlaybackState,
            options: Bundle?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_lyrics)
            val prefs = state.preferences

            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val isCompactBar = minHeightDp < 88
            val isMediumCard = minHeightDp in 88..179
            val isTallStage = minHeightDp >= 180
            val isNarrow = minWidthDp < 170

            val density = context.resources.displayMetrics.density
            val hPadPx = ((if (isNarrow) 8f else if (isTallStage) 18f else 13f) * density).toInt()
            val vPadPx = ((if (isCompactBar) 5f else if (isTallStage) 16f else 10f) * density).toInt()
            views.setViewPadding(R.id.widget_content_container, hPadPx, vPadPx, hPadPx, vPadPx)

            val preset = prefs.widgetLayoutPreset
            val effectiveTheme = when {
                preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT -> WidgetThemeStyle.TRANSPARENT
                preset == WidgetLayoutPreset.VINYL_DISC && prefs.widgetTheme != WidgetThemeStyle.ALBUM_BLUR -> WidgetThemeStyle.ALBUM_BLUR
                else -> prefs.widgetTheme
            }

            val bgOpacity = if (effectiveTheme == WidgetThemeStyle.TRANSPARENT) {
                0f
            } else {
                prefs.widgetBgOpacity.coerceIn(0f, 1f)
            }
            val bgBitmap = WidgetBackgroundRenderer.renderBackground(
                theme = effectiveTheme,
                opacity = bgOpacity,
                cornerRadiusDp = prefs.widgetCornerRadiusDp,
                widthDp = minWidthDp,
                heightDp = minHeightDp,
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion
            )
            if (bgBitmap == null) {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            }

            val showThumb = (preset == WidgetLayoutPreset.COVER_CONTROLS || preset == WidgetLayoutPreset.VINYL_DISC) && !isNarrow
            if (showThumb) {
                val rotationDeg = if (state.isPlaying) ((state.positionMs / 55L) % 360L).toFloat() else 0f
                val thumbBmp = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                    coverBitmap = state.coverArtBitmap,
                    isVinyl = preset == WidgetLayoutPreset.VINYL_DISC,
                    sizePx = (if (isCompactBar) 96 else 144),
                    rotationDeg = rotationDeg,
                    drawTonearm = preset == WidgetLayoutPreset.VINYL_DISC
                )
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_cover_or_vinyl, thumbBmp)
            } else {
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.GONE)
            }

            val isLightSurface = effectiveTheme == WidgetThemeStyle.WARM_LIGHT && bgOpacity >= 0.45f
            val titleColor = if (isLightSurface) Color.parseColor("#18181B") else Color.parseColor("#FFF8F5")
            val artistColor = if (isLightSurface) Color.parseColor("#5A5D6A") else Color.parseColor("#D4FFFFFF")
            val contextColor = if (isLightSurface) Color.parseColor("#8818181B") else Color.parseColor("#99FFFFFF")
            val translationColor = if (isLightSurface) Color.parseColor("#4B4D59") else Color.parseColor("#E0FFFFFF")
            val controlTint = if (isLightSurface) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, artistColor)
            views.setTextColor(R.id.widget_prev_line, contextColor)
            views.setTextColor(R.id.widget_current_line, prefs.widgetAccentColor.colorHex)
            views.setTextColor(R.id.widget_translation_line, translationColor)
            views.setTextColor(R.id.widget_next_line, contextColor)
            tintLyricsControls(views, controlTint)

            val gravity = if (showThumb && prefs.widgetTextAlign == WidgetTextAlign.CENTER) {
                Gravity.START
            } else {
                when (prefs.widgetTextAlign) {
                    WidgetTextAlign.LEFT -> Gravity.START
                    WidgetTextAlign.CENTER -> Gravity.CENTER_HORIZONTAL
                    WidgetTextAlign.RIGHT -> Gravity.END
                }
            }
            views.setInt(R.id.widget_track_title, "setGravity", gravity)
            views.setInt(R.id.widget_track_artist, "setGravity", gravity)
            views.setInt(R.id.widget_prev_line, "setGravity", gravity)
            views.setInt(R.id.widget_current_line, "setGravity", gravity)
            views.setInt(R.id.widget_translation_line, "setGravity", gravity)
            views.setInt(R.id.widget_next_line, "setGravity", gravity)

            val showHeader = when (preset) {
                WidgetLayoutPreset.SINGLE_LINE,
                WidgetLayoutPreset.MINIMAL_TRANSPARENT -> false
                else -> prefs.widgetShowHeader && !isCompactBar
            }
            val showControls = when (preset) {
                WidgetLayoutPreset.COVER_CONTROLS -> !isCompactBar
                WidgetLayoutPreset.SINGLE_LINE,
                WidgetLayoutPreset.MINIMAL_TRANSPARENT -> false
                else -> prefs.widgetShowControls && !isCompactBar
            }
            val showPrev = prefs.widgetShowContextLines && isTallStage && preset != WidgetLayoutPreset.SINGLE_LINE
            val allowSecondLine = prefs.widgetShowSecondLine && preset != WidgetLayoutPreset.SINGLE_LINE
            val allowTranslation = prefs.widgetShowTranslation && preset != WidgetLayoutPreset.SINGLE_LINE

            views.setViewVisibility(R.id.widget_header_row, if (showHeader) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_pip, if (isNarrow) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_controls_row, if (showControls) View.VISIBLE else View.GONE)

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)

            val prev = if (showPrev) state.displayPreviousLine else null
            if (prev.isNullOrBlank()) {
                views.setViewVisibility(R.id.widget_prev_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_prev_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_prev_line, prev)
                views.setTextViewTextSize(R.id.widget_prev_line, TypedValue.COMPLEX_UNIT_SP, if (isTallStage) 14f else 12f)
            }

            val effectiveMainSize = when {
                isCompactBar -> prefs.widgetFontSizeSp.coerceAtMost(20f)
                isTallStage -> (prefs.widgetFontSizeSp + 3f).coerceAtMost(30f)
                else -> prefs.widgetFontSizeSp
            }
            views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
            views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, effectiveMainSize)
            views.setInt(
                R.id.widget_current_line,
                "setMaxLines",
                when {
                    preset == WidgetLayoutPreset.SINGLE_LINE -> 1
                    isTallStage -> 3
                    else -> 2
                }
            )

            val translation = state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
            val showTransLine = allowTranslation &&
                translation != null &&
                !(isCompactBar && minHeightDp < 62) &&
                (preset == WidgetLayoutPreset.CURRENT_PLUS_TRANSLATION || prefs.widgetShowSecondLine || isTallStage)
            if (!showTransLine) {
                views.setViewVisibility(R.id.widget_translation_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_translation_line, translation)
                views.setTextViewTextSize(R.id.widget_translation_line, TypedValue.COMPLEX_UNIT_SP, if (isTallStage) 14f else 12f)
            }

            val showNextLine = allowSecondLine &&
                !state.isCurrentInstrumental &&
                (preset == WidgetLayoutPreset.CURRENT_PLUS_NEXT ||
                    preset == WidgetLayoutPreset.COVER_CONTROLS ||
                    preset == WidgetLayoutPreset.VINYL_DISC ||
                    (preset == WidgetLayoutPreset.CURRENT_PLUS_TRANSLATION && !showTransLine) ||
                    (prefs.widgetShowContextLines && !isCompactBar))
            val next = if (showNextLine) {
                state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
            } else {
                null
            }
            if (next.isNullOrBlank() || (isMediumCard && minHeightDp < 120 && showTransLine)) {
                views.setViewVisibility(R.id.widget_next_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_next_line, next)
                views.setTextViewTextSize(R.id.widget_next_line, TypedValue.COMPLEX_UNIT_SP, if (isTallStage) 14f else 12f)
            }

            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            )

            val openAppPending = openAppPendingIntent(context, 300)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_header_container, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openAppPending)

            val openPipIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_ENTER_PIP, true)
            }
            val openPipPending = PendingIntent.getActivity(
                context,
                301,
                openPipIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_pip, openPipPending)

            bindTransportControls(context, views, 302)
            return views
        }

        internal fun buildVinylRemoteViews(
            context: Context,
            state: LyricsPlaybackState,
            options: Bundle?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_vinyl)
            val prefs = state.preferences
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val bgTheme = if (prefs.widgetTheme == WidgetThemeStyle.WARM_LIGHT) {
                WidgetThemeStyle.WARM_LIGHT
            } else {
                WidgetThemeStyle.ALBUM_BLUR
            }
            val bgOpacity = prefs.widgetBgOpacity.coerceIn(0.35f, 1f)
            val bgBitmap = WidgetBackgroundRenderer.renderBackground(
                theme = bgTheme,
                opacity = bgOpacity,
                cornerRadiusDp = prefs.widgetCornerRadiusDp,
                widthDp = minWidthDp,
                heightDp = minHeightDp,
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion
            )
            if (bgBitmap != null) {
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            }

            // Rotating circular vinyl disc with real cover center & metallic tonearm
            val rotationDeg = ((state.positionMs / 50L) % 360L).toFloat()
            val isVinylStyle = prefs.widgetLayoutPreset != WidgetLayoutPreset.COVER_CONTROLS
            val discBmp = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = state.coverArtBitmap,
                isVinyl = isVinylStyle,
                sizePx = 200,
                rotationDeg = rotationDeg,
                drawTonearm = isVinylStyle
            )
            views.setImageViewBitmap(R.id.widget_vinyl_disc, discBmp)

            val isLight = bgTheme == WidgetThemeStyle.WARM_LIGHT && bgOpacity >= 0.45f
            val primaryColor = if (isLight) Color.parseColor("#18181B") else prefs.widgetAccentColor.colorHex
            val titleColor = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")
            val subColor = if (isLight) Color.parseColor("#5A5D6A") else Color.parseColor("#CCFFFFFF")
            val tint = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)
            views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
            views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, prefs.widgetFontSizeSp.coerceIn(13f, 22f))
            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, subColor)
            views.setTextColor(R.id.widget_current_line, primaryColor)
            views.setTextColor(R.id.widget_next_line, subColor)

            val secondary = when {
                prefs.widgetShowTranslation && !state.displayCurrentTranslation.isNullOrBlank() -> state.displayCurrentTranslation
                prefs.widgetShowSecondLine -> state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                else -> null
            }
            if (secondary.isNullOrBlank()) {
                views.setViewVisibility(R.id.widget_next_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_next_line, secondary)
            }

            views.setViewVisibility(R.id.widget_controls_row, if (prefs.widgetShowControls) View.VISIBLE else View.GONE)
            views.setImageViewResource(R.id.widget_btn_play_pause, if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            views.setInt(R.id.widget_btn_prev, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_next, "setColorFilter", tint)

            val openApp = openAppPendingIntent(context, 310)
            views.setOnClickPendingIntent(R.id.widget_vinyl_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openApp)
            // Tapping the vinyl disc directly toggles play/pause!
            views.setOnClickPendingIntent(
                R.id.widget_vinyl_disc,
                controlBroadcast(context, 311, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            )
            bindTransportControls(context, views, 312)
            return views
        }

        internal fun buildPlaybackControlRemoteViews(
            context: Context,
            state: LyricsPlaybackState,
            options: Bundle?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_playback_control)
            val prefs = state.preferences
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val bgTheme = if (prefs.widgetTheme == WidgetThemeStyle.WARM_LIGHT) {
                WidgetThemeStyle.WARM_LIGHT
            } else {
                WidgetThemeStyle.ALBUM_BLUR
            }
            val bgOpacity = prefs.widgetBgOpacity.coerceIn(0.35f, 1f)
            val bgBitmap = WidgetBackgroundRenderer.renderBackground(
                theme = bgTheme,
                opacity = bgOpacity,
                cornerRadiusDp = prefs.widgetCornerRadiusDp,
                widthDp = minWidthDp,
                heightDp = minHeightDp,
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion
            )
            if (bgBitmap != null) {
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            }

            val coverThumb = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = state.coverArtBitmap,
                isVinyl = false,
                sizePx = 160
            )
            views.setImageViewBitmap(R.id.widget_cover_art, coverThumb)

            val isLight = bgTheme == WidgetThemeStyle.WARM_LIGHT && bgOpacity >= 0.45f
            val titleColor = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")
            val subColor = if (isLight) Color.parseColor("#5A5D6A") else Color.parseColor("#CCFFFFFF")
            val lyricColor = if (isLight) Color.parseColor("#18181B") else prefs.widgetAccentColor.colorHex
            val tint = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)
            views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
            views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, prefs.widgetFontSizeSp.coerceIn(13f, 20f))
            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, subColor)
            views.setTextColor(R.id.widget_current_line, lyricColor)

            views.setImageViewResource(R.id.widget_btn_play_pause, if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            views.setInt(R.id.widget_btn_prev, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_next, "setColorFilter", tint)

            val openApp = openAppPendingIntent(context, 320)
            views.setOnClickPendingIntent(R.id.widget_control_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openApp)
            bindTransportControls(context, views, 322)
            return views
        }

        private fun openAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun bindTransportControls(context: Context, views: RemoteViews, baseRequestCode: Int) {
            views.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                controlBroadcast(context, baseRequestCode, LiveLyricsControlReceiver.ACTION_PREV_TRACK)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                controlBroadcast(context, baseRequestCode + 1, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                controlBroadcast(context, baseRequestCode + 2, LiveLyricsControlReceiver.ACTION_NEXT_TRACK)
            )
        }

        private fun tintLyricsControls(views: RemoteViews, color: Int) {
            views.setInt(R.id.widget_btn_prev, "setColorFilter", color)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", color)
            views.setInt(R.id.widget_btn_next, "setColorFilter", color)
            views.setInt(R.id.widget_btn_pip, "setColorFilter", color)
        }

        private fun controlBroadcast(context: Context, requestCode: Int, action: String): PendingIntent {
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
}

/** Widget 2: Vinyl Turntable Widget (rotating circular cover + lyrics + tap disc to play/pause). */
class VinylWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        for (id in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(id)
            appWidgetManager.updateAppWidget(id, LyricsAppWidgetProvider.buildVinylRemoteViews(context, state, options))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        appWidgetManager.updateAppWidget(appWidgetId, LyricsAppWidgetProvider.buildVinylRemoteViews(context, state, newOptions))
    }
}

/** Widget 3: Playback Control Widget (album cover + title/artist + current lyric + 3 transport controls). */
class PlaybackControlWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        for (id in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(id)
            appWidgetManager.updateAppWidget(id, LyricsAppWidgetProvider.buildPlaybackControlRemoteViews(context, state, options))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        appWidgetManager.updateAppWidget(appWidgetId, LyricsAppWidgetProvider.buildPlaybackControlRemoteViews(context, state, newOptions))
    }
}
