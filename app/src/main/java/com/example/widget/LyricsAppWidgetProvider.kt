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
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsControlReceiver

enum class WidgetKind(val label: String) {
    PURE_LYRICS("純歌詞"),
    VINYL_LYRICS("黑膠歌詞"),
    PLAYBACK_STATUS("播放狀態"),
    LARGE_STAGE("大版面歌詞")
}

enum class WidgetSizeTemplate(
    val label: String,
    val providerClass: Class<out AppWidgetProvider>,
    val kind: WidgetKind
) {
    VINYL_WIDGET("黑膠歌詞", VinylWidgetProvider::class.java, WidgetKind.VINYL_LYRICS),
    LYRICS_WIDGET("純歌詞", LyricsAppWidgetProvider::class.java, WidgetKind.PURE_LYRICS),
    PLAYBACK_CONTROL_WIDGET("播放狀態", PlaybackControlWidgetProvider::class.java, WidgetKind.PLAYBACK_STATUS),
    STAGE_WIDGET("大版面歌詞", StageLyricsWidgetProvider::class.java, WidgetKind.LARGE_STAGE)
}

/**
 * Five adaptive desktop widget size tiers mapped to dedicated RemoteViews XML layouts:
 * - BAR_2X1 / BAR_4X1 -> widget_tier_bar.xml
 * - SQUARE_2X2 -> widget_tier_square.xml
 * - STANDARD_4X2 -> widget_tier_standard.xml (iOS Dynamic Lyrics flagship layout)
 * - STAGE_4X4 -> widget_tier_stage.xml (centered multi-line lyrics + bottom dock)
 */
enum class WidgetSizeTier(val layoutResId: Int) {
    BAR_2X1(R.layout.widget_tier_bar),
    BAR_4X1(R.layout.widget_tier_bar),
    SQUARE_2X2(R.layout.widget_tier_square),
    STANDARD_4X2(R.layout.widget_tier_standard),
    STAGE_4X4(R.layout.widget_tier_stage)
}

/**
 * Pure classifier mapping AppWidgetManager (minWidthDp, minHeightDp) into one of the 5 adaptive tiers.
 */
fun classifyWidgetSizeTier(minWidthDp: Int, minHeightDp: Int): WidgetSizeTier = when {
    minHeightDp < 88 -> if (minWidthDp < 185) WidgetSizeTier.BAR_2X1 else WidgetSizeTier.BAR_4X1
    minHeightDp >= 185 -> WidgetSizeTier.STAGE_4X4
    minWidthDp < 185 -> WidgetSizeTier.SQUARE_2X2
    else -> WidgetSizeTier.STANDARD_4X2
}

/**
 * Unified Home Screen App Widget Provider supporting:
 * - 4 distinct registered providers (純歌詞 / 黑膠歌詞 / 播放狀態 / 大版面歌詞)
 * - 5 adaptive sizes (2x1, 4x1, 2x2, 4x2, 4x4)
 * - 14 strictly independent per-appWidgetId settings via launcher long-press (WidgetConfigActivity)
 * - Live spinning vinyl turntable rotation & real progress bar on Playback Status widget
 */
open class LyricsAppWidgetProvider : AppWidgetProvider() {

    protected open val defaultCoverStyle: WidgetInstanceCoverStyle
        get() = WidgetInstanceCoverStyle.IMAGE

