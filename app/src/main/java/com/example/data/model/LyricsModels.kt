package com.example.data.model

enum class LyricAlignment {
    UNSPECIFIED,
    LEFT,
    RIGHT
}

data class LyricSyllable(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val spaceAfter: Boolean = false
)

private fun containsCjkHan(text: String): Boolean =
    text.any { ch -> ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' }

private fun containsEastAsianNonLatin(text: String): Boolean =
    text.any { ch ->
        ch in '\uAC00'..'\uD7AF' || // Hangul Syllables
            ch in '\u1100'..'\u11FF' || // Hangul Jamo
            ch in '\u3130'..'\u318F' || // Hangul Compatibility Jamo
            ch in '\u3040'..'\u30FF' || // Hiragana & Katakana
            ch in '\u4E00'..'\u9FFF'    // CJK Unified Ideographs
    }

/**
 * Detects romanized pronunciation text (e.g. Korean "Bbang-ya", "An-nyeong-ha-se-yo", Japanese romaji,
 * Chinese pinyin) that must NEVER be displayed as a translation line.
 */
fun isLikelyRomanization(original: String, candidate: String, targetLangCode: String = "zh-TW"): Boolean {
    val trimmed = candidate.trim()
    if (trimmed.isEmpty()) return true
    if (containsCjkHan(trimmed)) return false

    val hasLatinLetters = trimmed.any { it in 'A'..'Z' || it in 'a'..'z' }
    if (!hasLatinLetters) return false

    val origHasEastAsian = containsEastAsianNonLatin(original)
    // When Chinese translation is expected and original is Korean/Japanese/Chinese,
    // a purely Latin string without any CJK characters is romanization or untranslated text, not a Chinese translation.
    if (origHasEastAsian && targetLangCode.startsWith("zh", ignoreCase = true)) {
        return true
    }

    // Even outside Chinese target mode, reject classic hyphenated syllable romanization (e.g. "Bbang-ya", "sa-rang-hae")
    val hyphenSyllableRegex = Regex("""\b[A-Za-z]{1,6}(-[A-Za-z]{1,6})+\b""")
    if (origHasEastAsian && hyphenSyllableRegex.containsMatchIn(trimmed)) {
        return true
    }
    return false
}

/**
 * Returns true when a candidate translation line is blank, duplicates the original lyric
 * after stripping whitespace/punctuation/casing, matches pronunciation, or is romanization.
 */
fun isRedundantTranslation(
    original: String,
    translation: String?,
    pronunciation: String? = null,
    targetLangCode: String = "zh-TW"
): Boolean {
    val trans = translation?.trim().orEmpty()
    if (trans.isEmpty()) return true
    val normOrig = original.filter { it.isLetterOrDigit() }.lowercase()
    val normTrans = trans.filter { it.isLetterOrDigit() }.lowercase()
    if (normOrig.isNotEmpty() && normOrig == normTrans) return true
    if (!pronunciation.isNullOrBlank()) {
        val normPron = pronunciation.filter { it.isLetterOrDigit() }.lowercase()
        if (normPron.isNotEmpty() && normPron == normTrans) return true
    }
    if (isLikelyRomanization(original, trans, targetLangCode)) return true
    return false
}

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String? = null,
    val pronunciation: String? = null,
    val backgroundText: String? = null,
    val backgroundSyllables: List<LyricSyllable> = emptyList(),
    val alignment: LyricAlignment = LyricAlignment.UNSPECIFIED,
    val syllables: List<LyricSyllable> = emptyList(),
    val isInstrumental: Boolean = false,
    val isInfoLine: Boolean = false
)

data class LyricsDocument(
    val id: Long = 0L,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val offsetMs: Long = 0L,
    val lines: List<LyricLine> = emptyList(),
    val formatLabel: String = "LRC",
    val rawLrc: String = "",
    val sourceLabel: String = ""
) {
    val hasWordTiming: Boolean
        get() = lines.any { it.syllables.isNotEmpty() }
}

enum class ChineseConversionMode(val label: String) {
    ORIGINAL("原始字體"),
    TRADITIONAL("轉繁體"),
    SIMPLIFIED("轉簡體")
}

enum class WidgetThemeStyle(val label: String) {
    TRANSPARENT("透明極簡"),
    ALBUM_BLUR("專輯封面模糊"),
    DARK_GLASS("深色霧面"),
    NEON_STAGE("霓虹流光"),
    OCEAN_MIST("深海極光"),
    WARM_LIGHT("暖白極簡"),
    VINYL_CARD("黑膠唱片")
}

