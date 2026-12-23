package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AutoCloseDurationMode
import com.example.data.model.ChineseConversionMode
import com.example.data.model.DisplayPreferences
import com.example.data.model.IslandFontSizeMode
import com.example.data.model.IslandWidthMode
import com.example.data.model.LyricFontPreset
import com.example.data.model.LyricSelectionStrategy
import com.example.data.model.LyricSourceConfig
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.MatchQualityLevel
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipAspectMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.RhythmSourceMode
import com.example.data.model.StageBackgroundStyle
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.UnavailableLyricAction
import com.example.data.model.WidgetAccentColor
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lyricPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "lyricflow_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LIVE_NOTIF_ENABLED = booleanPreferencesKey("live_notif_enabled")
        val NOTIF_STYLE_MODE = stringPreferencesKey("notif_style_mode")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")
        val TRANSLATION_DISPLAY_MODE = stringPreferencesKey("translation_display_mode")
        val AUTO_TRANSLATE_ENABLED = booleanPreferencesKey("auto_translate_enabled")
        val TRANSLATION_TARGET_LANG = stringPreferencesKey("translation_target_lang")
        val SHOW_PROGRESS_NOTIF = booleanPreferencesKey("show_progress_notif")
        val WORD_BY_WORD = booleanPreferencesKey("word_by_word_enabled")
        val PREFER_WORD_BY_WORD = booleanPreferencesKey("prefer_word_by_word_lyrics")
        val AUDIO_PULSE = booleanPreferencesKey("audio_pulse_enabled")
        val AUDIO_PULSE_INTENSITY = floatPreferencesKey("audio_pulse_intensity")
        val AUDIO_PULSE_STRENGTH_PCT = intPreferencesKey("audio_pulse_strength_pct")
        val FLOW_STRENGTH_PCT = intPreferencesKey("flow_strength_pct")
        val STAGE_ANCHOR_FRACTION = floatPreferencesKey("stage_anchor_fraction")
        val STAGE_FONT_SIZE = floatPreferencesKey("stage_font_size_sp")
        val STAGE_TEXT_ALIGN = stringPreferencesKey("stage_text_align_mode")
        val STAGE_ACCENT_COLOR = stringPreferencesKey("stage_accent_color")
        val STAGE_LINE_SPACING = stringPreferencesKey("stage_line_spacing")
        val STAGE_SHOW_PRONUNCIATION = booleanPreferencesKey("stage_show_pronunciation")
        val STAGE_SHOW_BG_VOCALS = booleanPreferencesKey("stage_show_bg_vocals")
        val STAGE_SHOW_ACTIVE_CARD = booleanPreferencesKey("stage_show_active_card")
        val STAGE_BG_DIM = floatPreferencesKey("stage_bg_dim_opacity")
        val STAGE_FONT_PRESET = stringPreferencesKey("stage_font_preset")
        val STAGE_CUSTOM_FONT_PATH = stringPreferencesKey("stage_custom_font_path")
        val STAGE_CUSTOM_FONT_NAME = stringPreferencesKey("stage_custom_font_name")
        val STAGE_FONT_WEIGHT_VALUE = intPreferencesKey("stage_font_weight_value")
        val STAGE_LETTER_SPACING_EM = floatPreferencesKey("stage_letter_spacing_em")
        val STAGE_LINE_HEIGHT_MULT = floatPreferencesKey("stage_line_height_mult")
        val STAGE_BG_STYLE = stringPreferencesKey("stage_background_style")
        val PIP_BG_STYLE = stringPreferencesKey("pip_background_style")
        val LIQUID_GLASS_STRENGTH = floatPreferencesKey("liquid_glass_strength")
        val HDR_GLOW_INTENSITY = floatPreferencesKey("hdr_glow_intensity")
        val BLUETOOTH_LYRICS_ENABLED = booleanPreferencesKey("bluetooth_lyrics_enabled")
        val WIDGET_THEME = stringPreferencesKey("widget_theme")
        val WIDGET_LAYOUT_PRESET = stringPreferencesKey("widget_layout_preset")
        val WIDGET_BG_OPACITY = floatPreferencesKey("widget_bg_opacity")
        val WIDGET_CORNER_RADIUS = floatPreferencesKey("widget_corner_radius")
        val WIDGET_FONT_SIZE = floatPreferencesKey("widget_font_size")
        val WIDGET_TEXT_ALIGN = stringPreferencesKey("widget_text_align")
        val WIDGET_ACCENT_COLOR = stringPreferencesKey("widget_accent_color")
        val WIDGET_SHOW_HEADER = booleanPreferencesKey("widget_show_header")
        val WIDGET_SHOW_CONTROLS = booleanPreferencesKey("widget_show_controls")
        val WIDGET_SHOW_CONTEXT = booleanPreferencesKey("widget_show_context")
        val WIDGET_SHOW_SECOND_LINE = booleanPreferencesKey("widget_show_second_line")
        val WIDGET_SHOW_TRANSLATION = booleanPreferencesKey("widget_show_translation")
        val PIP_ASPECT_MODE = stringPreferencesKey("pip_aspect_mode")
        val PIP_STYLE_MODE = stringPreferencesKey("pip_style_mode")
        val PIP_SECOND_LINE_MODE = stringPreferencesKey("pip_second_line_mode")
        val PIP_CORNER_RADIUS = floatPreferencesKey("pip_corner_radius_dp")
        val PIP_COVER_SIZE_DP = floatPreferencesKey("pip_cover_size_dp")
        val AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip")
        val PIP_FONT_SIZE = floatPreferencesKey("pip_font_size_sp")
        val PIP_TEXT_ALIGN = stringPreferencesKey("pip_text_align")
        val PIP_ACCENT_COLOR = stringPreferencesKey("pip_accent_color")
        val PIP_SHOW_TRANSLATION = booleanPreferencesKey("pip_show_translation")
        val PIP_SHOW_TITLE = booleanPreferencesKey("pip_show_title")
        val PIP_SHOW_COVER = booleanPreferencesKey("pip_show_cover")
        val PIP_SHOW_BG = booleanPreferencesKey("pip_show_bg")
        val PIP_BG_DIM = floatPreferencesKey("pip_bg_dim_opacity")
        val PIP_WORD_BY_WORD = booleanPreferencesKey("pip_word_by_word")
        val RHYTHM_SOURCE_MODE = stringPreferencesKey("rhythm_source_mode")
        val CHINESE_MODE = stringPreferencesKey("chinese_mode")
        val LYRIC_OFFSET_MS = longPreferencesKey("lyric_offset_ms")
        val GLOBAL_LYRIC_DELAY_MS = longPreferencesKey("global_lyric_delay_ms")
        val FUZZY_MATCH_ENABLED = booleanPreferencesKey("fuzzy_match_enabled")
        val LIVE_ACTIVITY_AUTO_START = booleanPreferencesKey("live_activity_auto_start")
        val DEFAULT_FULLSCREEN_STAGE = booleanPreferencesKey("default_fullscreen_stage")
        val ISLAND_WIDTH_MODE = stringPreferencesKey("island_width_mode")
        val ISLAND_FONT_SIZE_MODE = stringPreferencesKey("island_font_size_mode")
        val ISLAND_USE_COVER_COLOR = booleanPreferencesKey("island_use_cover_color")
        val ISLAND_SHOW_TRANSLATION = booleanPreferencesKey("island_show_translation")
        val SHOW_REFRESH_BUTTON_ON_STAGE = booleanPreferencesKey("show_refresh_button_on_stage")
        val AUTO_CLOSE_MODE = stringPreferencesKey("auto_close_mode")
        val APPLE_MUSIC_TOKEN = stringPreferencesKey("apple_music_media_user_token")
        val MUSIXMATCH_TOKEN = stringPreferencesKey("musixmatch_user_token")
        val PLAYBACK_SOURCE_MODE = stringPreferencesKey("playback_source_mode")
        val SPOTIFY_CLIENT_ID = stringPreferencesKey("spotify_client_id")
        val SPOTIFY_ACCESS_TOKEN = stringPreferencesKey("spotify_access_token")
        val SPOTIFY_REFRESH_TOKEN = stringPreferencesKey("spotify_refresh_token")
        val SPOTIFY_EXPIRES_AT_MS = longPreferencesKey("spotify_token_expires_at_ms")
        val SPOTIFY_USER_NAME = stringPreferencesKey("spotify_user_display_name")
        val SOURCE_CONFIGS = stringPreferencesKey("lyric_source_configs_v1")
        val SELECTION_STRATEGY = stringPreferencesKey("lyric_selection_strategy")
        val MIN_MATCH_LEVEL = stringPreferencesKey("lyric_min_match_level")
        val PREFERRED_MATCH_LEVEL = stringPreferencesKey("lyric_preferred_match_level")
        val UNAVAILABLE_ACTION = stringPreferencesKey("lyric_unavailable_action")
    }

    val preferencesFlow: Flow<DisplayPreferences> = context.lyricPrefsDataStore.data.map { prefs ->
        DisplayPreferences(
            liveNotificationEnabled = prefs[Keys.LIVE_NOTIF_ENABLED] ?: false,
            notificationStyleMode = prefs[Keys.NOTIF_STYLE_MODE]?.let {
                runCatching { NotificationStyleMode.valueOf(it) }.getOrNull()
            } ?: NotificationStyleMode.LIVE_UPDATES,
            showTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true,
            translationDisplayMode = prefs[Keys.TRANSLATION_DISPLAY_MODE]?.let {
                runCatching { TranslationDisplayMode.valueOf(it) }.getOrNull()
            } ?: TranslationDisplayMode.ALL_LINES,
            autoTranslateEnabled = prefs[Keys.AUTO_TRANSLATE_ENABLED] ?: false,
            translationTargetLang = prefs[Keys.TRANSLATION_TARGET_LANG]?.let {
                runCatching { TranslationLanguage.valueOf(it) }.getOrNull()
            } ?: TranslationLanguage.ZH_TW,
            showProgressInNotification = prefs[Keys.SHOW_PROGRESS_NOTIF] ?: true,
            wordByWordEnabled = prefs[Keys.WORD_BY_WORD] ?: true,
            preferWordByWordLyrics = prefs[Keys.PREFER_WORD_BY_WORD] ?: true,
            audioPulseEnabled = prefs[Keys.AUDIO_PULSE] ?: true,
            audioPulseIntensity = ((prefs[Keys.AUDIO_PULSE_STRENGTH_PCT] ?: 70).coerceIn(0, 100)) / 100f,
            flowStrength = ((prefs[Keys.FLOW_STRENGTH_PCT] ?: 78).coerceIn(0, 100)) / 100f,
            stageAnchorFraction = (prefs[Keys.STAGE_ANCHOR_FRACTION] ?: 0.04f).coerceIn(0.0f, 0.70f),
            stageFontSizeSp = prefs[Keys.STAGE_FONT_SIZE] ?: 24f,
            stageTextAlign = prefs[Keys.STAGE_TEXT_ALIGN]?.let {
                runCatching { StageTextAlignMode.valueOf(it) }.getOrNull()
            } ?: StageTextAlignMode.LEFT,
            stageAccentColor = prefs[Keys.STAGE_ACCENT_COLOR]?.let {
                runCatching { WidgetAccentColor.valueOf(it) }.getOrNull()
            } ?: WidgetAccentColor.PURE_WHITE,
            stageLineSpacing = prefs[Keys.STAGE_LINE_SPACING]?.let {
                runCatching { StageLineSpacing.valueOf(it) }.getOrNull()
            } ?: StageLineSpacing.NORMAL,
            stageShowPronunciation = prefs[Keys.STAGE_SHOW_PRONUNCIATION] ?: false,
            stageShowBackgroundVocals = prefs[Keys.STAGE_SHOW_BG_VOCALS] ?: true,
            stageShowActiveCard = prefs[Keys.STAGE_SHOW_ACTIVE_CARD] ?: false,
            stageBgDimOpacity = prefs[Keys.STAGE_BG_DIM] ?: 0f,
            stageFontPreset = prefs[Keys.STAGE_FONT_PRESET]?.let {
                runCatching { LyricFontPreset.valueOf(it) }.getOrNull()
            } ?: LyricFontPreset.DEFAULT,
            stageCustomFontPath = prefs[Keys.STAGE_CUSTOM_FONT_PATH] ?: "",
            stageCustomFontName = prefs[Keys.STAGE_CUSTOM_FONT_NAME] ?: "",
            stageFontWeightValue = (prefs[Keys.STAGE_FONT_WEIGHT_VALUE] ?: 800).coerceIn(400, 900),
            stageLetterSpacingEm = (prefs[Keys.STAGE_LETTER_SPACING_EM] ?: 0.01f).coerceIn(-0.02f, 0.12f),
            stageLineHeightMultiplier = (prefs[Keys.STAGE_LINE_HEIGHT_MULT] ?: 1.25f).coerceIn(1.05f, 1.65f),
            stageBackgroundStyle = StageBackgroundStyle.fromStoredName(prefs[Keys.STAGE_BG_STYLE]),
            pipBackgroundStyle = StageBackgroundStyle.fromStoredName(prefs[Keys.PIP_BG_STYLE]),
            liquidGlassStrength = prefs[Keys.LIQUID_GLASS_STRENGTH] ?: 0.65f,
            hdrGlowIntensity = prefs[Keys.HDR_GLOW_INTENSITY] ?: 0.65f,
            bluetoothLyricsEnabled = prefs[Keys.BLUETOOTH_LYRICS_ENABLED] ?: false,
            widgetTheme = prefs[Keys.WIDGET_THEME]?.let {
                runCatching { WidgetThemeStyle.valueOf(it) }.getOrNull()
            } ?: WidgetThemeStyle.ALBUM_BLUR,
            widgetLayoutPreset = prefs[Keys.WIDGET_LAYOUT_PRESET]?.let {
                runCatching { WidgetLayoutPreset.valueOf(it) }.getOrNull()
            } ?: WidgetLayoutPreset.CURRENT_PLUS_NEXT,
            widgetBgOpacity = prefs[Keys.WIDGET_BG_OPACITY] ?: 0.78f,
            widgetCornerRadiusDp = prefs[Keys.WIDGET_CORNER_RADIUS] ?: 24f,
            widgetFontSizeSp = prefs[Keys.WIDGET_FONT_SIZE] ?: 18f,
            widgetTextAlign = prefs[Keys.WIDGET_TEXT_ALIGN]?.let {
                runCatching { WidgetTextAlign.valueOf(it) }.getOrNull()
            } ?: WidgetTextAlign.CENTER,
            widgetAccentColor = prefs[Keys.WIDGET_ACCENT_COLOR]?.let {
                runCatching { WidgetAccentColor.valueOf(it) }.getOrNull()
            } ?: WidgetAccentColor.PURE_WHITE,
            widgetShowHeader = prefs[Keys.WIDGET_SHOW_HEADER] ?: true,
            widgetShowControls = prefs[Keys.WIDGET_SHOW_CONTROLS] ?: true,
            widgetShowContextLines = prefs[Keys.WIDGET_SHOW_CONTEXT] ?: true,
            widgetShowSecondLine = prefs[Keys.WIDGET_SHOW_SECOND_LINE] ?: true,
            widgetShowTranslation = prefs[Keys.WIDGET_SHOW_TRANSLATION] ?: true,
            pipAspectMode = prefs[Keys.PIP_ASPECT_MODE]?.let {
                runCatching { PipAspectMode.valueOf(it) }.getOrNull()
            } ?: PipAspectMode.WIDE_BAR_21_9,
            pipStyleMode = PipStyleMode.fromStoredName(prefs[Keys.PIP_STYLE_MODE]),
            pipSecondLineMode = prefs[Keys.PIP_SECOND_LINE_MODE]?.let {
                runCatching { PipSecondLineMode.valueOf(it) }.getOrNull()
            } ?: PipSecondLineMode.NEXT_LINE,
            pipCornerRadiusDp = (prefs[Keys.PIP_CORNER_RADIUS] ?: 18f).coerceIn(0f, 32f),
            pipCoverSizeDp = (prefs[Keys.PIP_COVER_SIZE_DP] ?: 108f).coerceIn(40f, 148f),
            autoEnterPip = prefs[Keys.AUTO_ENTER_PIP] ?: true,
            pipFontSizeSp = prefs[Keys.PIP_FONT_SIZE] ?: 18f,
            pipTextAlign = prefs[Keys.PIP_TEXT_ALIGN]?.let {
                runCatching { WidgetTextAlign.valueOf(it) }.getOrNull()
            } ?: WidgetTextAlign.CENTER,
            pipAccentColor = prefs[Keys.PIP_ACCENT_COLOR]?.let {
                runCatching { WidgetAccentColor.valueOf(it) }.getOrNull()
            } ?: WidgetAccentColor.PURE_WHITE,
            pipShowTranslation = prefs[Keys.PIP_SHOW_TRANSLATION] ?: false,
            pipShowTitle = prefs[Keys.PIP_SHOW_TITLE] ?: true,
            pipShowCover = prefs[Keys.PIP_SHOW_COVER] ?: true,
            pipShowBackground = prefs[Keys.PIP_SHOW_BG] ?: true,
            pipBgDimOpacity = prefs[Keys.PIP_BG_DIM] ?: 0.22f,
            pipWordByWord = prefs[Keys.PIP_WORD_BY_WORD] ?: true,
            rhythmSourceMode = prefs[Keys.RHYTHM_SOURCE_MODE]?.let {
                runCatching { RhythmSourceMode.valueOf(it) }.getOrNull()
            } ?: RhythmSourceMode.AUTO,
            chineseMode = prefs[Keys.CHINESE_MODE]?.let {
                runCatching { ChineseConversionMode.valueOf(it) }.getOrNull()
            } ?: ChineseConversionMode.TRADITIONAL,
            lyricOffsetMs = prefs[Keys.LYRIC_OFFSET_MS] ?: 0L,
            globalLyricDelayMs = prefs[Keys.GLOBAL_LYRIC_DELAY_MS] ?: 0L,
            fuzzyMatchEnabled = prefs[Keys.FUZZY_MATCH_ENABLED] ?: true,
            liveActivityAutoStart = prefs[Keys.LIVE_ACTIVITY_AUTO_START] ?: false,
            defaultFullscreenStage = prefs[Keys.DEFAULT_FULLSCREEN_STAGE] ?: false,
            islandWidthMode = prefs[Keys.ISLAND_WIDTH_MODE]?.let {
                runCatching { IslandWidthMode.valueOf(it) }.getOrNull()
            } ?: IslandWidthMode.STANDARD,
            islandFontSizeMode = prefs[Keys.ISLAND_FONT_SIZE_MODE]?.let {
                runCatching { IslandFontSizeMode.valueOf(it) }.getOrNull()
            } ?: IslandFontSizeMode.STANDARD,
            islandUseCoverColor = prefs[Keys.ISLAND_USE_COVER_COLOR] ?: true,
            islandShowTranslation = prefs[Keys.ISLAND_SHOW_TRANSLATION] ?: true,
            showRefreshButtonOnStage = prefs[Keys.SHOW_REFRESH_BUTTON_ON_STAGE] ?: true,
            autoCloseMode = prefs[Keys.AUTO_CLOSE_MODE]?.let {
                runCatching { AutoCloseDurationMode.valueOf(it) }.getOrNull()
            } ?: AutoCloseDurationMode.NEVER,
            appleMusicToken = prefs[Keys.APPLE_MUSIC_TOKEN] ?: "",
            musixmatchToken = prefs[Keys.MUSIXMATCH_TOKEN] ?: "",
            playbackSourceMode = prefs[Keys.PLAYBACK_SOURCE_MODE]?.let {
                runCatching { PlaybackSourceMode.valueOf(it) }.getOrNull()
            } ?: PlaybackSourceMode.MEDIA_SESSION,
            spotifyClientId = prefs[Keys.SPOTIFY_CLIENT_ID] ?: "",
            spotifyAccessToken = prefs[Keys.SPOTIFY_ACCESS_TOKEN] ?: "",
            spotifyRefreshToken = prefs[Keys.SPOTIFY_REFRESH_TOKEN] ?: "",
            spotifyTokenExpiresAtMs = prefs[Keys.SPOTIFY_EXPIRES_AT_MS] ?: 0L,
            spotifyUserDisplayName = prefs[Keys.SPOTIFY_USER_NAME] ?: "",
            sourceConfigs = decodeSourceConfigs(prefs[Keys.SOURCE_CONFIGS]),
            selectionStrategy = prefs[Keys.SELECTION_STRATEGY]?.let {
                runCatching { LyricSelectionStrategy.valueOf(it) }.getOrNull()
            } ?: LyricSelectionStrategy.SOURCE_FIRST_THEN_BEST,
            minMatchLevel = prefs[Keys.MIN_MATCH_LEVEL]?.let {
                runCatching { MatchQualityLevel.valueOf(it) }.getOrNull()
            } ?: MatchQualityLevel.LOW,
            preferredMatchLevel = prefs[Keys.PREFERRED_MATCH_LEVEL]?.let {
                runCatching { MatchQualityLevel.valueOf(it) }.getOrNull()
            } ?: MatchQualityLevel.HIGH,
            unavailableAction = prefs[Keys.UNAVAILABLE_ACTION]?.let {
                runCatching { UnavailableLyricAction.valueOf(it) }.getOrNull()
            } ?: UnavailableLyricAction.STOP_AT_CURRENT
        )
    }

    suspend fun setLiveNotificationEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.LIVE_NOTIF_ENABLED] = enabled }
    }

    suspend fun setShowTranslation(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.SHOW_TRANSLATION] = show }
    }

    suspend fun setShowProgressInNotification(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.SHOW_PROGRESS_NOTIF] = show }
    }

    suspend fun setWordByWordEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WORD_BY_WORD] = enabled }
    }

    suspend fun setPreferWordByWordLyrics(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PREFER_WORD_BY_WORD] = enabled }
    }

    suspend fun setAudioPulseEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.AUDIO_PULSE] = enabled }
    }

    suspend fun setAudioPulseIntensity(intensity: Float) {
        val pct = (intensity.coerceIn(0f, 1f) * 100f).toInt().coerceIn(0, 100)
        context.lyricPrefsDataStore.edit {
            it[Keys.AUDIO_PULSE_STRENGTH_PCT] = pct
            it[Keys.AUDIO_PULSE_INTENSITY] = pct / 100f
        }
    }

    suspend fun setFlowStrength(strength: Float) {
        val pct = (strength.coerceIn(0f, 1f) * 100f).toInt().coerceIn(0, 100)
        context.lyricPrefsDataStore.edit { it[Keys.FLOW_STRENGTH_PCT] = pct }
    }

    suspend fun setStageAnchorFraction(fraction: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_ANCHOR_FRACTION] = fraction.coerceIn(0.0f, 0.70f) }
    }

    suspend fun setTranslationDisplayMode(mode: TranslationDisplayMode) {
        context.lyricPrefsDataStore.edit { it[Keys.TRANSLATION_DISPLAY_MODE] = mode.name }
    }

    suspend fun setStageFontSize(sizeSp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_FONT_SIZE] = sizeSp.coerceIn(18f, 32f) }
    }

    suspend fun setStageTextAlign(align: StageTextAlignMode) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_TEXT_ALIGN] = align.name }
    }

    suspend fun setStageAccentColor(color: WidgetAccentColor) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_ACCENT_COLOR] = color.name }
    }

    suspend fun setStageLineSpacing(spacing: StageLineSpacing) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_LINE_SPACING] = spacing.name }
    }

    suspend fun setStageShowPronunciation(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_SHOW_PRONUNCIATION] = show }
    }

    suspend fun setStageShowBackgroundVocals(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_SHOW_BG_VOCALS] = show }
    }

    suspend fun setStageShowActiveCard(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_SHOW_ACTIVE_CARD] = show }
    }

    suspend fun setStageBgDimOpacity(dim: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_BG_DIM] = dim.coerceIn(0f, 0.72f) }
    }

    suspend fun setStageFontPreset(preset: LyricFontPreset) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_FONT_PRESET] = preset.name }
    }

    suspend fun setStageCustomFont(path: String, displayName: String) {
        context.lyricPrefsDataStore.edit {
            it[Keys.STAGE_CUSTOM_FONT_PATH] = path
            it[Keys.STAGE_CUSTOM_FONT_NAME] = displayName
            it[Keys.STAGE_FONT_PRESET] = if (path.isNotBlank()) LyricFontPreset.CUSTOM.name else LyricFontPreset.DEFAULT.name
        }
    }

    suspend fun setStageFontWeightValue(weight: Int) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_FONT_WEIGHT_VALUE] = weight.coerceIn(400, 900) }
    }

    suspend fun setStageLetterSpacingEm(spacingEm: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_LETTER_SPACING_EM] = spacingEm.coerceIn(-0.02f, 0.12f) }
    }

    suspend fun setStageLineHeightMultiplier(multiplier: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_LINE_HEIGHT_MULT] = multiplier.coerceIn(1.05f, 1.65f) }
    }

    suspend fun setStageBackgroundStyle(style: StageBackgroundStyle) {
        context.lyricPrefsDataStore.edit { it[Keys.STAGE_BG_STYLE] = style.name }
    }

    suspend fun setPipBackgroundStyle(style: StageBackgroundStyle) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_BG_STYLE] = style.name }
    }

    suspend fun setLiquidGlassStrength(strength: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.LIQUID_GLASS_STRENGTH] = strength.coerceIn(0f, 1f) }
    }

    suspend fun setHdrGlowIntensity(intensity: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.HDR_GLOW_INTENSITY] = intensity.coerceIn(0f, 1f) }
    }

    suspend fun setBluetoothLyricsEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.BLUETOOTH_LYRICS_ENABLED] = enabled }
    }

    suspend fun setWidgetTheme(style: WidgetThemeStyle) {
        context.lyricPrefsDataStore.edit {
            it[Keys.WIDGET_THEME] = style.name
            if (style == WidgetThemeStyle.TRANSPARENT) {
                it[Keys.WIDGET_BG_OPACITY] = 0f
            } else if ((it[Keys.WIDGET_BG_OPACITY] ?: 0f) < 0.25f) {
                it[Keys.WIDGET_BG_OPACITY] = 0.78f
            }
        }
    }

    suspend fun setWidgetBgOpacity(opacity: Float) {
        context.lyricPrefsDataStore.edit {
            val clamped = opacity.coerceIn(0f, 1f)
            it[Keys.WIDGET_BG_OPACITY] = clamped
            if (clamped > 0.05f && it[Keys.WIDGET_THEME] == WidgetThemeStyle.TRANSPARENT.name) {
                it[Keys.WIDGET_THEME] = WidgetThemeStyle.DARK_GLASS.name
            }
        }
    }

    suspend fun setWidgetCornerRadius(radiusDp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_CORNER_RADIUS] = radiusDp.coerceIn(0f, 36f) }
    }

    suspend fun setWidgetFontSize(sizeSp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_FONT_SIZE] = sizeSp.coerceIn(13f, 28f) }
    }

    suspend fun setWidgetTextAlign(align: WidgetTextAlign) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_TEXT_ALIGN] = align.name }
    }

    suspend fun setWidgetAccentColor(color: WidgetAccentColor) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_ACCENT_COLOR] = color.name }
    }

    suspend fun setWidgetShowHeader(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_SHOW_HEADER] = show }
    }

    suspend fun setWidgetShowControls(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_SHOW_CONTROLS] = show }
    }

    suspend fun setWidgetShowContextLines(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_SHOW_CONTEXT] = show }
    }

    suspend fun setWidgetLayoutPreset(preset: WidgetLayoutPreset) {
        context.lyricPrefsDataStore.edit {
            it[Keys.WIDGET_LAYOUT_PRESET] = preset.name
            when (preset) {
                WidgetLayoutPreset.MINIMAL_TRANSPARENT -> {
                    it[Keys.WIDGET_THEME] = WidgetThemeStyle.TRANSPARENT.name
                    it[Keys.WIDGET_BG_OPACITY] = 0f
                }
                WidgetLayoutPreset.VINYL_DISC -> {
                    it[Keys.WIDGET_THEME] = WidgetThemeStyle.VINYL_CARD.name
                    if ((it[Keys.WIDGET_BG_OPACITY] ?: 0f) < 0.3f) {
                        it[Keys.WIDGET_BG_OPACITY] = 0.86f
                    }
                }
                else -> Unit
            }
        }
    }

    suspend fun setWidgetShowSecondLine(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_SHOW_SECOND_LINE] = show }
    }

    suspend fun setWidgetShowTranslation(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.WIDGET_SHOW_TRANSLATION] = show }
    }

    suspend fun setNotificationStyleMode(mode: NotificationStyleMode) {
        context.lyricPrefsDataStore.edit { it[Keys.NOTIF_STYLE_MODE] = mode.name }
    }

    suspend fun setAutoTranslateEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.AUTO_TRANSLATE_ENABLED] = enabled }
    }

    suspend fun setTranslationTargetLang(lang: TranslationLanguage) {
        context.lyricPrefsDataStore.edit { it[Keys.TRANSLATION_TARGET_LANG] = lang.name }
    }

    suspend fun setPipAspectMode(mode: PipAspectMode) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_ASPECT_MODE] = mode.name }
    }

    suspend fun setPipStyleMode(mode: PipStyleMode) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_STYLE_MODE] = mode.name }
    }

    suspend fun setPipSecondLineMode(mode: PipSecondLineMode) {
        context.lyricPrefsDataStore.edit {
            it[Keys.PIP_SECOND_LINE_MODE] = mode.name
            it[Keys.PIP_SHOW_TRANSLATION] = (mode == PipSecondLineMode.TRANSLATION)
        }
    }

    suspend fun setPipCornerRadiusDp(radiusDp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_CORNER_RADIUS] = radiusDp.coerceIn(0f, 32f) }
    }

    suspend fun setPipCoverSizeDp(sizeDp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_COVER_SIZE_DP] = sizeDp.coerceIn(40f, 148f) }
    }

    suspend fun setAutoEnterPip(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.AUTO_ENTER_PIP] = enabled }
    }

    suspend fun setPipFontSize(sizeSp: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_FONT_SIZE] = sizeSp.coerceIn(14f, 28f) }
    }

    suspend fun setPipTextAlign(align: WidgetTextAlign) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_TEXT_ALIGN] = align.name }
    }

    suspend fun setPipAccentColor(color: WidgetAccentColor) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_ACCENT_COLOR] = color.name }
    }

    suspend fun setPipShowTranslation(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_SHOW_TRANSLATION] = show }
    }

    suspend fun setPipShowTitle(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_SHOW_TITLE] = show }
    }

    suspend fun setPipShowCover(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_SHOW_COVER] = show }
    }

    suspend fun setPipShowBackground(show: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_SHOW_BG] = show }
    }

    suspend fun setPipBgDimOpacity(dim: Float) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_BG_DIM] = dim.coerceIn(0f, 0.78f) }
    }

    suspend fun setPipWordByWord(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.PIP_WORD_BY_WORD] = enabled }
    }

    suspend fun setRhythmSourceMode(mode: RhythmSourceMode) {
        context.lyricPrefsDataStore.edit { it[Keys.RHYTHM_SOURCE_MODE] = mode.name }
    }

    suspend fun setChineseMode(mode: ChineseConversionMode) {
        context.lyricPrefsDataStore.edit { it[Keys.CHINESE_MODE] = mode.name }
    }

    suspend fun setLyricOffsetMs(offsetMs: Long) {
        context.lyricPrefsDataStore.edit { it[Keys.LYRIC_OFFSET_MS] = offsetMs.coerceIn(-10_000L, 10_000L) }
    }

    suspend fun setAppleMusicToken(token: String) {
        val trimmed = token.trim()
        context.lyricPrefsDataStore.edit {
            if (trimmed.isEmpty()) it.remove(Keys.APPLE_MUSIC_TOKEN) else it[Keys.APPLE_MUSIC_TOKEN] = trimmed
        }
    }

    suspend fun setMusixmatchToken(token: String) {
        val trimmed = token.trim()
        context.lyricPrefsDataStore.edit {
            if (trimmed.isEmpty()) it.remove(Keys.MUSIXMATCH_TOKEN) else it[Keys.MUSIXMATCH_TOKEN] = trimmed
        }
    }

    suspend fun setPlaybackSourceMode(mode: PlaybackSourceMode) {
        context.lyricPrefsDataStore.edit { it[Keys.PLAYBACK_SOURCE_MODE] = mode.name }
    }

    suspend fun setSpotifyClientId(clientId: String) {
        context.lyricPrefsDataStore.edit { it[Keys.SPOTIFY_CLIENT_ID] = clientId.trim() }
    }

    suspend fun saveSpotifyAuth(
        accessToken: String,
        refreshToken: String,
        expiresAtMs: Long,
        userDisplayName: String? = null
    ) {
        context.lyricPrefsDataStore.edit {
            it[Keys.SPOTIFY_ACCESS_TOKEN] = accessToken
            it[Keys.SPOTIFY_REFRESH_TOKEN] = refreshToken
            it[Keys.SPOTIFY_EXPIRES_AT_MS] = expiresAtMs
            if (userDisplayName != null) {
                it[Keys.SPOTIFY_USER_NAME] = userDisplayName
            }
        }
    }

    suspend fun clearSpotifyAuth() {
        runCatching {
            context.getSharedPreferences("spotify_pkce_ephemeral", Context.MODE_PRIVATE).edit().clear().apply()
        }
        context.lyricPrefsDataStore.edit {
            it.remove(Keys.SPOTIFY_ACCESS_TOKEN)
            it.remove(Keys.SPOTIFY_REFRESH_TOKEN)
            it.remove(Keys.SPOTIFY_EXPIRES_AT_MS)
            it.remove(Keys.SPOTIFY_USER_NAME)
            it[Keys.PLAYBACK_SOURCE_MODE] = PlaybackSourceMode.MEDIA_SESSION.name
        }
    }

    suspend fun setSourceConfigs(configs: List<LyricSourceConfig>) {
        context.lyricPrefsDataStore.edit {
            it[Keys.SOURCE_CONFIGS] = encodeSourceConfigs(configs)
        }
    }

    suspend fun setSelectionStrategy(strategy: LyricSelectionStrategy) {
        context.lyricPrefsDataStore.edit { it[Keys.SELECTION_STRATEGY] = strategy.name }
    }

    suspend fun setMinMatchLevel(level: MatchQualityLevel) {
        context.lyricPrefsDataStore.edit { it[Keys.MIN_MATCH_LEVEL] = level.name }
    }

    suspend fun setPreferredMatchLevel(level: MatchQualityLevel) {
        context.lyricPrefsDataStore.edit { it[Keys.PREFERRED_MATCH_LEVEL] = level.name }
    }

    suspend fun setUnavailableAction(action: UnavailableLyricAction) {
        context.lyricPrefsDataStore.edit { it[Keys.UNAVAILABLE_ACTION] = action.name }
    }

    suspend fun setGlobalLyricDelayMs(delayMs: Long) {
        context.lyricPrefsDataStore.edit { it[Keys.GLOBAL_LYRIC_DELAY_MS] = delayMs.coerceIn(-10_000L, 10_000L) }
    }

    suspend fun setFuzzyMatchEnabled(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.FUZZY_MATCH_ENABLED] = enabled }
    }

    suspend fun setLiveActivityAutoStart(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.LIVE_ACTIVITY_AUTO_START] = enabled }
    }

    suspend fun setDefaultFullscreenStage(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.DEFAULT_FULLSCREEN_STAGE] = enabled }
    }

    suspend fun setIslandWidthMode(mode: IslandWidthMode) {
        context.lyricPrefsDataStore.edit { it[Keys.ISLAND_WIDTH_MODE] = mode.name }
    }

    suspend fun setIslandFontSizeMode(mode: IslandFontSizeMode) {
        context.lyricPrefsDataStore.edit { it[Keys.ISLAND_FONT_SIZE_MODE] = mode.name }
    }

    suspend fun setIslandUseCoverColor(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.ISLAND_USE_COVER_COLOR] = enabled }
    }

    suspend fun setIslandShowTranslation(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.ISLAND_SHOW_TRANSLATION] = enabled }
    }

    suspend fun setShowRefreshButtonOnStage(enabled: Boolean) {
        context.lyricPrefsDataStore.edit { it[Keys.SHOW_REFRESH_BUTTON_ON_STAGE] = enabled }
    }

    suspend fun setAutoCloseMode(mode: AutoCloseDurationMode) {
        context.lyricPrefsDataStore.edit { it[Keys.AUTO_CLOSE_MODE] = mode.name }
    }

    private fun encodeSourceConfigs(configs: List<LyricSourceConfig>): String {
        return configs.joinToString(";") {
            "${it.provider.name}:${if (it.enabled) 1 else 0}:${if (it.wordByWordEnabled) 1 else 0}"
        }
    }

    private fun decodeSourceConfigs(raw: String?): List<LyricSourceConfig> {
        if (raw.isNullOrBlank()) return LyricSourceConfig.defaults()
        val parsed = raw.split(";").mapNotNull { token ->
            val parts = token.split(":")
            if (parts.size < 3) return@mapNotNull null
            val provider = runCatching { LyricsProviderFilter.valueOf(parts[0]) }.getOrNull()
                ?: return@mapNotNull null
            if (provider == LyricsProviderFilter.ALL || provider == LyricsProviderFilter.LYRICS_PLUS) return@mapNotNull null
            LyricSourceConfig(
                provider = provider,
                enabled = parts[1] == "1",
                wordByWordEnabled = parts[2] == "1"
            )
        }
        val missing = LyricsProviderFilter.configurableSources
            .filter { src -> parsed.none { it.provider == src } }
            .map { src ->
                LyricSourceConfig(
                    provider = src,
                    enabled = true,
                    wordByWordEnabled = src.supportsNativeWordByWord
                )
            }
        val priorityNew = setOf(
            LyricsProviderFilter.BETTER_LYRICS,
            LyricsProviderFilter.BETTER_LYRICS_QQ,
            LyricsProviderFilter.BINILYRICS,
            LyricsProviderFilter.UNISON
        )
        val missingPriority = missing.filter { it.provider in priorityNew }
        val missingOthers = missing.filter { it.provider !in priorityNew }
        val merged = (missingPriority + parsed + missingOthers).distinctBy { it.provider }
        return if (merged.isEmpty()) LyricSourceConfig.defaults() else merged
    }
}
