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

enum class WidgetSizeTemplate(val label: String, val providerClass: Class<out LyricsAppWidgetProvider>) {
    BAR_4X1("4×1 單行歌詞條", LyricsBarWidgetProvider::class.java),
    STANDARD_4X2("4×2 經典卡片", LyricsAppWidgetProvider::class.java),
    LARGE_4X4("4×4 大字舞台", LyricsLargeWidgetProvider::class.java)
}

/**
 * Multi-size, borderless Home Screen App Widget displaying real-time synchronized lyrics.
 * Automatically adapts layout density to each widget's actual resized dimensions (2x1 up to 5x5)
 * and renders crisp rounded Bitmap backgrounds (including blurred album art, glass, neon, ocean,
 * warm ivory, or pure transparent floating text).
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
            val views = buildRemoteViews(context, state, options)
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
        val views = buildRemoteViews(context, state, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    companion object {
        private val ALL_PROVIDERS = listOf(
            LyricsAppWidgetProvider::class.java,
            LyricsBarWidgetProvider::class.java,
            LyricsLargeWidgetProvider::class.java
        )

        fun updateAllWidgets(context: Context, state: LyricsPlaybackState) {
            val manager = AppWidgetManager.getInstance(context)
            for (providerClass in ALL_PROVIDERS) {
                val component = ComponentName(context, providerClass)
                val widgetIds = manager.getAppWidgetIds(component)
                for (id in widgetIds) {
                    val options = manager.getAppWidgetOptions(id)
                    val views = buildRemoteViews(context, state, options)
                    manager.updateAppWidget(id, views)
                }
            }
        }

        fun getActiveWidgetCount(context: Context): Int {
            val manager = AppWidgetManager.getInstance(context)
            return ALL_PROVIDERS.sumOf { providerClass ->
                manager.getAppWidgetIds(ComponentName(context, providerClass)).size
            }
        }

        fun requestPinWidget(
            context: Context,
            template: WidgetSizeTemplate = WidgetSizeTemplate.STANDARD_4X2
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, template.providerClass)
            return manager.requestPinAppWidget(provider, null, null)
        }

        private fun buildRemoteViews(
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

            // Adaptive container padding based on resized widget dimensions
            val density = context.resources.displayMetrics.density
            val hPadPx = ((if (isNarrow) 8f else if (isTallStage) 18f else 13f) * density).toInt()
            val vPadPx = ((if (isCompactBar) 5f else if (isTallStage) 16f else 10f) * density).toInt()
            views.setViewPadding(R.id.widget_content_container, hPadPx, vPadPx, hPadPx, vPadPx)

            val preset = prefs.widgetLayoutPreset
            val effectiveTheme = when {
                preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT -> WidgetThemeStyle.TRANSPARENT
                preset == WidgetLayoutPreset.VINYL_DISC && prefs.widgetTheme != WidgetThemeStyle.ALBUM_BLUR -> WidgetThemeStyle.VINYL_CARD
                else -> prefs.widgetTheme
            }

            // Borderless Bitmap background (works reliably across One UI & all launchers!)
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

            // Optional Album Cover or Vinyl Disc thumbnail
            val showThumb = (preset == WidgetLayoutPreset.COVER_CONTROLS || preset == WidgetLayoutPreset.VINYL_DISC) && !isNarrow
            if (showThumb) {
                val thumbBmp = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                    coverBitmap = state.coverArtBitmap,
                    isVinyl = preset == WidgetLayoutPreset.VINYL_DISC,
                    sizePx = (if (isCompactBar) 96 else 144)
                )
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_cover_or_vinyl, thumbBmp)
            } else {
                views.setViewVisibility(R.id.widget_cover_or_vinyl, View.GONE)
            }

            // Text colors respecting light vs dark/album/transparent surfaces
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
            tintControls(views, controlTint)

            // Alignment (default to start when thumbnail sits on the left for cleaner balance)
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

            // Responsive section visibility respecting preset + user toggles + actual resized height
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

            // Content & size-adaptive typography
            views.setTextViewText(R.id.widget_track_title, state.displayTitle)
            views.setTextViewText(R.id.widget_track_artist, state.displayArtist)

            val prev = if (showPrev) state.displayPreviousLine else null
            if (prev.isNullOrBlank()) {
                views.setViewVisibility(R.id.widget_prev_line, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_prev_line, View.VISIBLE)
                views.setTextViewText(R.id.widget_prev_line, prev)
                views.setTextViewTextSize(
                    R.id.widget_prev_line,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (isTallStage) 14f else 12f
                )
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

            // Translation line: never leave blank space if absent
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
                views.setTextViewTextSize(
                    R.id.widget_translation_line,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (isTallStage) 14f else 12f
                )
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
                views.setTextViewTextSize(
                    R.id.widget_next_line,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (isTallStage) 14f else 12f
                )
            }

            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            )

            // Click actions
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                300,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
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

            views.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                controlBroadcast(context, 302, LiveLyricsControlReceiver.ACTION_PREV_TRACK)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                controlBroadcast(context, 303, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                controlBroadcast(context, 304, LiveLyricsControlReceiver.ACTION_NEXT_TRACK)
            )

            return views
        }

        private fun tintControls(views: RemoteViews, color: Int) {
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

/** Compact 4x1 Lyrics Bar widget entry point (freely resizable 2x1–5x2). */
class LyricsBarWidgetProvider : LyricsAppWidgetProvider()

/** Large 4x4 Lyrics Stage widget entry point (freely resizable 3x2–5x5). */
class LyricsLargeWidgetProvider : LyricsAppWidgetProvider()