enum class WidgetLayoutPreset(val label: String, val description: String) {
    SINGLE_LINE("單行歌詞", "只保留最清晰的目前演唱行"),
    CURRENT_PLUS_NEXT("當前＋下一行", "同時顯示目前句與下一句預告"),
    CURRENT_PLUS_TRANSLATION("當前＋翻譯", "有翻譯時顯示翻譯，無翻譯隱藏不留白"),
    COVER_CONTROLS("專輯封面＋控制", "左側圓角封面搭配歌詞與播放鍵"),
    VINYL_DISC("黑膠唱片", "左側黑膠唱片盤搭配同步歌詞"),
    MINIMAL_TRANSPARENT("透明極簡", "無底框純浮字直接融於桌面")
}

enum class WidgetTextAlign(val label: String) {
    LEFT("靠左"),
    CENTER("置中"),
    RIGHT("靠右")
}

enum class WidgetAccentColor(val label: String, val colorHex: Int) {
    PURE_WHITE("純白", 0xFFFFFFFF.toInt()),
    CORAL("珊瑚橘", 0xFFFF8A65.toInt()),
    SKY_BLUE("霓虹藍", 0xFF83A0FF.toInt()),
    WARM_GOLD("暖琥珀", 0xFFFFD166.toInt()),
    MINT("薄荷綠", 0xFF5EEAD4.toInt()),
    CHARCOAL("深炭黑", 0xFF18181B.toInt())
}

enum class PipAspectMode(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    STANDARD_16_9("標準 16:9", 16, 9),
    WIDE_BAR_21_9("橫幅歌詞條", 21, 9)
}

enum class PipStyleMode(
    val label: String,
    val ratioWidth: Int,
    val ratioHeight: Int,
    val previewAspect: Float,
    val subtitle: String
) {
    ULTRA_WIDE_BAR("超寬扁條", 239, 100, 2.39f, "2.39:1 超寬單行扁條 · 可開關歌名／封面與調整大小（含播放控制）"),
    COMPACT_CARD("精簡卡片", 185, 100, 1.85f, "橫向大封面卡片 · 可開關歌名／封面與調整封面大小"),
    VINYL_CARD("黑膠唱片卡", 175, 100, 1.75f, "橫向旋轉黑膠 · 可開關歌名／封面與調整唱片大小"),
    FULL_LYRICS_CARD("全屏歌詞卡", 100, 150, 0.72f, "直向多行歌詞 · 上下漸淡遮罩");

    companion object {
        fun fromStoredName(name: String?): PipStyleMode {
            return entries.firstOrNull { it.name == name } ?: COMPACT_CARD
        }
    }
}

enum class PipSecondLineMode(val label: String) {
    NONE("不顯示"),
    NEXT_LINE("下一行"),
    TRANSLATION("翻譯行")
}

enum class IslandWidthMode(val label: String) {
    STANDARD("標準"),
    MAX("最長")
}

enum class IslandFontSizeMode(val label: String, val sizeSp: Float) {
    SMALL("小", 12f),
    STANDARD("標準", 14f),
    LARGE("大", 16f)
}

enum class AutoCloseDurationMode(val label: String, val delayMs: Long) {
    NEVER("不自動關閉", -1L),
    SEC_5("停止 5 秒後", 5_000L),
    SEC_30("停止 30 秒後", 30_000L),
    MIN_1("停止 1 分鐘後", 60_000L),
    MIN_5("停止 5 分鐘後", 300_000L)
}

enum class NotificationStyleMode(val label: String, val subtitle: String) {
    LIVE_UPDATES(
        "預設（Live Updates）",
        "Android 系統狀態列膠囊自動捲動歌詞與封面"
    ),
    MEDIA(
        "媒體通知版",
        "標準媒體播放器樣式，含封面底圖、播放進度軸與控制鍵"
    )
}

enum class TranslationLanguage(val code: String, val label: String) {
    ZH_TW("zh-TW", "繁體中文"),
    ZH_CN("zh-CN", "簡體中文"),
    EN("en", "英文"),
    JA("ja", "日文"),
    KO("ko", "韓文")
}

enum class SyncSource(val label: String) {
    BUILT_IN("內建同步"),
    SYSTEM_MEDIA("系統媒體"),
    SPOTIFY_API("Spotify Web API")
}