    protected open val widgetKind: WidgetKind
        get() = WidgetKind.PURE_LYRICS

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? LyricFlowApp
        val state = app?.lyricsEngine?.state?.value ?: LyricsPlaybackState()
        for (widgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            val views = buildWidgetRemoteViews(
                context = context,
                appWidgetId = widgetId,
                state = state,
                options = options,
                defaultCoverStyle = defaultCoverStyle,
                widgetKind = widgetKind
            )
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
        val views = buildWidgetRemoteViews(
            context = context,
            appWidgetId = appWidgetId,
            state = state,
            options = newOptions,
            defaultCoverStyle = defaultCoverStyle,
            widgetKind = widgetKind
        )
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetInstanceConfigStore.delete(context, id)
        }
    }

    companion object {
        val ALL_PROVIDERS: List<Class<out AppWidgetProvider>> = listOf(
            VinylWidgetProvider::class.java,
            LyricsAppWidgetProvider::class.java,
            PlaybackControlWidgetProvider::class.java,
            StageLyricsWidgetProvider::class.java
        )

        fun widgetKindForProvider(providerClassName: String?): WidgetKind = when (providerClassName) {
            VinylWidgetProvider::class.java.name -> WidgetKind.VINYL_LYRICS
            PlaybackControlWidgetProvider::class.java.name -> WidgetKind.PLAYBACK_STATUS
            StageLyricsWidgetProvider::class.java.name -> WidgetKind.LARGE_STAGE
            else -> WidgetKind.PURE_LYRICS
        }

        fun defaultCoverForProvider(
            providerClassName: String?,
            state: LyricsPlaybackState?
        ): WidgetInstanceCoverStyle = when (providerClassName) {
            VinylWidgetProvider::class.java.name -> WidgetInstanceCoverStyle.VINYL
            PlaybackControlWidgetProvider::class.java.name -> WidgetInstanceCoverStyle.IMAGE
            StageLyricsWidgetProvider::class.java.name -> WidgetInstanceCoverStyle.IMAGE
            else -> if (state?.preferences?.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC) {
                WidgetInstanceCoverStyle.VINYL
            } else {
                WidgetInstanceCoverStyle.IMAGE
            }
        }

        fun defaultShowControlsForKind(kind: WidgetKind): Boolean = kind != WidgetKind.PURE_LYRICS

        fun defaultArtworkPositionForKind(kind: WidgetKind): WidgetArtworkPosition = when (kind) {
            WidgetKind.PURE_LYRICS, WidgetKind.PLAYBACK_STATUS, WidgetKind.LARGE_STAGE -> WidgetArtworkPosition.LEFT
            WidgetKind.VINYL_LYRICS -> WidgetArtworkPosition.RIGHT
        }

        /**
         * Tier-aware defaults: any uncustomized widget rendered in BAR_2X1 or BAR_4X1 tier
         * (including a Vinyl / Playback / Stage widget resized down to 4x1) hides playback controls
         * and places artwork on the LEFT by default. Customized instances always keep saved values.
         */
        fun defaultShowControlsFor(kind: WidgetKind, tier: WidgetSizeTier): Boolean = when (tier) {
            WidgetSizeTier.BAR_2X1, WidgetSizeTier.BAR_4X1 -> false
            else -> defaultShowControlsForKind(kind)
        }

        fun defaultArtworkPositionFor(kind: WidgetKind, tier: WidgetSizeTier): WidgetArtworkPosition = when (tier) {
            WidgetSizeTier.BAR_2X1, WidgetSizeTier.BAR_4X1 -> WidgetArtworkPosition.LEFT
            else -> defaultArtworkPositionForKind(kind)
        }

        fun resolveWidgetTier(widgetKind: WidgetKind, options: Bundle?): WidgetSizeTier {
            val defaultW = 280
            val defaultH = when (widgetKind) {
                WidgetKind.PURE_LYRICS -> 64
                WidgetKind.LARGE_STAGE -> 260
                else -> 130
            }
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defaultW)
                ?.takeIf { it > 0 } ?: defaultW
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defaultH)
                ?.takeIf { it > 0 } ?: defaultH
            return when (widgetKind) {
                WidgetKind.LARGE_STAGE -> if (minHeightDp < 140) classifyWidgetSizeTier(minWidthDp, minHeightDp) else WidgetSizeTier.STAGE_4X4
                WidgetKind.PURE_LYRICS -> if (minHeightDp < 92) {
                    if (minWidthDp < 185) WidgetSizeTier.BAR_2X1 else WidgetSizeTier.BAR_4X1
                } else classifyWidgetSizeTier(minWidthDp, minHeightDp)
                else -> classifyWidgetSizeTier(minWidthDp, minHeightDp)
            }
        }

        private fun resolveInstanceConfig(
            context: Context,
            appWidgetId: Int,
            state: LyricsPlaybackState,
            fallbackCoverStyle: WidgetInstanceCoverStyle,
            widgetKind: WidgetKind,
            tier: WidgetSizeTier
        ): Pair<WidgetInstanceConfig, Boolean> {
            val defaultControls = defaultShowControlsFor(widgetKind, tier)
            val defaultArtPos = defaultArtworkPositionFor(widgetKind, tier)
            val hasSaved = WidgetInstanceConfigStore.hasSaved(context, appWidgetId)
            if (hasSaved) {
                return WidgetInstanceConfigStore.get(
                    context = context,
                    appWidgetId = appWidgetId,
                    defaultCoverStyle = fallbackCoverStyle,
                    defaultShowPlaybackControls = defaultControls,
                    defaultArtworkPosition = defaultArtPos
                ) to true
            }
            val prefs = state.preferences
            val mappedTheme = when (prefs.widgetTheme) {
                WidgetThemeStyle.WARM_LIGHT -> WidgetInstanceThemeColor.LIGHT
                WidgetThemeStyle.DARK_GLASS -> WidgetInstanceThemeColor.DARK
                WidgetThemeStyle.NEON_STAGE -> WidgetInstanceThemeColor.PINK_YELLOW
                else -> WidgetInstanceThemeColor.COVER
            }
            return WidgetInstanceConfig(
                showLyrics = true,
                showRefreshButton = true,
                showTranslation = prefs.widgetShowTranslation,
                showPlaybackControls = defaultControls,
                themeColor = mappedTheme,
                coverStyle = fallbackCoverStyle,
                artworkPosition = defaultArtPos
            ) to false
        }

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
            val fallbackCover = defaultCoverForProvider(providerClassName, state)
            val kind = widgetKindForProvider(providerClassName)
            val views = buildWidgetRemoteViews(
                context = context,
                appWidgetId = appWidgetId,
                state = state,
                options = options,
                defaultCoverStyle = fallbackCover,
                widgetKind = kind,
                vinylRotationDeg = vinylRotationDeg
            )
            runCatching { manager.updateAppWidget(appWidgetId, views) }
        }

        fun updateAllWidgets(context: Context, state: LyricsPlaybackState) {
            val manager = AppWidgetManager.getInstance(context)
            for (providerClass in ALL_PROVIDERS) {
                runCatching {
                    val ids = manager.getAppWidgetIds(ComponentName(context, providerClass))
                    val fallbackCover = defaultCoverForProvider(providerClass.name, state)
                    val kind = widgetKindForProvider(providerClass.name)
                    for (id in ids) {
                        val options = manager.getAppWidgetOptions(id)
                        val views = buildWidgetRemoteViews(context, id, state, options, fallbackCover, kind)
                        manager.updateAppWidget(id, views)
                    }
                }
            }
        }

        fun hasSpinningVinylWidgets(context: Context, state: LyricsPlaybackState? = null): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return ALL_PROVIDERS.any { providerClass ->
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(context, providerClass))
                }.getOrDefault(IntArray(0))
                val fallbackCover = defaultCoverForProvider(providerClass.name, state)
                ids.any { id ->
                    if (WidgetInstanceConfigStore.hasSaved(context, id)) {
                        WidgetInstanceConfigStore.get(context, id, fallbackCover).coverStyle == WidgetInstanceCoverStyle.VINYL
                    } else {
                        fallbackCover == WidgetInstanceCoverStyle.VINYL
                    }
                }
            }
        }

        fun updateSpinningWidgets(
            context: Context,
            state: LyricsPlaybackState,
            rotationDeg: Float
        ) {
            val manager = AppWidgetManager.getInstance(context)
            for (providerClass in ALL_PROVIDERS) {
                runCatching {
                    val ids = manager.getAppWidgetIds(ComponentName(context, providerClass))
                    val fallbackCover = defaultCoverForProvider(providerClass.name, state)
                    val kind = widgetKindForProvider(providerClass.name)
                    for (id in ids) {
                        val options = manager.getAppWidgetOptions(id)
                        val tier = resolveWidgetTier(kind, options)
                        val (cfg, _) = resolveInstanceConfig(context, id, state, fallbackCover, kind, tier)
                        if (cfg.coverStyle == WidgetInstanceCoverStyle.VINYL) {
                            val views = buildWidgetRemoteViews(
                                context = context,
                                appWidgetId = id,
                                state = state,
                                options = options,
                                defaultCoverStyle = fallbackCover,
                                widgetKind = kind,
                                vinylRotationDeg = rotationDeg
                            )
                            manager.updateAppWidget(id, views)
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

        private fun formatDurationMs(ms: Long): String {
            val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
            val mins = totalSec / 60
            val secs = totalSec % 60
            return "%d:%02d".format(mins, secs)
        }

        internal fun buildWidgetRemoteViews(
            context: Context,
            appWidgetId: Int,
            state: LyricsPlaybackState,
            options: Bundle?,
            defaultCoverStyle: WidgetInstanceCoverStyle = WidgetInstanceCoverStyle.VINYL,
            widgetKind: WidgetKind = WidgetKind.VINYL_LYRICS,
            vinylRotationDeg: Float? = null
        ): RemoteViews {
            val defaultW = if (widgetKind == WidgetKind.LARGE_STAGE) 280 else 280
            val defaultH = when (widgetKind) {
                WidgetKind.PURE_LYRICS -> 64
                WidgetKind.LARGE_STAGE -> 260
                else -> 130
            }
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defaultW)
                ?.takeIf { it > 0 } ?: defaultW
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defaultH)
                ?.takeIf { it > 0 } ?: defaultH

            val tier = resolveWidgetTier(widgetKind, options)

            val usePlaybackLayout = (widgetKind == WidgetKind.PLAYBACK_STATUS && tier != WidgetSizeTier.BAR_2X1 && tier != WidgetSizeTier.BAR_4X1)
            val layoutId = if (usePlaybackLayout) R.layout.widget_tier_playback else tier.layoutResId
            val views = RemoteViews(context.packageName, layoutId)

            val prefs = state.preferences
            val (cfg, hasSaved) = resolveInstanceConfig(context, appWidgetId, state, defaultCoverStyle, widgetKind, tier)
            val useTransparent = !hasSaved && (
                prefs.widgetLayoutPreset == WidgetLayoutPreset.MINIMAL_TRANSPARENT ||
                    prefs.widgetTheme == WidgetThemeStyle.TRANSPARENT
                )

            // 1. Background using per-instance themeColor, cornerRadiusDp, bgDimOpacity, and cover bitmap
            val bgBitmap = if (useTransparent) {
                null
            } else {
                WidgetBackgroundRenderer.renderInstanceBackground(
                    themeColor = cfg.themeColor,
                    cornerRadiusDp = cfg.cornerRadiusDp.coerceIn(4f, 34f),
                    widthDp = minWidthDp,
                    heightDp = minHeightDp,
                    coverBitmap = state.coverArtBitmap,
                    coverVersion = state.coverVersion,
                    bgDimOpacity = cfg.bgDimOpacity
                )
            }
            if (bgBitmap == null) {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            }

            // 2. Palette & text colors
            val isLight = !useTransparent && cfg.themeColor == WidgetInstanceThemeColor.LIGHT
            val isPinkYellow = !useTransparent && cfg.themeColor == WidgetInstanceThemeColor.PINK_YELLOW
            val headerColor = if (isLight) Color.parseColor("#474954") else Color.parseColor("#DCFFFFFF")
            val subColor = if (isLight) Color.parseColor("#636674") else Color.parseColor("#C2FFFFFF")
            val contextLineColor = if (isLight) Color.parseColor("#7818181B") else Color.parseColor("#9EFFFFFF")
            val distantLineColor = if (isLight) Color.parseColor("#5218181B") else Color.parseColor("#66FFFFFF")
            val translationColor = if (isLight) Color.parseColor("#3E404C") else Color.parseColor("#E6FFFFFF")
            val currentLyricColor = when {
                isLight -> Color.parseColor("#141418")
                isPinkYellow -> Color.parseColor("#FFFFFFFF")
                else -> Color.parseColor("#FFFDF5")
            }
            val iconTint = if (isLight) Color.parseColor("#18181B") else Color.parseColor("#FFFDF5")

            // 3. Artwork: vinyl turntable or rounded square cover (with per-instance vinylSizeDp)
            val isVinyl = cfg.coverStyle == WidgetInstanceCoverStyle.VINYL
            val rotationDeg = vinylRotationDeg ?: if (state.isPlaying) {
                ((state.positionMs / 50L) % 360L).toFloat()
            } else {
                0f
            }
            val artSizePx = when {
                usePlaybackLayout -> 180
                tier == WidgetSizeTier.BAR_2X1 -> 96
                tier == WidgetSizeTier.BAR_4X1 -> 112
                tier == WidgetSizeTier.SQUARE_2X2 -> 128
                tier == WidgetSizeTier.STANDARD_4X2 -> (cfg.vinylSizeDp * 2.2f).toInt().coerceIn(140, 260)
                else -> 136
            }
            val artDp = when {
                usePlaybackLayout -> minOf(78f, cfg.vinylSizeDp.coerceIn(64f, 88f))
                tier == WidgetSizeTier.BAR_2X1 -> 34f
                tier == WidgetSizeTier.BAR_4X1 -> 42f
                tier == WidgetSizeTier.SQUARE_2X2 -> 42f
                tier == WidgetSizeTier.STANDARD_4X2 -> minOf(cfg.vinylSizeDp, (minHeightDp - 14f).coerceIn(64f, 126f))
                else -> minOf(56f, (cfg.vinylSizeDp * 0.52f).coerceIn(44f, 64f))
            }
            val artBitmap = WidgetBackgroundRenderer.renderCoverOrVinylThumb(
                coverBitmap = state.coverArtBitmap,
                isVinyl = isVinyl,
                sizePx = artSizePx,
                rotationDeg = rotationDeg,
                drawTonearm = isVinyl && tier != WidgetSizeTier.BAR_2X1
            )

            // Artwork LEFT/RIGHT switching supported across ALL 5 widget layouts
            val placeLeft = cfg.artworkPosition == WidgetArtworkPosition.LEFT
            if (placeLeft) {
                applyAdaptiveSize(views, R.id.widget_artwork_left, artDp)
                views.setImageViewBitmap(R.id.widget_artwork_left, artBitmap)
                views.setViewVisibility(R.id.widget_artwork_left, View.VISIBLE)
                views.setViewVisibility(R.id.widget_artwork, View.GONE)
            } else {
                applyAdaptiveSize(views, R.id.widget_artwork, artDp)
                views.setImageViewBitmap(R.id.widget_artwork, artBitmap)
                views.setViewVisibility(R.id.widget_artwork, View.VISIBLE)
                views.setViewVisibility(R.id.widget_artwork_left, View.GONE)
            }

            // 4. Shared text values respecting per-instance secondLineMode & showTranslation
            val title = state.displayTitle.trim().ifBlank { context.getString(R.string.app_name) }
            val artist = state.displayArtist.trim()
            val trackHeader = if (artist.isNotBlank() && artist != "選擇歌曲或連結播放器") {
                "$title - $artist"
            } else {
                title
            }
            val currentLyric = when {
                cfg.showLyrics -> state.displayCurrentLine
                cfg.showTitle -> title
                else -> ""
            }
            val rawTranslation = if (cfg.showLyrics && cfg.showTranslation) {
                state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
            } else null
            val rawNextLine = if (cfg.showLyrics && !state.isCurrentInstrumental) {
                state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
            } else null
            val prevLine = if (cfg.showLyrics) {
                state.displayPreviousLine?.takeIf { it.isNotBlank() && it != "♪" }
            } else null
            val nextLine2 = if (cfg.showLyrics && !state.isCurrentInstrumental) {
                state.document?.lines?.getOrNull(state.currentLineIndex + 2)
                    ?.text
                    ?.takeIf { it.isNotBlank() && it != "♪" }
                    ?.let { ChineseConverter.convert(it, prefs.chineseMode) }
            } else null

            val resolvedTranslation = when (cfg.secondLineMode) {
                WidgetSecondLineMode.NONE -> null
                WidgetSecondLineMode.TRANSLATION -> rawTranslation
                WidgetSecondLineMode.NEXT_LINE -> if (cfg.showTranslation) rawTranslation else null
            }
            val resolvedNextLine = when (cfg.secondLineMode) {
                WidgetSecondLineMode.NONE -> null
                WidgetSecondLineMode.NEXT_LINE -> rawNextLine
                WidgetSecondLineMode.TRANSLATION -> null
            }

            val instanceGravity = when (cfg.textAlign) {
                WidgetTextAlign.RIGHT -> Gravity.END
                WidgetTextAlign.CENTER -> Gravity.CENTER_HORIZONTAL
                WidgetTextAlign.LEFT -> Gravity.START
            }

            // 5. Layout binding
            if (usePlaybackLayout) {
                views.setViewVisibility(R.id.widget_track_header, if (cfg.showTitle) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_track_sub, if (cfg.showTitle) View.VISIBLE else View.GONE)
                views.setViewVisibility(
                    R.id.widget_header_row,
                    if (cfg.showTitle || cfg.showRefreshButton) View.VISIBLE else View.GONE
                )
                views.setTextViewText(R.id.widget_track_header, title)
                views.setTextColor(R.id.widget_track_header, currentLyricColor)
                views.setTextViewText(R.id.widget_track_sub, artist.ifBlank { "詞韻" })
                views.setTextColor(R.id.widget_track_sub, subColor)

                views.setViewVisibility(R.id.widget_current_line, if (cfg.showLyrics) View.VISIBLE else View.GONE)
                views.setTextViewText(R.id.widget_current_line, currentLyric)
                views.setTextColor(R.id.widget_current_line, headerColor)
                views.setTextViewTextSize(
                    R.id.widget_current_line,
                    TypedValue.COMPLEX_UNIT_SP,
                    cfg.fontSizeSp.coerceIn(12f, 18f)
                )
                views.setInt(R.id.widget_current_line, "setGravity", instanceGravity)

                val durationMs = state.document?.durationMs?.takeIf { it > 0L } ?: 0L
                val posMs = state.effectivePositionMs.coerceAtLeast(0L)
                val progress = if (durationMs > 0L) ((posMs * 1000L) / durationMs).toInt().coerceIn(0, 1000) else 0
                views.setProgressBar(R.id.widget_progress_bar, 1000, progress, false)
                views.setTextViewText(R.id.widget_time_elapsed, formatDurationMs(posMs))
                views.setTextViewText(R.id.widget_time_total, formatDurationMs(durationMs))
                views.setTextColor(R.id.widget_time_elapsed, subColor)
                views.setTextColor(R.id.widget_time_total, subColor)

                views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_controls_row, if (cfg.showPlaybackControls) View.VISIBLE else View.GONE)
            } else {
                when (tier) {
                    WidgetSizeTier.BAR_2X1, WidgetSizeTier.BAR_4X1 -> {
                        val is2x1 = tier == WidgetSizeTier.BAR_2X1
                        views.setTextViewText(R.id.widget_current_line, currentLyric)
                        views.setTextColor(R.id.widget_current_line, currentLyricColor)
                        views.setTextViewTextSize(
                            R.id.widget_current_line,
                            TypedValue.COMPLEX_UNIT_SP,
                            if (is2x1) cfg.fontSizeSp.coerceIn(12.5f, 16f) else cfg.fontSizeSp.coerceIn(13f, 20f)
                        )
                        views.setInt(R.id.widget_current_line, "setGravity", instanceGravity)
                        val secondary = if (!is2x1) {
                            resolvedTranslation ?: resolvedNextLine ?: if (!cfg.showLyrics) artist.takeIf { it.isNotBlank() } else null
                        } else null
                        if (!secondary.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_secondary_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_secondary_line, secondary)
                            views.setTextColor(R.id.widget_secondary_line, translationColor)
                            views.setInt(R.id.widget_secondary_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_secondary_line, View.GONE)
                        }
                        val showTransport = cfg.showPlaybackControls
                        val showRefresh = !is2x1 && cfg.showRefreshButton
                        views.setViewVisibility(R.id.widget_btn_prev, if (showTransport && !is2x1) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_play_pause, if (showTransport) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_next, if (showTransport && !is2x1) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_refresh, if (showRefresh) View.VISIBLE else View.GONE)
                        views.setViewVisibility(
                            R.id.widget_controls_row,
                            if (showTransport || showRefresh) View.VISIBLE else View.GONE
                        )
                    }

                    WidgetSizeTier.SQUARE_2X2 -> {
                        views.setViewVisibility(R.id.widget_header_row, View.VISIBLE)
                        views.setViewVisibility(R.id.widget_track_header, if (cfg.showTitle) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.widget_track_header, trackHeader)
                        views.setTextColor(R.id.widget_track_header, headerColor)

                        views.setViewVisibility(
                            R.id.widget_current_line,
                            if (cfg.showLyrics || cfg.showTitle) View.VISIBLE else View.GONE
                        )
                        views.setTextViewText(R.id.widget_current_line, currentLyric)
                        views.setTextColor(R.id.widget_current_line, currentLyricColor)
                        views.setTextViewTextSize(
                            R.id.widget_current_line,
                            TypedValue.COMPLEX_UNIT_SP,
                            cfg.fontSizeSp.coerceIn(13f, 19f)
                        )
                        views.setInt(R.id.widget_current_line, "setGravity", instanceGravity)
                        val secondary = resolvedTranslation ?: resolvedNextLine
                        if (!secondary.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_secondary_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_secondary_line, secondary)
                            views.setTextColor(
                                R.id.widget_secondary_line,
                                if (resolvedTranslation != null) translationColor else contextLineColor
                            )
                            views.setInt(R.id.widget_secondary_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_secondary_line, View.GONE)
                        }

                        views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_controls_row, if (cfg.showPlaybackControls) View.VISIBLE else View.GONE)
                    }

                    WidgetSizeTier.STANDARD_4X2 -> {
                        views.setViewVisibility(
                            R.id.widget_header_row,
                            if (cfg.showTitle || cfg.showRefreshButton) View.VISIBLE else View.GONE
                        )
                        views.setViewVisibility(R.id.widget_track_header, if (cfg.showTitle) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.widget_track_header, trackHeader)
                        views.setTextColor(R.id.widget_track_header, headerColor)

                        views.setViewVisibility(
                            R.id.widget_current_line,
                            if (cfg.showLyrics || cfg.showTitle) View.VISIBLE else View.GONE
                        )
                        views.setTextViewText(R.id.widget_current_line, currentLyric)
                        views.setTextColor(R.id.widget_current_line, currentLyricColor)
                        views.setTextViewTextSize(
                            R.id.widget_current_line,
                            TypedValue.COMPLEX_UNIT_SP,
                            cfg.fontSizeSp.coerceIn(13f, 24f)
                        )
                        views.setInt(R.id.widget_current_line, "setGravity", instanceGravity)

                        if (!resolvedTranslation.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_translation_line, resolvedTranslation)
                            views.setTextColor(R.id.widget_translation_line, translationColor)
                            views.setInt(R.id.widget_translation_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                        }

                        val showNext = !resolvedNextLine.isNullOrBlank() && (resolvedTranslation == null || minHeightDp >= 145)
                        if (showNext && resolvedNextLine != null) {
                            views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_next_line, resolvedNextLine)
                            views.setTextColor(R.id.widget_next_line, contextLineColor)
                            views.setInt(R.id.widget_next_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_next_line, View.GONE)
                        }

                        views.setViewVisibility(R.id.widget_btn_refresh, if (cfg.showRefreshButton) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_controls_row, if (cfg.showPlaybackControls) View.VISIBLE else View.GONE)
                    }

                    WidgetSizeTier.STAGE_4X4 -> {
                        views.setViewVisibility(R.id.widget_header_row, if (cfg.showTitle) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.widget_track_header, title)
                        views.setTextColor(R.id.widget_track_header, currentLyricColor)
                        views.setTextViewText(R.id.widget_track_sub, artist.ifBlank { "詞韻" })
                        views.setTextColor(R.id.widget_track_sub, subColor)

                        if (!prevLine.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_prev_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_prev_line, prevLine)
                            views.setTextColor(R.id.widget_prev_line, contextLineColor)
                            views.setInt(R.id.widget_prev_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_prev_line, View.GONE)
                        }

                        views.setTextViewText(R.id.widget_current_line, currentLyric)
                        views.setTextColor(R.id.widget_current_line, currentLyricColor)
                        views.setTextViewTextSize(
                            R.id.widget_current_line,
                            TypedValue.COMPLEX_UNIT_SP,
                            (cfg.fontSizeSp + 3f).coerceIn(16f, 27f)
                        )
                        views.setInt(R.id.widget_current_line, "setGravity", instanceGravity)

                        if (!resolvedTranslation.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_translation_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_translation_line, resolvedTranslation)
                            views.setTextColor(R.id.widget_translation_line, translationColor)
                            views.setInt(R.id.widget_translation_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_translation_line, View.GONE)
                        }

                        if (!resolvedNextLine.isNullOrBlank()) {
                            views.setViewVisibility(R.id.widget_next_line, View.VISIBLE)
                            views.setTextViewText(R.id.widget_next_line, resolvedNextLine)
                            views.setTextColor(R.id.widget_next_line, contextLineColor)
                            views.setInt(R.id.widget_next_line, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_next_line, View.GONE)
                        }

                        if (!nextLine2.isNullOrBlank() && minHeightDp >= 220 && cfg.secondLineMode != WidgetSecondLineMode.NONE) {
                            views.setViewVisibility(R.id.widget_next_line_2, View.VISIBLE)
                            views.setTextViewText(R.id.widget_next_line_2, nextLine2)
                            views.setTextColor(R.id.widget_next_line_2, distantLineColor)
                            views.setInt(R.id.widget_next_line_2, "setGravity", instanceGravity)
                        } else {
                            views.setViewVisibility(R.id.widget_next_line_2, View.GONE)
                        }

                        val showTransport = cfg.showPlaybackControls
                        val showRefresh = cfg.showRefreshButton
                        views.setViewVisibility(R.id.widget_btn_prev, if (showTransport) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_play_pause, if (showTransport) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_next, if (showTransport) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_refresh, if (showRefresh) View.VISIBLE else View.GONE)
                        views.setViewVisibility(
                            R.id.widget_controls_row,
                            if (showTransport || showRefresh) View.VISIBLE else View.GONE
                        )
                    }
                }
            }

            // 6. Common transport icons, tints & click actions
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            )
            views.setInt(R.id.widget_btn_prev, "setColorFilter", iconTint)
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", iconTint)
            views.setInt(R.id.widget_btn_next, "setColorFilter", iconTint)
            views.setInt(R.id.widget_btn_refresh, "setColorFilter", iconTint)

            val openApp = openAppPendingIntent(context, 300 + appWidgetId)
            val artworkIntent = if (isVinyl) {
                controlBroadcast(context, 4100 + appWidgetId, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            } else {
                openApp
            }
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_lyrics_area, openApp)
            views.setOnClickPendingIntent(R.id.widget_artwork, artworkIntent)
            views.setOnClickPendingIntent(R.id.widget_artwork_left, artworkIntent)
            views.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                controlBroadcast(context, 4200 + appWidgetId, LiveLyricsControlReceiver.ACTION_PREV_TRACK)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                controlBroadcast(context, 4300 + appWidgetId, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                controlBroadcast(context, 4400 + appWidgetId, LiveLyricsControlReceiver.ACTION_NEXT_TRACK)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                controlBroadcast(context, 4500 + appWidgetId, LiveLyricsControlReceiver.ACTION_REFRESH_LYRICS)
            )

            return views
        }

        private fun applyAdaptiveSize(views: RemoteViews, viewId: Int, sizeDp: Float) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(viewId, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(viewId, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
            }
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

/**
 * Widget 1: Vinyl Turntable Lyrics Widget (4x2, defaults to VINYL cover style).
 */
class VinylWidgetProvider : LyricsAppWidgetProvider() {
    override val defaultCoverStyle: WidgetInstanceCoverStyle
        get() = WidgetInstanceCoverStyle.VINYL
    override val widgetKind: WidgetKind
        get() = WidgetKind.VINYL_LYRICS
}

/**
 * Widget 3: Playback Status Widget (4x2, cover + title/artist + real ProgressBar + controls).
 */
class PlaybackControlWidgetProvider : LyricsAppWidgetProvider() {
    override val defaultCoverStyle: WidgetInstanceCoverStyle
        get() = WidgetInstanceCoverStyle.IMAGE
    override val widgetKind: WidgetKind
        get() = WidgetKind.PLAYBACK_STATUS
}

/**
 * Widget 4: Large 4x4 Stage Lyrics Widget (centered multi-line lyrics + bottom track & controls dock).
 */
class StageLyricsWidgetProvider : LyricsAppWidgetProvider() {
    override val defaultCoverStyle: WidgetInstanceCoverStyle
        get() = WidgetInstanceCoverStyle.IMAGE
    override val widgetKind: WidgetKind
        get() = WidgetKind.LARGE_STAGE
}
