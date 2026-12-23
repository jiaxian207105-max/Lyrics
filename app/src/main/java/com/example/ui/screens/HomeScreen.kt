package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AutoCloseDurationMode
import com.example.data.model.ChineseConversionMode
import com.example.data.model.IslandFontSizeMode
import com.example.data.model.IslandWidthMode
import com.example.data.model.LyricFontPreset
import com.example.data.model.LyricSourceConfig
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.SourceFetchLog
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.engine.LyricsPlaybackState
import com.example.ui.SystemSurfaceStatus
import com.example.ui.components.StageSettingsSheet
import kotlinx.coroutines.delay

/**
 * Dynamic Lyrics-style Pure-Black Home Screen with 3 clean real-time WYSIWYG preview blocks:
 * 1. 即時活動 (Live Activity) → opens LiveActivityDetailScreen
 * 2. 小工具 (Widgets: real cover blur + spinning vinyl) → opens WidgetDetailScreen
 * 3. 子母畫面 (Picture-in-Picture floating lyrics bar/card) → opens PipDetailScreen
 */
@Composable
fun HomeScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    surfaceStatus: SystemSurfaceStatus,
    isAudioPulseListening: Boolean,
    hasLiveMicSignal: Boolean,
    captureStatusText: String,
    fetchLogs: List<SourceFetchLog>,
    isVisualizerActive: Boolean,
    onRefreshPlaybackAndLyrics: () -> Unit,
    onToggleLiveNotification: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSyncWidgetNow: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onOpenLiveActivityDetail: () -> Unit,
    onOpenWidgetDetail: () -> Unit,
    onOpenPipDetail: () -> Unit,
    onOpenLibrary: () -> Unit,
    // Settings sheet callbacks
    onToggleAudioPulse: () -> Unit,
    onAudioPulseIntensityChange: (Float) -> Unit,
    onFlowStrengthChange: (Float) -> Unit,
    onStageAnchorChange: (Float) -> Unit,
    onChineseModeChange: (ChineseConversionMode) -> Unit,
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit,
    onTranslationTargetLangChange: (TranslationLanguage) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onPlaybackSourceModeChange: (PlaybackSourceMode) -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onWordByWordDisplayChange: (Boolean) -> Unit,
    onStageFontSizeChange: (Float) -> Unit,
    onStageTextAlignChange: (StageTextAlignMode) -> Unit,
    onStageLineSpacingChange: (StageLineSpacing) -> Unit,
    onStageBgDimOpacityChange: (Float) -> Unit,
    onStageBackgroundStyleChange: (com.example.data.model.StageBackgroundStyle) -> Unit = {},
    onStageShowPronunciationChange: (Boolean) -> Unit,
    onForceRefetch: () -> Unit,
    onClearCache: () -> Unit,
    onClearAutoCacheOnly: () -> Unit = onClearCache,
    onRequestMediaAudioCapture: () -> Unit,
    onStopMediaAudioCapture: () -> Unit,
    onAdjustGlobalLyricDelayMs: (Long) -> Unit = {},
    onFuzzyMatchChange: (Boolean) -> Unit = {},
    onLiveActivityAutoStartChange: (Boolean) -> Unit = {},
    onDefaultFullscreenStageChange: (Boolean) -> Unit = {},
    onIslandWidthModeChange: (IslandWidthMode) -> Unit = {},
    onIslandFontSizeModeChange: (IslandFontSizeMode) -> Unit = {},
    onIslandUseCoverColorChange: (Boolean) -> Unit = {},
    onIslandShowTranslationChange: (Boolean) -> Unit = {},
    onShowRefreshButtonOnStageChange: (Boolean) -> Unit = {},
    onAutoCloseModeChange: (AutoCloseDurationMode) -> Unit = {},
    onStageFontPresetChange: (LyricFontPreset) -> Unit = {},
    onImportCustomFont: () -> Unit = {},
    onClearCustomFont: () -> Unit = {},
    onStageFontWeightChange: (Int) -> Unit = {},
    onStageLetterSpacingChange: (Float) -> Unit = {},
    onStageLineHeightChange: (Float) -> Unit = {},
    onSpotifyClientIdChange: (String) -> Unit = {},
    onConnectSpotify: (String) -> Unit = {},
    onDisconnectSpotify: () -> Unit = {},
    onCopyTextMessage: (String) -> Unit = {},
    liveBeatValue: Float = beatEnergy,
    outputDeviceLabel: String = "",
    activeRhythmSourceLabel: String = "",
    onRhythmSourceModeChange: (com.example.data.model.RhythmSourceMode) -> Unit = {},
    libraryTracks: List<com.example.data.local.CachedLyricEntity> = emptyList(),
    onSelectCachedTrack: (com.example.data.local.CachedLyricEntity) -> Unit = {},
    onDeleteCachedTrack: (Long) -> Unit = {},
    onDeleteCachedTracks: (List<Long>) -> Unit = {},
    onSaveCustomLrc: (id: Long, title: String, artist: String, rawLrc: String) -> Unit = { _, _, _, _ -> },
    onAdjustOffset: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val hasActiveTrack = state.document != null

    var showHelpDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Sequential entrance choreography for the 3 preview blocks
    var showSection1 by remember { mutableStateOf(false) }
    var showSection2 by remember { mutableStateOf(false) }
    var showSection3 by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        showSection1 = true
        delay(65L)
        showSection2 = true
        delay(65L)
        showSection3 = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // Top Header: Large App Title + Frosted Capsule Toolbar (Search / Refresh / Help / Settings)
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "詞韻",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = Color.White
                        )
                        com.example.ui.components.EdgeFadingMarqueeText(
                            text = if (hasActiveTrack) {
                                "${state.displayTitle} · ${state.displayArtist}"
                            } else {
                                "靈動逐字歌詞 · 播放音樂即自動同步"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF8E8E93),
                            endHoldMs = 5_000L,
                            seamlessLoop = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF1C1C1E),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onOpenLibrary,
                                modifier = Modifier.testTag("home_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "搜尋曲庫",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = onRefreshPlaybackAndLyrics,
                                modifier = Modifier.testTag("home_refresh_button")
                            ) {
                                if (state.isFetchingLyrics) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = Color(0xFFFFF1E0),
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "重新讀取播放資訊並重抓歌詞",
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showHelpDialog = true },
                                modifier = Modifier.testTag("home_help_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.HelpOutline,
                                    contentDescription = "使用說明",
                                    tint = Color.White.copy(alpha = 0.88f)
                                )
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("home_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "設定選單",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Optional concise permission prompt if Notification Listener access is not enabled yet
            if (!surfaceStatus.mediaListenerEnabled && prefs.playbackSourceMode == PlaybackSourceMode.MEDIA_SESSION) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1C1C1E),
                        border = BorderStroke(1.dp, Color(0xFFFF9F0A).copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenListenerSettings)
                            .testTag("home_listener_permission_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = Color(0xFFFF9F0A),
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "尚未開啟通知存取權",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "點此前往系統設定授權「詞韻」，即可自動讀取 Spotify / YouTube Music 播放進度",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF8E8E93)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color(0xFF8E8E93)
                            )
                        }
                    }
                }
            }

            // 1. 即時活動 (Live Activity)
            item {
                AnimatedVisibility(
                    visible = showSection1,
                    enter = fadeIn(tween(260)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 6 }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeBlockHeaderRow(
                            title = "即時活動",
                            onClick = onOpenLiveActivityDetail,
                            headerTestTag = "home_live_activity_header",
                            trailing = {
                                Switch(
                                    checked = prefs.liveNotificationEnabled,
                                    onCheckedChange = onToggleLiveNotification,
                                    modifier = Modifier.testTag("home_live_activity_switch")
                                )
                            }
                        )
                        LiveActivityPreviewCard(
                            state = state,
                            onClick = onOpenLiveActivityDetail,
                            modifier = Modifier.testTag("home_live_activity_preview")
                        )
                    }
                }
            }

            // 2. 小工具 (Widgets — cover blur + spinning vinyl)
            item {
                AnimatedVisibility(
                    visible = showSection2,
                    enter = fadeIn(tween(280)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 6 }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeBlockHeaderRow(
                            title = "小工具",
                            subtitle = if (surfaceStatus.activeWidgetCount > 0) {
                                "桌面已放 ${surfaceStatus.activeWidgetCount} 個"
                            } else {
                                prefs.widgetLayoutPreset.label
                            },
                            onClick = onOpenWidgetDetail,
                            headerTestTag = "home_widget_header"
                        )
                        WidgetWysiwygPreviewCard(
                            state = state,
                            onTogglePlayPause = onTogglePlayPause,
                            onPrevTrack = onPrevTrack,
                            onNextTrack = onNextTrack,
                            onRefresh = onSyncWidgetNow,
                            onCardClick = onOpenWidgetDetail,
                            modifier = Modifier.testTag("home_widget_preview")
                        )
                    }
                }
            }

            // 3. 子母畫面 (Picture-in-Picture / Floating Lyrics Bar)
            item {
                AnimatedVisibility(
                    visible = showSection3,
                    enter = fadeIn(tween(300)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 6 }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeBlockHeaderRow(
                            title = "子母畫面",
                            subtitle = prefs.pipStyleMode.label,
                            onClick = onOpenPipDetail,
                            headerTestTag = "home_pip_header",
                            trailing = {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFF0A84FF).copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, Color(0xFF0A84FF).copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable(onClick = onEnterPip)
                                        .testTag("home_launch_pip_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PictureInPictureAlt,
                                            contentDescription = null,
                                            tint = Color(0xFF64B5FF),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "開啟",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF64B5FF)
                                        )
                                    }
                                }
                            }
                        )
                        PipPreviewFrame(
                            state = state,
                            beatEnergy = beatEnergy,
                            onClick = onOpenPipDetail,
                            modifier = Modifier.testTag("home_pip_preview")
                        )
                    }
                }
            }
        }
    }

    // Help dialog
    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = Color(0xFF1C1C1E),
            titleContentColor = Color.White,
            textContentColor = Color.White.copy(alpha = 0.85f),
            title = { Text("詞韻 使用說明", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. 開啟系統「通知存取權」或在設定連結 Spotify Web API，開啟音樂播放器後即自動同步逐字歌詞與真實專輯封面。")
                    Text("2. 點擊「即時活動」、「小工具」或「子母畫面」區塊進入所見即所得詳情頁，所有設定即時套用至預覽與系統介面。")
                    Text("3. 點擊底部正在播放列進入全螢幕流動封面歌詞舞台；在舞台頂部往下滑動或按返回鍵即可流暢回到首頁。")
                    Text("4. 逐字詞源依序查詢 BiniLyrics/lrc.red TTML → BetterLyrics TTML → BetterLyrics QQ QRC → Unison → 網易雲 YRC，不假造逐字。")
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("我知道了", color = Color(0xFF0A84FF))
                }
            }
        )
    }

    // Global Settings Sheet
    if (showSettingsSheet) {
        StageSettingsSheet(
            prefs = prefs,
            fetchLogs = fetchLogs,
            captureStatusText = captureStatusText,
            isVisualizerActive = isVisualizerActive || isAudioPulseListening,
            hasLiveMediaAudioSignal = hasLiveMicSignal,
            liveBeatValue = liveBeatValue,
            onDismiss = { showSettingsSheet = false },
            onPlaybackSourceModeChange = onPlaybackSourceModeChange,
            onSpotifyClientIdChange = onSpotifyClientIdChange,
            onConnectSpotify = onConnectSpotify,
            onDisconnectSpotify = onDisconnectSpotify,
            onCopyTextMessage = onCopyTextMessage,
            onSourceConfigsChange = onSourceConfigsChange,
            onPreferWordByWordChange = onPreferWordByWordChange,
            onWordByWordDisplayChange = onWordByWordDisplayChange,
            onForceRefetch = onForceRefetch,
            onClearCache = onClearCache,
            onClearAutoCacheOnly = onClearAutoCacheOnly,
            onStageFontSizeChange = onStageFontSizeChange,
            onStageTextAlignChange = onStageTextAlignChange,
            onStageLineSpacingChange = onStageLineSpacingChange,
            onStageBgDimOpacityChange = onStageBgDimOpacityChange,
            onStageBackgroundStyleChange = onStageBackgroundStyleChange,
            onStageAnchorChange = onStageAnchorChange,
            onStageShowPronunciationChange = onStageShowPronunciationChange,
            onChineseModeChange = onChineseModeChange,
            onShowTranslationChange = onToggleShowTranslation,
            onTranslationDisplayModeChange = onTranslationDisplayModeChange,
            onTranslationTargetLangChange = onTranslationTargetLangChange,
            onToggleAudioPulse = onToggleAudioPulse,
            onAudioPulseIntensityChange = onAudioPulseIntensityChange,
            onFlowStrengthChange = onFlowStrengthChange,
            onRequestMediaAudioCapture = onRequestMediaAudioCapture,
            onStopMediaAudioCapture = onStopMediaAudioCapture,
            onAdjustGlobalLyricDelayMs = onAdjustGlobalLyricDelayMs,
            onFuzzyMatchChange = onFuzzyMatchChange,
            onLiveActivityAutoStartChange = onLiveActivityAutoStartChange,
            onDefaultFullscreenStageChange = onDefaultFullscreenStageChange,
            onIslandWidthModeChange = onIslandWidthModeChange,
            onIslandFontSizeModeChange = onIslandFontSizeModeChange,
            onIslandUseCoverColorChange = onIslandUseCoverColorChange,
            onIslandShowTranslationChange = onIslandShowTranslationChange,
            onShowRefreshButtonOnStageChange = onShowRefreshButtonOnStageChange,
            onAutoCloseModeChange = onAutoCloseModeChange,
            onStageFontPresetChange = onStageFontPresetChange,
            onImportCustomFont = onImportCustomFont,
            onClearCustomFont = onClearCustomFont,
            onStageFontWeightChange = onStageFontWeightChange,
            onStageLetterSpacingChange = onStageLetterSpacingChange,
            onStageLineHeightChange = onStageLineHeightChange,
            currentTrackId = state.document?.id,
            libraryTracks = libraryTracks,
            onSelectCachedTrack = onSelectCachedTrack,
            onDeleteCachedTrack = onDeleteCachedTrack,
            onDeleteCachedTracks = onDeleteCachedTracks,
            onSaveCustomLrc = onSaveCustomLrc,
            onAdjustOffset = onAdjustOffset,
            hasCoverArt = state.coverArtBitmap != null && !state.coverArtBitmap.isRecycled,
            controlledSessionPackage = state.controlledSessionPackage,
            outputDeviceLabel = outputDeviceLabel,
            activeRhythmSourceLabel = activeRhythmSourceLabel,
            onRhythmSourceModeChange = onRhythmSourceModeChange
        )
    }
}

@Composable
private fun HomeBlockHeaderRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    headerTestTag: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag(headerTestTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = Color.White
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF8E8E93),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (trailing != null) {
                trailing()
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "進入${title}詳情頁",
                tint = Color(0xFF8E8E93),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