enum class PlaybackSourceMode(val label: String, val subtitle: String) {
    MEDIA_SESSION(
        "Media Session",
        "透過系統通知存取權自動同步 Spotify、YouTube Music、Apple Music 等播放器"
    ),
    SPOTIFY_WEB_API(
        "Spotify Web API",
        "使用 OAuth 2.0 PKCE 連結 Spotify，取得高畫質官方封面、精準進度與播放控制"
    )
}

enum class StageTextAlignMode(val label: String) {
    AUTO_DUET("對唱自動"),
    LEFT("靠左"),
    CENTER("置中"),
    RIGHT("靠右")
}

enum class StageLineSpacing(val label: String, val spacingDp: Int) {
    COMPACT("緊湊", 6),
    NORMAL("標準", 10),
    RELAXED("寬鬆", 16)
}

enum class StageBackgroundStyle(val label: String, val subtitle: String) {
    APPLE_MUSIC("Apple Music 風格", "封面五色柔和霧面流動光暈"),
    COVER_BLUR("封面模糊", "專輯封面高斯模糊搭配霧面漸層"),
    RHYTHM_PULSE("節奏律動", "依音樂律動多來源即時縮放與光暈呼吸");

    companion object {
        fun fromStoredName(name: String?): StageBackgroundStyle = when (name?.trim()?.uppercase()) {
            "APPLE_MUSIC", "APPLE_MESH" -> APPLE_MUSIC
            "COVER_BLUR" -> COVER_BLUR
            "RHYTHM_PULSE", "PEAR_WALL" -> RHYTHM_PULSE
            else -> APPLE_MUSIC
        }
    }
}

enum class LyricFontPreset(val label: String) {
    DEFAULT("系統預設"),
    NOTO_SANS("思源黑體"),
    NOTO_SERIF("思源宋體"),
    ZEN_MARU("圓體"),
    SYSTEM_SERIF("經典襯線"),
    CUSTOM("自訂字體")
}

enum class LyricsProviderFilter(
    val label: String,
    val fullName: String = label,
    val supportsNativeWordByWord: Boolean = false
) {
    ALL("全部來源", "全部來源", true),
    BETTER_LYRICS("BetterLyrics", "BetterLyrics (TTML)", true),
    BETTER_LYRICS_QQ("BetterLyrics QQ", "BetterLyrics Portato (QQ QRC)", true),
    UNISON("Unison", "Unison (BetterLyrics 社群)", true),
    BINILYRICS("BiniLyrics", "BiniLyrics (Apple TTML)", true),
    APPLE_MUSIC("Apple Music", "Apple Music", true),
    AMLL("AMLL", "AMLL TTML DB", true),
    LRC_RED("lrc.red", "lrc.red", true),
    QQ_MUSIC("QQ音樂", "QQ 音樂", true),
    NETEASE("網易雲", "網易雲音樂", true),
    MUSIXMATCH("Musixmatch", "Musixmatch", true),
    LRCLIB("LRCLIB", "LRCLIB", false),
    LYRICS_PLUS("LyricsPlus", "LyricsPlus (保留介面，未啟用)", false);

    companion object {
        val configurableSources: List<LyricsProviderFilter> = listOf(
            BINILYRICS,
            BETTER_LYRICS,
            BETTER_LYRICS_QQ,
            UNISON,
            NETEASE,
            LRCLIB,
            APPLE_MUSIC,
            AMLL,
            LRC_RED,
            QQ_MUSIC,
            MUSIXMATCH
        )
    }
}

enum class TranslationDisplayMode(val label: String) {
    CURRENT_LINE_ONLY("僅目前行"),
    ALL_LINES("每行顯示")
}

enum class RhythmSourceType(val label: String) {
    MEDIA_AUDIO("媒體聲音"),
    BEAT_GRID("節拍推估"),
    OFF("已關閉")
}

enum class RhythmSourceMode(val label: String, val subtitle: String) {
    AUTO("自動", "依序嘗試 Visualizer → 逐字時間 → 輸出裝置 → BPM"),
    VISUALIZER("Visualizer", "系統 session 0 輸出混音（需授權）"),
    LYRIC_TIMING("逐字時間", "依播放位置與歌詞起始時間節拍推估"),
    AUDIO_DEVICE("輸出裝置", "依 AudioManager／輸出裝置類型調變"),
    BPM_GRID("BPM 網格", "穩定內建節拍推估")
}

