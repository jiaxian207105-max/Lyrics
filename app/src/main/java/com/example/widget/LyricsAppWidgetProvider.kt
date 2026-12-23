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
 * Widget 1: Synced Lyrics Widget (real blurred cover art / per-instance theme + current / next / translation lines).
 * Also serves as the central dispatcher updating all 3 specialized widget providers in real time,
 * including per-instance configuration, multi-size adaptation (2x1 / 4x1 / 2x2 / 4x2 / 4x4),
 * and live desktop vinyl disc rotation.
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
            val views = buildLyricsRemoteViews(context, widgetId, state, options)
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
        val views = buildLyricsRemoteViews(context, appWidgetId, state, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetInstanceConfigStore.delete(context, id)
        }
    }

    companion object {
        private val ALL_PROVIDERS = listOf(
            LyricsAppWidgetProvider::class.java,
            VinylWidgetProvider::class.java,
            PlaybackControlWidgetProvider::class.java
        )

        fun updateSingleWidget(
            context: Context,
            appWidgetId: Int,
            state: LyricsPlaybackState,
            vinylRotationDeg: Float? = null
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val providerClassName = runCatching {
                manager.getAppWidgetInfo(appWidgetId)?.provider?.className
            }.getOrNull()
            val options = runCatching { manager.getAppWidgetOptions(appWidgetId) }.getOrNull()
            val views = when (providerClassName) {
                VinylWidgetProvider::class.java.name ->
                    buildVinylRemoteViews(context, appWidgetId, state, options, vinylRotationDeg)
                PlaybackControlWidgetProvider::class.java.name ->
                    buildPlaybackControlRemoteViews(context, appWidgetId, state, options, vinylRotationDeg)
                else ->
                    buildLyricsRemoteViews(context, appWidgetId, state, options, vinylRotationDeg)
            }
            runCatching { manager.updateAppWidget(appWidgetId, views) }
        }

        fun updateAllWidgets(context: Context, state: LyricsPlaybackState) {
            val manager = AppWidgetManager.getInstance(context)
            runCatching {
                val lyricsIds = manager.getAppWidgetIds(ComponentName(context, LyricsAppWidgetProvider::class.java))
                for (id in lyricsIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildLyricsRemoteViews(context, id, state, options))
                }
            }
            runCatching {
                val vinylIds = manager.getAppWidgetIds(ComponentName(context, VinylWidgetProvider::class.java))
                for (id in vinylIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildVinylRemoteViews(context, id, state, options))
                }
            }
            runCatching {
                val controlIds = manager.getAppWidgetIds(ComponentName(context, PlaybackControlWidgetProvider::class.java))
                for (id in controlIds) {
                    val options = manager.getAppWidgetOptions(id)
                    manager.updateAppWidget(id, buildPlaybackControlRemoteViews(context, id, state, options))
                }
            }
        }

        /**
         * Returns true if any active home-screen widget instance currently renders a spinning vinyl disc.
         */
        fun hasSpinningVinylWidgets(context: Context, state: LyricsPlaybackState? = null): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val globalLyricsVinyl = state?.preferences?.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC
            val vinylIds = runCatching {
                manager.getAppWidgetIds(ComponentName(context, VinylWidgetProvider::class.java))
            }.getOrDefault(IntArray(0))
            if (vinylIds.any { id ->
                    WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.VINYL).coverStyle == WidgetInstanceCoverStyle.VINYL
                }
            ) return true

            val lyricsIds = runCatching {
                manager.getAppWidgetIds(ComponentName(context, LyricsAppWidgetProvider::class.java))
            }.getOrDefault(IntArray(0))
            if (lyricsIds.any { id ->
                    if (WidgetInstanceConfigStore.hasSaved(context, id)) {
                        WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.IMAGE).coverStyle == WidgetInstanceCoverStyle.VINYL
                    } else {
                        globalLyricsVinyl
                    }
                }
            ) return true

            val controlIds = runCatching {
                manager.getAppWidgetIds(ComponentName(context, PlaybackControlWidgetProvider::class.java))
            }.getOrDefault(IntArray(0))
            return controlIds.any { id ->
                WidgetInstanceConfigStore.hasSaved(context, id) &&
                    WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.IMAGE).coverStyle == WidgetInstanceCoverStyle.VINYL
            }
        }

        /**
         * Lightweight periodic tick that refreshes ONLY widget instances displaying a spinning vinyl disc
         * so the desktop turntable smoothly rotates during playback without waking unrelated widgets.
         */
        fun updateSpinningWidgets(
            context: Context,
            state: LyricsPlaybackState,
            rotationDeg: Float
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val globalLyricsVinyl = state.preferences.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC

            runCatching {
                val vinylIds = manager.getAppWidgetIds(ComponentName(context, VinylWidgetProvider::class.java))
                for (id in vinylIds) {
                    val cfg = WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.VINYL)
                    if (cfg.coverStyle == WidgetInstanceCoverStyle.VINYL) {
                        val options = manager.getAppWidgetOptions(id)
                        manager.updateAppWidget(id, buildVinylRemoteViews(context, id, state, options, rotationDeg))
                    }
                }
            }
            runCatching {
                val lyricsIds = manager.getAppWidgetIds(ComponentName(context, LyricsAppWidgetProvider::class.java))
                for (id in lyricsIds) {
                    val hasSaved = WidgetInstanceConfigStore.hasSaved(context, id)
                    val isVinyl = if (hasSaved) {
                        WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.IMAGE).coverStyle == WidgetInstanceCoverStyle.VINYL
                    } else {
                        globalLyricsVinyl
                    }
                    if (isVinyl) {
                        val options = manager.getAppWidgetOptions(id)
                        manager.updateAppWidget(id, buildLyricsRemoteViews(context, id, state, options, rotationDeg))
                    }
                }
            }
            runCatching {
                val controlIds = manager.getAppWidgetIds(ComponentName(context, PlaybackControlWidgetProvider::class.java))
                for (id in controlIds) {
                    if (WidgetInstanceConfigStore.hasSaved(context, id)) {
                        val cfg = WidgetInstanceConfigStore.get(context, id, WidgetInstanceCoverStyle.IMAGE)
                        if (cfg.coverStyle == WidgetInstanceCoverStyle.VINYL) {
                            val options = manager.getAppWidgetOptions(id)
                            manager.updateAppWidget(id, buildPlaybackControlRemoteViews(context, id, state, options, rotationDeg))
                        }
                    }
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

        private fun mapGlobalThemeToInstance(theme: WidgetThemeStyle): WidgetInstanceThemeColor = when (theme) {
            WidgetThemeStyle.WARM_LIGHT -> WidgetInstanceThemeColor.LIGHT
            WidgetThemeStyle.DARK_GLASS -> WidgetInstanceThemeColor.DARK
            WidgetThemeStyle.NEON_STAGE -> WidgetInstanceThemeColor.PINK_YELLOW
            else -> WidgetInstanceThemeColor.COVER
        }

        internal fun buildLyricsRemoteViews(
            context: Context,
            appWidgetId: Int,
            state: LyricsPlaybackState,
            options: Bundle?,
            vinylRotationDeg: Float? = null
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_lyrics)
            val prefs = state.preferences
            val hasSaved = WidgetInstanceConfigStore.hasSaved(context, appWidgetId)
            val defaultCoverStyle = if (prefs.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC) {
                WidgetInstanceCoverStyle.VINYL
            } else {
                WidgetInstanceCoverStyle.IMAGE
            }
            val cfg = if (hasSaved) {
                WidgetInstanceConfigStore.get(context, appWidgetId, defaultCoverStyle)
            } else {
                WidgetInstanceConfig(
                    showLyrics = true,
                    showRefreshButton = true,
                    showTranslation = prefs.widgetShowTranslation,
                    themeColor = mapGlobalThemeToInstance(prefs.widgetTheme),
                    coverStyle = defaultCoverStyle
                )
            }

            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val isCompactBar = minHeightDp < 88 // 2x1 or 4x1
            val isMediumCard = minHeightDp in 88..179 // 2x2 or 4x2
            val isTallStage = minHeightDp >= 180 // 4x4
            val isNarrow = minWidthDp < 180 // 2x1 or 2x2
            val is2x1 = isNarrow && isCompactBar

            val density = context.resources.displayMetrics.density
            val hPadPx = ((if (isNarrow) 8f else if (isTallStage) 18f else 13f) * density).toInt()
            val vPadPx = ((if (isCompactBar) 5f else if (isTallStage) 16f else 10f) * density).toInt()
            views.setViewPadding(R.id.widget_content_container, hPadPx, vPadPx, hPadPx, vPadPx)

            val preset = prefs.widgetLayoutPreset
            val useTransparent = !hasSaved && (preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT || prefs.widgetTheme == WidgetThemeStyle.TRANSPARENT)
            val bgBitmap = if (useTransparent) {
                null
            } else {
                WidgetBackgroundRenderer.renderInstanceBackground(
                    themeColor = cfg.themeColor,
                    cornerRadiusDp = prefs.widgetCornerRadiusDp,
                    widthDp = minWidthDp,
                    heightDp = minHeightDp,
                    coverBitmap = state.coverArtBitmap,
                    coverVersion = state.coverVersion
                )
            }
            if (bgBitmap == null) {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            }

            val showThumb = if (hasSaved) {
                !is2x1 && (!isNarrow || !cfg.showLyrics)
            } else {
                (preset == WidgetLayoutPreset.COVER_CONTROLS || preset == WidgetLayoutPreset.VINYL_DISC) && !isNarrow
            }
            val isVinylThumb = cfg.coverStyle == WidgetInstanceCoverStyle.VINYL
            if (showThumb) {
                val rotationDeg = vinylRotationDeg ?: if (state.isPlaying) ((state.positionMs / 50L) % 360L).toFloat() else 0f
                val thumbDp = when {
                    isCompactBar -> 42f
                    isTallStage -> 92f
                    isNarrow -> 48f
                    else -> 62f
                }
                applyAdaptiveThumbSize(views, R.id.widget_cover_or_vinyl, thumbDp)
                val thumbBmp = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                    coverBitmap = state.coverArtBitmap,
                    isVinyl = isVinylThumb,
                    sizePx = when {
                        isCompactBar -> 112
                        isTallStage -> 224
                        else -> 168
                    },
                    rotationDeg = rotationDeg,
                    drawTonearm = isVinylThumb
                )
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_cover_or_vinyl, thumbBmp)
            } else {
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.GONE)
            }

            val isLightSurface = !useTransparent && cfg.themeColor == WidgetInstanceThemeColor.LIGHT
            val isPinkYellow = !useTransparent && cfg.themeColor == WidgetInstanceThemeColor.PINK_YELLOW
            val titleColor = if (isLightSurface) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")
            val artistColor = if (isLightSurface) Color.parseColor("#5A5D6A") else Color.parseColor("#DCFFFFFF")
            val contextColor = if (isLightSurface) Color.parseColor("#8818181B") else Color.parseColor("#A8FFFFFF")
            val translationColor = if (isLightSurface) Color.parseColor("#4B4D59") else Color.parseColor("#E6FFFFFF")
            val lyricColor = when {
                isLightSurface -> Color.parseColor("#18181B")
                isPinkYellow -> Color.parseColor("#FFFFFFFF")
                else -> prefs.widgetAccentColor.colorHex
            }
            val controlTint = if (isLightSurface) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, artistColor)
            views.setTextColor(R.id.widget_prev_line, contextColor)
            views.setTextColor(R.id.widget_current_line, lyricColor)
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

            val showHeader = when {
                isCompactBar -> false
                !hasSaved && (preset == WidgetLayoutPreset.SINGLE_LINE || preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT) -> false
                else -> prefs.widgetShowHeader || hasSaved
            }
            val showControls = when {
                isCompactBar -> false
                !hasSaved && (preset == WidgetLayoutPreset.SINGLE_LINE || preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT) -> false
                else -> prefs.widgetShowControls
            }

            views.setViewVisibility(R.id.widget_header_row, if (showHeader) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton && !isNarrow) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_settings, if (!is2x1) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_pip, if (!isNarrow) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_controls_row, if (showControls) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_prev, if (isNarrow && minWidthDp < 145) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_btn_next, if (isNarrow && minWidthDp < 145) View.GONE else View.VISIBLE)

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)

            if (!cfg.showLyrics) {
                views.setViewVisibility(R.id.widget_prev_line, View.GONE)
                views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                views.setViewVisibility(R.id.widget_next_line, View.GONE)
                if (isCompactBar) {
                    // On 2x1 / 4x1 without header, show title in main slot when lyrics are toggled off
                    views.setViewVisibility(R.id.widget_current_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_current_line, state.displayTitle)
                    views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, 15f)
                    views.setInt(R.id.widget_current_line, "setMaxLines", 1)
                } else {
                    views.setViewVisibility(R.id.widget_current_line, View.GONE)
                }
            } else {
                val showPrev = prefs.widgetShowContextLines && isTallStage && preset != WidgetLayoutPreset.SINGLE_LINE
                val allowSecondLine = prefs.widgetShowSecondLine && preset != WidgetLayoutPreset.SINGLE_LINE
                val allowTranslation = cfg.showTranslation && preset != WidgetLayoutPreset.SINGLE_LINE

                val prev = if (showPrev) state.displayPreviousLine else null
                if (prev.isNullOrBlank()) {
                    views.setViewVisibility(R.id.widget_prev_line, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_prev_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_prev_line, prev)
                    views.setTextViewTextSize(R.id.widget_prev_line, TypedValue.COMPLEX_UNIT_SP, if (isTallStage) 14f else 12f)
                }

                val effectiveMainSize = when {
                    is2x1 -> prefs.widgetFontSizeSp.coerceIn(13f, 16f)
                    isCompactBar -> prefs.widgetFontSizeSp.coerceAtMost(19f)
                    isNarrow -> prefs.widgetFontSizeSp.coerceIn(14f, 18f)
                    isTallStage -> (prefs.widgetFontSizeSp + 3f).coerceAtMost(28f)
                    else -> prefs.widgetFontSizeSp
                }
                views.setViewVisibility(R.id.widget_current_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
                views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, effectiveMainSize)
                views.setInt(
                    R.id.widget_current_line,
                    "setMaxLines",
                    when {
                        is2x1 || preset == WidgetLayoutPreset.SINGLE_LINE -> 1
                        isTallStage -> 3
                        else -> 2
                    }
                )

                val translation = state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                val showTransLine = allowTranslation &&
                    translation != null &&
                    !is2x1 &&
                    !(isCompactBar && minHeightDp < 62)
                if (!showTransLine) {
                    views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_translation_line, translation)
                    views.setTextViewTextSize(R.id.widget_translation_line, TypedValue.COMPLEX_UNIT_SP, if (isTallStage) 14f else 12f)
                }

                val showNextLine = allowSecondLine &&
                    !isCompactBar &&
                    !state.isCurrentInstrumental &&
                    (isTallStage || !showTransLine || minHeightDp >= 135)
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
            }

            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            )

            val openAppPending = openAppPendingIntent(context, 300 + appWidgetId)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_header_container, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openAppPending)
            views.setOnClickPendingIntent(
                R.id.widget_btn_settings,
                openWidgetConfigPendingIntent(context, appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                controlBroadcast(context, 4500 + appWidgetId, LiveLyricsControlReceiver.ACTION_REFRESH_LYRICS)
            )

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
            appWidgetId: Int,
            state: LyricsPlaybackState,
            options: Bundle?,
            vinylRotationDeg: Float? = null
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_vinyl)
            val prefs = state.preferences
            val hasSaved = WidgetInstanceConfigStore.hasSaved(context, appWidgetId)
            val cfg = if (hasSaved) {
                WidgetInstanceConfigStore.get(context, appWidgetId, WidgetInstanceCoverStyle.VINYL)
            } else {
                WidgetInstanceConfig(
                    showLyrics = true,
                    showRefreshButton = true,
                    showTranslation = prefs.widgetShowTranslation,
                    themeColor = mapGlobalThemeToInstance(prefs.widgetTheme),
                    coverStyle = WidgetInstanceCoverStyle.VINYL
                )
            }

            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val isCompactBar = minHeightDp < 88 // 2x1 or 4x1
            val isTallStage = minHeightDp >= 180 // 4x4
            val isNarrow = minWidthDp < 180 // 2x1 or 2x2
            val is2x1 = isNarrow && isCompactBar

            val density = context.resources.displayMetrics.density
            val padPx = ((if (isCompactBar) 7f else if (isNarrow) 10f else if (isTallStage) 18f else 14f) * density).toInt()
            views.setViewPadding(R.id.widget_vinyl_container, padPx, padPx, padPx, padPx)

            val bgBitmap = WidgetBackgroundRenderer.renderInstanceBackground(
                themeColor = cfg.themeColor,
                cornerRadiusDp = prefs.widgetCornerRadiusDp,
                widthDp = minWidthDp,
                heightDp = minHeightDp,
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion
            )
            views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)

            // Studio-grade rotating circular vinyl disc (or crisp rounded square cover if configured)
            val isVinylStyle = cfg.coverStyle == WidgetInstanceCoverStyle.VINYL
            val rotationDeg = vinylRotationDeg ?: if (state.isPlaying) ((state.positionMs / 50L) % 360L).toFloat() else 0f
            val discDp = when {
                is2x1 -> 42f
                isCompactBar -> 50f
                isNarrow -> 62f
                isTallStage -> 132f
                else -> 98f
            }
            applyAdaptiveThumbSize(views, R.id.widget_vinyl_disc, discDp)
            val discPx = when {
                isCompactBar -> 124
                isNarrow -> 156
                isTallStage -> 256
                else -> 216
            }
            val discBmp = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = state.coverArtBitmap,
                isVinyl = isVinylStyle,
                sizePx = discPx,
                rotationDeg = rotationDeg,
                drawTonearm = isVinylStyle
            )
            views.setViewVisibility(R.id.widget_vinyl_disc, if (is2x1 && minWidthDp < 130) View.GONE else View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_vinyl_disc, discBmp)

            val isLight = cfg.themeColor == WidgetInstanceThemeColor.LIGHT
            val isPinkYellow = cfg.themeColor == WidgetInstanceThemeColor.PINK_YELLOW
            val primaryColor = when {
                isLight -> Color.parseColor("#18181B")
                isPinkYellow -> Color.parseColor("#FFFFFFFF")
                else -> prefs.widgetAccentColor.colorHex
            }
            val titleColor = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")
            val subColor = if (isLight) Color.parseColor("#5A5D6A") else Color.parseColor("#D4FFFFFF")
            val prevColor = if (isLight) Color.parseColor("#8818181B") else Color.parseColor("#99FFFFFF")
            val tint = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)
            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, subColor)
            views.setTextColor(R.id.widget_prev_line, prevColor)
            views.setTextColor(R.id.widget_current_line, primaryColor)
            views.setTextColor(R.id.widget_translation_line, subColor)
            views.setTextColor(R.id.widget_next_line, prevColor)

            views.setViewVisibility(R.id.widget_header_row, if (isCompactBar) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton && !isNarrow) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_settings, if (!is2x1) View.VISIBLE else View.GONE)

            if (!cfg.showLyrics) {
                views.setViewVisibility(R.id.widget_prev_line, View.GONE)
                views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                views.setViewVisibility(R.id.widget_next_line, View.GONE)
                if (isCompactBar) {
                    views.setViewVisibility(R.id.widget_current_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_current_line, state.displayTitle)
                    views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, 14f)
                    views.setInt(R.id.widget_current_line, "setMaxLines", 1)
                } else {
                    views.setViewVisibility(R.id.widget_current_line, View.GONE)
                }
            } else {
                val prev = if (isTallStage) state.displayPreviousLine else null
                if (prev.isNullOrBlank()) {
                    views.setViewVisibility(R.id.widget_prev_line, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_prev_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_prev_line, prev)
                }

                views.setViewVisibility(R.id.widget_current_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
                val mainSp = when {
                    is2x1 -> 13.5f
                    isCompactBar -> 15.5f
                    isNarrow -> 14.5f
                    isTallStage -> (prefs.widgetFontSizeSp + 2f).coerceIn(17f, 24f)
                    else -> prefs.widgetFontSizeSp.coerceIn(14f, 20f)
                }
                views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, mainSp)
                views.setInt(R.id.widget_current_line, "setMaxLines", if (isCompactBar) 1 else if (isTallStage) 3 else 2)

                val trans = state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                val showTrans = cfg.showTranslation && trans != null && !is2x1 && !(isCompactBar && minHeightDp < 64)
                if (showTrans) {
                    views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_translation_line, trans)
                } else {
                    views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                }

                val nextLine = if (!isCompactBar && (isTallStage || (!showTrans && prefs.widgetShowSecondLine))) {
                    state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                } else {
                    null
                }
                if (nextLine.isNullOrBlank()) {
                    views.setViewVisibility(R.id.widget_next_line, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_next_line, nextLine)
                }
            }

            views.setViewVisibility(R.id.widget_controls_row, if (prefs.widgetShowControls && !isCompactBar) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_prev, if (isNarrow && minWidthDp < 155) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_btn_next, if (isNarrow && minWidthDp < 155) View.GONE else View.VISIBLE)
            views.setImageViewResource(R.id.widget_btn_play_pause, if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            views.setInt(R.id.widget_btn_prev, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_next, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_refresh, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_settings, "setColorFilter", tint)

            val openApp = openAppPendingIntent(context, 310 + appWidgetId)
            views.setOnClickPendingIntent(R.id.widget_vinyl_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openApp)
            // Tapping the vinyl disc directly toggles play/pause!
            views.setOnClickPendingIntent(
                R.id.widget_vinyl_disc,
                controlBroadcast(context, 311, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_settings,
                openWidgetConfigPendingIntent(context, appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                controlBroadcast(context, 4500 + appWidgetId, LiveLyricsControlReceiver.ACTION_REFRESH_LYRICS)
            )
            bindTransportControls(context, views, 312)
            return views
        }

        internal fun buildPlaybackControlRemoteViews(
            context: Context,
            appWidgetId: Int,
            state: LyricsPlaybackState,
            options: Bundle?,
            vinylRotationDeg: Float? = null
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_playback_control)
            val prefs = state.preferences
            val hasSaved = WidgetInstanceConfigStore.hasSaved(context, appWidgetId)
            val cfg = if (hasSaved) {
                WidgetInstanceConfigStore.get(context, appWidgetId, WidgetInstanceCoverStyle.IMAGE)
            } else {
                WidgetInstanceConfig(
                    showLyrics = true,
                    showRefreshButton = true,
                    showTranslation = prefs.widgetShowTranslation,
                    themeColor = mapGlobalThemeToInstance(prefs.widgetTheme),
                    coverStyle = WidgetInstanceCoverStyle.IMAGE
                )
            }

            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260)
                ?.takeIf { it > 0 } ?: 260
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                ?.takeIf { it > 0 } ?: 130

            val isCompactBar = minHeightDp < 88 // 2x1 or 4x1
            val isTallStage = minHeightDp >= 180 // 4x4
            val isNarrow = minWidthDp < 180 // 2x1 or 2x2
            val is2x1 = isNarrow && isCompactBar

            val density = context.resources.displayMetrics.density
            val padPx = ((if (isCompactBar) 7f else if (isNarrow) 10f else if (isTallStage) 18f else 14f) * density).toInt()
            views.setViewPadding(R.id.widget_control_container, padPx, padPx, padPx, padPx)

            val bgBitmap = WidgetBackgroundRenderer.renderInstanceBackground(
                themeColor = cfg.themeColor,
                cornerRadiusDp = prefs.widgetCornerRadiusDp,
                widthDp = minWidthDp,
                heightDp = minHeightDp,
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion
            )
            views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)

            val isVinylStyle = cfg.coverStyle == WidgetInstanceCoverStyle.VINYL
            val rotationDeg = vinylRotationDeg ?: if (state.isPlaying) ((state.positionMs / 50L) % 360L).toFloat() else 0f
            val coverDp = when {
                is2x1 -> 40f
                isCompactBar -> 48f
                isNarrow -> 54f
                isTallStage -> 96f
                else -> 68f
            }
            applyAdaptiveThumbSize(views, R.id.widget_cover_art, coverDp)
            val coverThumb = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = state.coverArtBitmap,
                isVinyl = isVinylStyle,
                sizePx = if (isTallStage) 220 else if (isCompactBar) 116 else 172,
                rotationDeg = rotationDeg,
                drawTonearm = isVinylStyle
            )
            views.setViewVisibility(R.id.widget_cover_art, if (is2x1 && minWidthDp < 135) View.GONE else View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_cover_art, coverThumb)

            val isLight = cfg.themeColor == WidgetInstanceThemeColor.LIGHT
            val isPinkYellow = cfg.themeColor == WidgetInstanceThemeColor.PINK_YELLOW
            val titleColor = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")
            val subColor = if (isLight) Color.parseColor("#5A5D6A") else Color.parseColor("#D4FFFFFF")
            val lyricColor = when {
                isLight -> Color.parseColor("#18181B")
                isPinkYellow -> Color.parseColor("#FFFFFFFF")
                else -> prefs.widgetAccentColor.colorHex
            }
            val tint = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFFFFFF")

            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)
            views.setTextColor(R.id.widget_track_title, titleColor)
            views.setTextColor(R.id.widget_track_artist, subColor)
            views.setTextColor(R.id.widget_current_line, lyricColor)
            views.setTextColor(R.id.widget_translation_line, subColor)
            views.setTextColor(R.id.widget_next_line, subColor)

            views.setViewVisibility(R.id.widget_header_row, if (is2x1) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton && !isNarrow) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_btn_settings, if (!is2x1) View.VISIBLE else View.GONE)

            if (!cfg.showLyrics) {
                views.setViewVisibility(R.id.widget_current_line, if (is2x1) View.VISIBLE else View.GONE)
                if (is2x1) {
                    views.setTextViewText(R.id.widget_current_line, state.displayTitle)
                    views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, 14f)
                    views.setInt(R.id.widget_current_line, "setMaxLines", 1)
                }
                views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                views.setViewVisibility(R.id.widget_next_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_current_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_current_line, state.displayCurrentLine)
                val mainSp = when {
                    isCompactBar -> 14f
                    isTallStage -> prefs.widgetFontSizeSp.coerceIn(16f, 22f)
                    else -> prefs.widgetFontSizeSp.coerceIn(13f, 18f)
                }
                views.setTextViewTextSize(R.id.widget_current_line, TypedValue.COMPLEX_UNIT_SP, mainSp)
                views.setInt(R.id.widget_current_line, "setMaxLines", if (isCompactBar) 1 else if (isTallStage) 3 else 2)

                val trans = state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                val showTrans = cfg.showTranslation && trans != null && !isCompactBar
                if (showTrans) {
                    views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_translation_line, trans)
                } else {
                    views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                }

                val nextLine = if (isTallStage) {
                    state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                } else {
                    null
                }
                if (nextLine.isNullOrBlank()) {
                    views.setViewVisibility(R.id.widget_next_line, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_next_line, nextLine)
                }
            }

            views.setViewVisibility(R.id.widget_controls_row, if (isCompactBar) View.GONE else View.VISIBLE)
            views.setImageViewResource(R.id.widget_btn_play_pause, if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            views.setInt(R.id.widget_btn_prev, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_next, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_refresh, "setColorFilter", tint)
            views.setInt(R.id.widget_btn_settings, "setColorFilter", tint)

            val openApp = openAppPendingIntent(context, 320 + appWidgetId)
            views.setOnClickPendingIntent(R.id.widget_control_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openApp)
            views.setOnClickPendingIntent(
                R.id.widget_btn_settings,
                openWidgetConfigPendingIntent(context, appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                controlBroadcast(context, 4500 + appWidgetId, LiveLyricsControlReceiver.ACTION_REFRESH_LYRICS)
            )
            bindTransportControls(context, views, 322)
            return views
        }

        private fun openWidgetConfigPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
            val intent = Intent(context, WidgetConfigActivity::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                4000 + appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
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

        private fun applyAdaptiveThumbSize(views: RemoteViews, viewId: Int, sizeDp: Float) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(viewId, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(viewId, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

        private fun tintLyricsControls(views: RemoteViews, color: Int) {
            views.setInt(R.id.widget_btn_prev, "setColorFilter", color)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", color)
            views.setInt(R.id.widget_btn_next, "setColorFilter", color)
            views.setInt(R.id.widget_btn_pip, "setColorFilter", color)
            views.setInt(R.id.widget_btn_refresh, "setColorFilter", color)
            views.setInt(R.id.widget_btn_settings, "setColorFilter", color)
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
            appWidgetManager.updateAppWidget(id, LyricsAppWidgetProvider.buildVinylRemoteViews(context, id, state, options))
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
        appWidgetManager.updateAppWidget(appWidgetId, LyricsAppWidgetProvider.buildVinylRemoteViews(context, appWidgetId, state, newOptions))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetInstanceConfigStore.delete(context, id)
        }
    }
}

/** Widget 3: Playback Control Widget (album cover + title/artist + current lyric + 3 transport controls). */
class PlaybackControlWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        for (id in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(id)
            appWidgetManager.updateAppWidget(id, LyricsAppWidgetProvider.buildPlaybackControlRemoteViews(context, id, state, options))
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
        appWidgetManager.updateAppWidget(appWidgetId, LyricsAppWidgetProvider.buildPlaybackControlRemoteViews(context, appWidgetId, state, newOptions))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetInstanceConfigStore.delete(context, id)
        }
    }
}