/**
 * Structured per-source fetch diagnostic log surfaced in Settings / Library debug panel.
 */
data class SourceFetchLog(
    val source: String,
    val query: String,
    val httpStatus: Int,
    val resultCount: Int,
    val selectedTitle: String = "",
    val timingType: String = "",
    val lineCount: Int = 0,
    val wordCount: Int = 0,
    val accepted: Boolean = false,
    val reason: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Per-source configuration inside the ordered lyrics provider list.
 */
data class LyricSourceConfig(
    val provider: LyricsProviderFilter,
    val enabled: Boolean = true,
    val wordByWordEnabled: Boolean = true
) {
    companion object {
        fun defaults(): List<LyricSourceConfig> = LyricsProviderFilter.configurableSources.map {
            LyricSourceConfig(
                provider = it,
                enabled = true,
                wordByWordEnabled = it.supportsNativeWordByWord
            )
        }
    }
}

enum class LyricSelectionStrategy(val label: String, val description: String) {
    SOURCE_FIRST_THEN_BEST(
        "詞源優先，否則擇優",
        "並行取得歌詞。優先使用達到優選匹配等級的靠前詞源，否則選擇匹配程度最高的可用歌詞。"
    ),
    STRICT_SOURCE_ORDER(
        "嚴格依照詞源順序",
        "依序檢查清單中的詞源，一旦找到達到最低匹配等級的歌詞即立即採用。"
    ),
    BEST_MATCH_FIRST(
        "最佳匹配優先",
        "同時搜尋所有已啟用詞源，無視順序，一律採用歌名、歌手與時長最精準的結果。"
    ),
    WORD_BY_WORD_FIRST(
        "逐字歌詞優先",
        "優先選用具備原生逐字時間軸（TTML / YRC / RichSync）且已開啟逐字的詞源。"
    )
}

enum class MatchQualityLevel(val label: String, val minScore: Int) {
    LOW("低", 15),
    MEDIUM("中", 40),
    HIGH("較高", 65),
    VERY_HIGH("極高", 85)
}

enum class UnavailableLyricAction(val label: String, val description: String) {
    STOP_AT_CURRENT(
        "在目前匹配處停止",
        "最佳匹配歌曲沒有歌詞時停止搜尋，避免誤配到錯誤版本。"
    ),
    TRY_NEXT_CANDIDATE(
        "嘗試下一首候選歌曲",
        "匹配歌曲沒有歌詞時，自動繼續嘗試同一詞源的下一首候選歌曲。"
    )
}

data class DisplayPreferences(
    val liveNotificationEnabled: Boolean = false,
    val notificationStyleMode: NotificationStyleMode = NotificationStyleMode.LIVE_UPDATES,
    val showTranslation: Boolean = true,
    val translationDisplayMode: TranslationDisplayMode = TranslationDisplayMode.ALL_LINES,
    val autoTranslateEnabled: Boolean = false,
    val translationTargetLang: TranslationLanguage = TranslationLanguage.ZH_TW,
    val showProgressInNotification: Boolean = true,
    val wordByWordEnabled: Boolean = true,
    val preferWordByWordLyrics: Boolean = true,
    val audioPulseEnabled: Boolean = true,
    val audioPulseIntensity: Float = 0.70f,
    val flowStrength: Float = 0.78f,
    val stageAnchorFraction: Float = 0.04f,
    val stageFontSizeSp: Float = 24f,
    val stageTextAlign: StageTextAlignMode = StageTextAlignMode.LEFT,
    val stageAccentColor: WidgetAccentColor = WidgetAccentColor.PURE_WHITE,
    val stageLineSpacing: StageLineSpacing = StageLineSpacing.NORMAL,
    val stageShowPronunciation: Boolean = false,
    val stageShowBackgroundVocals: Boolean = true,
    val stageShowActiveCard: Boolean = false,
    val stageBgDimOpacity: Float = 0f,
    val stageFontPreset: LyricFontPreset = LyricFontPreset.DEFAULT,
    val stageCustomFontPath: String = "",
    val stageCustomFontName: String = "",
    val stageFontWeightValue: Int = 800,
    val stageLetterSpacingEm: Float = 0.01f,
    val stageLineHeightMultiplier: Float = 1.25f,
    val stageBackgroundStyle: StageBackgroundStyle = StageBackgroundStyle.APPLE_MUSIC,
    val pipBackgroundStyle: StageBackgroundStyle = StageBackgroundStyle.APPLE_MUSIC,
    val liquidGlassStrength: Float = 0.65f,
    val hdrGlowIntensity: Float = 0.65f,
    val bluetoothLyricsEnabled: Boolean = false,
    val widgetTheme: WidgetThemeStyle = WidgetThemeStyle.ALBUM_BLUR,
    val widgetLayoutPreset: WidgetLayoutPreset = WidgetLayoutPreset.CURRENT_PLUS_NEXT,
    val widgetBgOpacity: Float = 0.78f,
    val widgetCornerRadiusDp: Float = 24f,
    val widgetFontSizeSp: Float = 18f,
    val widgetTextAlign: WidgetTextAlign = WidgetTextAlign.CENTER,
    val widgetAccentColor: WidgetAccentColor = WidgetAccentColor.PURE_WHITE,
    val widgetShowHeader: Boolean = true,
    val widgetShowControls: Boolean = true,
    val widgetShowContextLines: Boolean = true,
    val widgetShowSecondLine: Boolean = true,
    val widgetShowTranslation: Boolean = true,
    val pipAspectMode: PipAspectMode = PipAspectMode.WIDE_BAR_21_9,
    val pipStyleMode: PipStyleMode = PipStyleMode.COMPACT_CARD,
    val pipSecondLineMode: PipSecondLineMode = PipSecondLineMode.NEXT_LINE,
    val pipCornerRadiusDp: Float = 18f,
    val pipCoverSizeDp: Float = 108f,
    val autoEnterPip: Boolean = true,
    val pipFontSizeSp: Float = 18f,
    val pipTextAlign: WidgetTextAlign = WidgetTextAlign.CENTER,
    val pipAccentColor: WidgetAccentColor = WidgetAccentColor.PURE_WHITE,
    val pipShowTranslation: Boolean = false,
    val pipShowTitle: Boolean = true,
    val pipShowCover: Boolean = true,
    val pipShowBackground: Boolean = true,
    val pipBgDimOpacity: Float = 0.22f,
    val pipWordByWord: Boolean = true,
    val rhythmSourceMode: RhythmSourceMode = RhythmSourceMode.AUTO,
    val chineseMode: ChineseConversionMode = ChineseConversionMode.TRADITIONAL,
    val lyricOffsetMs: Long = 0L,
    val globalLyricDelayMs: Long = 0L,
    val fuzzyMatchEnabled: Boolean = true,
    val liveActivityAutoStart: Boolean = false,
    val defaultFullscreenStage: Boolean = false,
    val islandWidthMode: IslandWidthMode = IslandWidthMode.STANDARD,
    val islandFontSizeMode: IslandFontSizeMode = IslandFontSizeMode.STANDARD,
    val islandUseCoverColor: Boolean = true,
    val islandShowTranslation: Boolean = true,
    val showRefreshButtonOnStage: Boolean = true,
    val autoCloseMode: AutoCloseDurationMode = AutoCloseDurationMode.NEVER,
    val appleMusicToken: String = "",
    val musixmatchToken: String = "",
    val playbackSourceMode: PlaybackSourceMode = PlaybackSourceMode.MEDIA_SESSION,
    val spotifyClientId: String = "",
    val spotifyAccessToken: String = "",
    val spotifyRefreshToken: String = "",
    val spotifyTokenExpiresAtMs: Long = 0L,
    val spotifyUserDisplayName: String = "",
    val sourceConfigs: List<LyricSourceConfig> = LyricSourceConfig.defaults(),
    val selectionStrategy: LyricSelectionStrategy = LyricSelectionStrategy.SOURCE_FIRST_THEN_BEST,
    val minMatchLevel: MatchQualityLevel = MatchQualityLevel.LOW,
    val preferredMatchLevel: MatchQualityLevel = MatchQualityLevel.HIGH,
    val unavailableAction: UnavailableLyricAction = UnavailableLyricAction.STOP_AT_CURRENT
) {
    val lineSourcesEnabled: Boolean
        get() = sourceConfigs.any { it.provider == LyricsProviderFilter.LRCLIB && it.enabled }

    fun configFor(provider: LyricsProviderFilter): LyricSourceConfig {
        return sourceConfigs.find { it.provider == provider }
            ?: LyricSourceConfig(
                provider = provider,
                enabled = true,
                wordByWordEnabled = provider.supportsNativeWordByWord
            )
    }
}
