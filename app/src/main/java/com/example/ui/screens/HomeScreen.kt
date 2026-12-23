package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.SourceFetchLog
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import kotlinx.coroutines.delay
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsNotificationManager
import com.example.ui.SystemSurfaceStatus
import com.example.ui.components.StageSettingsSheet
import com.example.ui.components.liquidGlassCard
import com.example.ui.theme.rememberLyricFontFamily
import com.example.widget.WidgetSizeTemplate

/**
 * Dynamic Lyrics-style Home Screen with three interactive live-preview sections:
 * 1. 即時活動 (Live Activity: status-bar pill + lock/notification card)
 * 2. 子母畫面 (Picture-in-Picture: 4 styles + size, opacity, corner radius, second line & translation)
 * 3. 小工具 (Widgets: 6 presets + second line & translation toggles + pin to launcher)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    surfaceStatus: SystemSurfaceStatus,
    isAudioPulseListening: Boolean,
    hasLiveMicSignal: Boolean,
    captureStatusText: String,
    fetchLogs: List<SourceFetchLog>,
    hasActiveMediaProjection: Boolean,
    onRefreshPlaybackAndLyrics: () -> Unit,
    onToggleLiveNotification: (Boolean) -> Unit,
    onNotificationStyleModeChange: (NotificationStyleMode) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleShowProgressInNotif: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onPipStyleModeChange: (PipStyleMode) -> Unit,
    onPipSecondLineModeChange: (PipSecondLineMode) -> Unit,
    onPipTextAlignChange: (WidgetTextAlign) -> Unit = {},
    onPipFontSizeChange: (Float) -> Unit,
    onPipBgDimOpacityChange: (Float) -> Unit,
    onPipCornerRadiusChange: (Float) -> Unit,
    onWidgetLayoutPresetChange: (WidgetLayoutPreset) -> Unit,
    onWidgetShowSecondLineChange: (Boolean) -> Unit,
    onWidgetShowTranslationChange: (Boolean) -> Unit,
    onPinWidget: (WidgetSizeTemplate) -> Unit,
    onOpenStage: () -> Unit,
    onOpenLibrary: () -> Unit = {},
    onOpenSurfaces: () -> Unit = {},
    // Settings sheet callbacks
    onToggleAudioPulse: () -> Unit,
    onAudioPulseIntensityChange: (Float) -> Unit,
    onFlowStrengthChange: (Float) -> Unit,
    onStageAnchorChange: (Float) -> Unit,
    onChineseModeChange: (ChineseConversionMode) -> Unit,
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit,
    onTranslationTargetLangChange: (TranslationLanguage) -> Unit,
    onPlaybackSourceModeChange: (PlaybackSourceMode) -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onWordByWordDisplayChange: (Boolean) -> Unit,
    onStageFontSizeChange: (Float) -> Unit,
    onStageTextAlignChange: (StageTextAlignMode) -> Unit,
    onStageLineSpacingChange: (StageLineSpacing) -> Unit,
    onStageBgDimOpacityChange: (Float) -> Unit,
    onStageShowPronunciationChange: (Boolean) -> Unit,
    onForceRefetch: () -> Unit,
    onClearCache: () -> Unit,
    onClearAutoCacheOnly: () -> Unit = onClearCache,
    onRequestMediaAudioCapture: () -> Unit,
    onStopMediaAudioCapture: () -> Unit,
    // Page 10 General & Dynamic Island / Lockscreen settings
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
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val hasActiveTrack = state.document != null
    val coverBitmap = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(400, 900))
    }

    var showHelpDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showLiveActivitySheet by remember { mutableStateOf(false) }

    // Sequential entrance choreography for the 3 preview cards
    var showSection1 by remember { mutableStateOf(false) }
    var showSection2 by remember { mutableStateOf(false) }
    var showSection3 by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        showSection1 = true
        delay(80L)
        showSection2 = true
        delay(80L)
        showSection3 = true
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header: Large App Name + Capsule Toolbar (Search / Refresh / Help / Settings)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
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
                                color = Color(0xFFFFF1E0)
                            )
                            Text(
                                text = if (hasActiveTrack) {
                                    "${state.displayTitle} · ${state.displayArtist}"
                                } else {
                                    "靈動歌詞 · 開啟播放器即可即時同步"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.76f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Reference-style capsule toolbar: Search / Refresh / Help / Settings
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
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
                                        tint = Color.White.copy(alpha = 0.90f)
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
            }

            // 1. LIVE ACTIVITY SECTION (即時活動)
            item {
                AnimatedVisibility(
                    visible = showSection1,
                    enter = fadeIn(tween(300)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 }
                ) {
                val notifOn = prefs.liveNotificationEnabled && surfaceStatus.notificationPermissionGranted
                HomeSectionCard(
                    icon = Icons.Filled.NotificationsActive,
                    title = "即時活動",
                    badgeText = if (notifOn) "已啟用" else "點此設定",
                    badgeActive = notifOn,
                    glassStrength = prefs.liquidGlassStrength
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "動態島／狀態列與通知歌詞卡",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = if (hasActiveTrack) {
                                    "點選下方預覽可調整第二行與翻譯顯示"
                                } else {
                                    "尚未偵測到播放中的歌曲，開啟 Spotify 後自動同步"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = prefs.liveNotificationEnabled,
                            onCheckedChange = onToggleLiveNotification,
                            modifier = Modifier.testTag("home_live_activity_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Live Dynamic Island / Floating Pill + Notification Card Preview (clickable to tweak)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showLiveActivitySheet = true }
                            .testTag("home_live_activity_preview")
                    ) {
                        // Simulated status-bar floating lyric pill reflecting Dynamic Island settings
                        val islandMainText = if (hasActiveTrack) {
                            LiveLyricsNotificationManager.resolveSystemScrollText(state)
                        } else {
                            "開啟播放器開始同步歌詞"
                        }
                        val islandTranslation = if (hasActiveTrack && prefs.islandShowTranslation) {
                            state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                        } else null
                        val islandMaxWidth = if (prefs.islandWidthMode == IslandWidthMode.MAX) 320.dp else 220.dp
                        val islandTintColor = if (prefs.islandUseCoverColor && hasActiveTrack) {
                            Color(0xFF281F36).copy(alpha = 0.90f)
                        } else {
                            Color(0xFF0A0B10).copy(alpha = 0.92f)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = islandTintColor,
                                border = BorderStroke(
                                    1.dp,
                                    if (prefs.islandUseCoverColor && hasActiveTrack) {
                                        Color(0xFFFFE6CC).copy(alpha = 0.34f)
                                    } else {
                                        Color.White.copy(alpha = 0.22f)
                                    }
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.14f))
                                    ) {
                                        if (coverBitmap != null) {
                                            Image(
                                                bitmap = coverBitmap,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.MusicNote,
                                                contentDescription = null,
                                                tint = Color(0xFF34D399),
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = islandMainText,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = prefs.islandFontSizeMode.sizeSp.sp,
                                                fontWeight = lyricFontWeight
                                            ),
                                            color = Color(0xFFFFF1E0),
                                            maxLines = 1,
                                            modifier = Modifier
                                                .widthIn(max = islandMaxWidth)
                                                .basicMarquee(iterations = Int.MAX_VALUE)
                                        )
                                        if (islandTranslation != null) {
                                            Text(
                                                text = islandTranslation,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = lyricFontFamily,
                                                    fontSize = (prefs.islandFontSizeMode.sizeSp - 2.5f).coerceAtLeast(10f).sp,
                                                    fontWeight = lyricFontWeight
                                                ),
                                                color = Color.White.copy(alpha = 0.72f),
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .widthIn(max = islandMaxWidth)
                                                    .basicMarquee(iterations = Int.MAX_VALUE)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Simulated lock-screen / notification lyric card
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF151828).copy(alpha = 0.84f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (coverBitmap != null) {
                                    Image(
                                        bitmap = coverBitmap,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .matchParentSize()
                                            .alpha(0.28f)
                                            .blur(20.dp)
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    if (!hasActiveTrack) {
                                        EmptyPreviewPrompt(
                                            text = "等待播放器訊號 · 請開啟 Spotify 或任一音樂 App"
                                        )
                                    } else {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = state.displayCurrentLine,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontFamily = lyricFontFamily,
                                                        fontWeight = lyricFontWeight
                                                    ),
                                                    color = Color(0xFFFFF1E0),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val secondLine = when {
                                                    prefs.showTranslation && !state.displayCurrentTranslation.isNullOrBlank() ->
                                                        state.displayCurrentTranslation
                                                    !state.displayNextLine.isNullOrBlank() && state.displayNextLine != "♪" ->
                                                        state.displayNextLine
                                                    else -> "${state.displayTitle} · ${state.displayArtist}"
                                                }
                                                Text(
                                                    text = secondLine.orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontFamily = lyricFontFamily,
                                                        fontWeight = lyricFontWeight
                                                    ),
                                                    color = Color.White.copy(alpha = 0.72f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.White.copy(alpha = 0.14f))
                                            ) {
                                                if (coverBitmap != null) {
                                                    Image(
                                                        bitmap = coverBitmap,
                                                        contentDescription = state.displayTitle,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Filled.GraphicEq,
                                                        contentDescription = null,
                                                        tint = Color.White
                                                    )
                                                }
                                            }
                                        }
                                        if (prefs.showProgressInNotification || prefs.notificationStyleMode == NotificationStyleMode.MEDIA) {
                                            LinearProgressIndicator(
                                                progress = { state.progressFraction },
                                                color = Color(0xFFFFF1E0),
                                                trackColor = Color.White.copy(alpha = 0.22f),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        TextButton(
                            onClick = { showLiveActivitySheet = true },
                            modifier = Modifier.testTag("home_live_activity_config_button")
                        ) {
                            Text("調整第二行與翻譯顯示", color = Color(0xFFFFF1E0))
                        }
                    }
                }
                }
            }

            // 2. PICTURE-IN-PICTURE SECTION (子母畫面)
            item {
                AnimatedVisibility(
                    visible = showSection2,
                    enter = fadeIn(tween(320)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 }
                ) {
                HomeSectionCard(
                    icon = Icons.Filled.PictureInPictureAlt,
                    title = "子母畫面",
                    badgeText = prefs.pipStyleMode.label,
                    badgeActive = true,
                    glassStrength = prefs.liquidGlassStrength
                ) {
                    val previewAspect = when (prefs.pipStyleMode) {
                        PipStyleMode.FLOATING_BAR -> 2.35f
                        PipStyleMode.COMPACT_CARD -> 1.85f
                        PipStyleMode.VINYL_CARD -> 1.75f
                        PipStyleMode.FULL_LYRICS_CARD -> 1.35f
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AnimatedContent(
                            targetState = prefs.pipStyleMode,
                            transitionSpec = {
                                (scaleIn(initialScale = 0.92f, animationSpec = tween(260)) + fadeIn(tween(220)))
                                    .togetherWith(scaleOut(targetScale = 0.92f, animationSpec = tween(180)) + fadeOut(tween(160)))
                            },
                            label = "home_pip_style_preview"
                        ) { mode ->
                            val aspect = when (mode) {
                                PipStyleMode.FLOATING_BAR -> 2.35f
                                PipStyleMode.COMPACT_CARD -> 1.85f
                                PipStyleMode.VINYL_CARD -> 1.75f
                                PipStyleMode.FULL_LYRICS_CARD -> 1.35f
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.94f)
                                    .aspectRatio(aspect)
                                    .clip(RoundedCornerShape(prefs.pipCornerRadiusDp.coerceIn(0f, 32f).dp))
                            ) {
                                if (hasActiveTrack) {
                                    PipLyricsScreen(state = state, beatEnergy = beatEnergy)
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(prefs.pipCornerRadiusDp.coerceIn(0f, 32f).dp),
                                        color = Color(0xFF141624).copy(alpha = 0.85f),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        EmptyPreviewPrompt(text = "尚未播放音樂 · 開啟播放器後即可預覽子母畫面")
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // 4 PiP style chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        PipStyleMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.pipStyleMode == mode,
                                onClick = { onPipStyleModeChange(mode) },
                                label = { Text(mode.label) },
                                colors = darkChipColors(),
                                modifier = Modifier.testTag("home_pip_style_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Second line mode chips (none / next line / translation)
                    Text(
                        text = "第二行顯示",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PipSecondLineMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.pipSecondLineMode == mode,
                                onClick = { onPipSecondLineModeChange(mode) },
                                label = { Text(mode.label) },
                                colors = darkChipColors(),
                                modifier = Modifier.testTag("home_pip_second_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Text alignment selector (Page 10: 置中 / 靠左 / 靠右 right below 第二行顯示)
                    Text(
                        text = "文字對齊",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            WidgetTextAlign.CENTER,
                            WidgetTextAlign.LEFT,
                            WidgetTextAlign.RIGHT
                        ).forEach { alignMode ->
                            FilterChip(
                                selected = prefs.pipTextAlign == alignMode,
                                onClick = { onPipTextAlignChange(alignMode) },
                                label = { Text(alignMode.label) },
                                colors = darkChipColors(),
                                modifier = Modifier.testTag("home_pip_align_${alignMode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Compact tuning sliders: size / opacity / corner radius
                    CompactSliderRow(
                        label = "字體大小",
                        valueText = "${prefs.pipFontSizeSp.toInt()} sp",
                        value = prefs.pipFontSizeSp,
                        range = 14f..28f,
                        onValueChange = onPipFontSizeChange,
                        testTag = "home_pip_font_slider"
                    )
                    CompactSliderRow(
                        label = "背景暗度",
                        valueText = "${(prefs.pipBgDimOpacity * 100).toInt()}%",
                        value = prefs.pipBgDimOpacity,
                        range = 0f..0.80f,
                        onValueChange = onPipBgDimOpacityChange,
                        testTag = "home_pip_dim_slider"
                    )
                    CompactSliderRow(
                        label = "圓角弧度",
                        valueText = "${prefs.pipCornerRadiusDp.toInt()} dp",
                        value = prefs.pipCornerRadiusDp,
                        range = 0f..32f,
                        onValueChange = onPipCornerRadiusChange,
                        testTag = "home_pip_radius_slider"
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = onEnterPip,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_launch_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureInPictureAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("開啟子母畫面")
                    }
                }
                }
            }

            // 3. WIDGETS SECTION (小工具)
            item {
                AnimatedVisibility(
                    visible = showSection3,
                    enter = fadeIn(tween(340)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 }
                ) {
                HomeSectionCard(
                    icon = Icons.Filled.Widgets,
                    title = "小工具",
                    badgeText = if (surfaceStatus.activeWidgetCount > 0) {
                        "已放置 ${surfaceStatus.activeWidgetCount} 個"
                    } else {
                        prefs.widgetLayoutPreset.label
                    },
                    badgeActive = surfaceStatus.activeWidgetCount > 0,
                    glassStrength = prefs.liquidGlassStrength
                ) {
                    HomeWidgetLivePreview(
                        state = state,
                        hasActiveTrack = hasActiveTrack,
                        onClick = onOpenStage
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetLayoutPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = prefs.widgetLayoutPreset == preset,
                                onClick = { onWidgetLayoutPresetChange(preset) },
                                label = { Text(preset.label) },
                                colors = darkChipColors(),
                                modifier = Modifier.testTag("home_widget_preset_${preset.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "顯示第二行（下一句）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Switch(
                            checked = prefs.widgetShowSecondLine,
                            onCheckedChange = onWidgetShowSecondLineChange,
                            modifier = Modifier.testTag("home_widget_second_line_switch")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "顯示翻譯行（有翻譯時顯示）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Switch(
                            checked = prefs.widgetShowTranslation,
                            onCheckedChange = onWidgetShowTranslationChange,
                            modifier = Modifier.testTag("home_widget_translation_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val pinTemplate = when (prefs.widgetLayoutPreset) {
                        WidgetLayoutPreset.SINGLE_LINE,
                        WidgetLayoutPreset.MINIMAL_TRANSPARENT -> WidgetSizeTemplate.BAR_4X1
                        else -> WidgetSizeTemplate.STANDARD_4X2
                    }
                    OutlinedButton(
                        onClick = { onPinWidget(pinTemplate) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_pin_widget_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Widgets,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("加入桌面小工具（${prefs.widgetLayoutPreset.label}）", color = Color.White)
                    }
                }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("詞韻使用說明") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("• 首頁三大區塊可即時預覽與調整即時活動、子母畫面、桌面小工具。")
                    Text("• 點選底部「正在播放列」進入完整歌詞舞台；控制按鈕只負責切換或暫停。")
                    Text("• 頂部「重新整理」會重新讀取目前播放器並清除該曲快取、重抓逐字歌詞。")
                    Text("• 律動改用 Visualizer 輸出混音讀取，不要求分享畫面，也不使用麥克風。")
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("知道了")
                }
            }
        )
    }

    if (showLiveActivitySheet) {
        ModalBottomSheet(
            onDismissRequest = { showLiveActivitySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF151828),
            contentColor = Color.White
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "即時活動顯示設定",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "通知樣式",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotificationStyleMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.notificationStyleMode == mode,
                            onClick = { onNotificationStyleModeChange(mode) },
                            label = { Text(mode.label) },
                            colors = darkChipColors()
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("浮動歌詞條顯示翻譯（若有）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "有翻譯時同步顯示於浮動歌詞條第二行，無翻譯自動隱藏",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Switch(
                        checked = prefs.islandShowTranslation,
                        onCheckedChange = onIslandShowTranslationChange,
                        modifier = Modifier.testTag("home_live_island_translation_switch")
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("鎖定畫面／通知歌詞卡顯示翻譯（若有）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "開啟後優先於通知歌詞卡第二行顯示目前翻譯",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Switch(
                        checked = prefs.showTranslation,
                        onCheckedChange = onToggleShowTranslation,
                        modifier = Modifier.testTag("home_live_card_translation_switch")
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("顯示第二行進度條", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "於通知卡片下方同步顯示播放進度",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Switch(
                        checked = prefs.showProgressInNotification,
                        onCheckedChange = onToggleShowProgressInNotif
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Text(
                    text = "自動關閉",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    AutoCloseDurationMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.autoCloseMode == mode,
                            onClick = { onAutoCloseModeChange(mode) },
                            label = { Text(mode.label) },
                            colors = darkChipColors(),
                            modifier = Modifier.testTag("home_live_autoclose_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showSettingsSheet) {
        StageSettingsSheet(
            prefs = prefs,
            fetchLogs = fetchLogs,
            captureStatusText = captureStatusText,
            hasActiveMediaProjection = hasActiveMediaProjection || isAudioPulseListening,
            hasLiveMediaAudioSignal = hasLiveMicSignal,
            onDismiss = { showSettingsSheet = false },
            onToggleAudioPulse = onToggleAudioPulse,
            onAudioPulseIntensityChange = onAudioPulseIntensityChange,
            onFlowStrengthChange = onFlowStrengthChange,
            onStageAnchorChange = onStageAnchorChange,
            onChineseModeChange = onChineseModeChange,
            onTranslationDisplayModeChange = onTranslationDisplayModeChange,
            onTranslationTargetLangChange = onTranslationTargetLangChange,
            onShowTranslationChange = onToggleShowTranslation,
            onPlaybackSourceModeChange = onPlaybackSourceModeChange,
            onSourceConfigsChange = onSourceConfigsChange,
            onPreferWordByWordChange = onPreferWordByWordChange,
            onWordByWordDisplayChange = onWordByWordDisplayChange,
            onStageFontSizeChange = onStageFontSizeChange,
            onStageTextAlignChange = onStageTextAlignChange,
            onStageLineSpacingChange = onStageLineSpacingChange,
            onStageBgDimOpacityChange = onStageBgDimOpacityChange,
            onStageShowPronunciationChange = onStageShowPronunciationChange,
            onForceRefetch = onForceRefetch,
            onClearCache = onClearCache,
            onClearAutoCacheOnly = onClearAutoCacheOnly,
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
            onOpenLibrary = {
                showSettingsSheet = false
                onOpenLibrary()
            },
            onStageFontPresetChange = onStageFontPresetChange,
            onImportCustomFont = onImportCustomFont,
            onClearCustomFont = onClearCustomFont,
            onStageFontWeightChange = onStageFontWeightChange,
            onStageLetterSpacingChange = onStageLetterSpacingChange,
            onStageLineHeightChange = onStageLineHeightChange,
            onSpotifyClientIdChange = onSpotifyClientIdChange,
            onConnectSpotify = onConnectSpotify,
            onDisconnectSpotify = onDisconnectSpotify,
            onCopyTextMessage = onCopyTextMessage,
            liveBeatValue = liveBeatValue
        )
    }
}

@Composable
private fun HomeSectionCard(
    icon: ImageVector,
    title: String,
    badgeText: String,
    badgeActive: Boolean,
    glassStrength: Float,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        shape = shape,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassCard(
                shape = shape,
                strength = glassStrength,
                baseColor = Color(0xFF101322),
                accentTint = Color.White,
                cornerRadiusDp = 24.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = Color(0xFFFFF1E0),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (badgeActive) Color(0xFF064E3B).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(
                        1.dp,
                        if (badgeActive) Color(0xFF34D399).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.18f)
                    )
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (badgeActive) Color(0xFFA7F3D0) else Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun HomeWidgetLivePreview(
    state: LyricsPlaybackState,
    hasActiveTrack: Boolean,
    onClick: () -> Unit
) {
    val prefs = state.preferences
    val preset = prefs.widgetLayoutPreset
    val coverBmp = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(400, 900))
    }
    val cornerShape = RoundedCornerShape(prefs.widgetCornerRadiusDp.coerceIn(0f, 32f).dp)
    val isTransparent = preset == WidgetLayoutPreset.MINIMAL_TRANSPARENT || prefs.widgetTheme == WidgetThemeStyle.TRANSPARENT
    val bgBrush = when {
        isTransparent -> Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
        preset == WidgetLayoutPreset.VINYL_DISC || prefs.widgetTheme == WidgetThemeStyle.VINYL_CARD ->
            Brush.linearGradient(listOf(Color(0xFF141016).copy(alpha = if (coverBmp != null) 0.36f else 0.78f), Color(0xFF241820).copy(alpha = if (coverBmp != null) 0.28f else 0.72f)))
        else -> Brush.linearGradient(listOf(Color(0xFF121520).copy(alpha = if (coverBmp != null) 0.26f else 0.56f), Color(0xFF1E1A24).copy(alpha = if (coverBmp != null) 0.22f else 0.48f)))
    }
    val showThumb = preset == WidgetLayoutPreset.COVER_CONTROLS || preset == WidgetLayoutPreset.VINYL_DISC
    val showControls = preset == WidgetLayoutPreset.COVER_CONTROLS

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cornerShape)
                .background(bgBrush)
        ) {
            if (!isTransparent && coverBmp != null) {
                Image(
                    bitmap = coverBmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.76f)
                        .blur(18.dp)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.20f))
                )
            }
            if (!hasActiveTrack) {
                EmptyPreviewPrompt(
                    text = "等待播放中 · 開啟播放器後預覽桌面小工具",
                    modifier = Modifier.padding(vertical = 22.dp)
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (showThumb) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(if (preset == WidgetLayoutPreset.VINYL_DISC) CircleShape else RoundedCornerShape(12.dp))
                                    .background(if (preset == WidgetLayoutPreset.VINYL_DISC) Color(0xFF0C0C10) else Color.White.copy(alpha = 0.14f))
                            ) {
                                if (coverBmp != null) {
                                    Image(
                                        bitmap = coverBmp,
                                        contentDescription = state.displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = if (preset == WidgetLayoutPreset.VINYL_DISC) {
                                            Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                        } else {
                                            Modifier.fillMaxSize()
                                        }
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (preset != WidgetLayoutPreset.SINGLE_LINE && preset != WidgetLayoutPreset.MINIMAL_TRANSPARENT) {
                                Text(
                                    text = "${state.displayTitle} · ${state.displayArtist}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.68f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = state.displayCurrentLine,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = lyricFontFamily,
                                    fontWeight = lyricFontWeight
                                ),
                                color = Color(0xFFFFF1E0),
                                maxLines = if (preset == WidgetLayoutPreset.SINGLE_LINE) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val trans = state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                            val secondText = when {
                                preset == WidgetLayoutPreset.SINGLE_LINE -> null
                                preset == WidgetLayoutPreset.CURRENT_PLUS_TRANSLATION && prefs.widgetShowTranslation && trans != null -> trans
                                prefs.widgetShowTranslation && trans != null -> trans
                                prefs.widgetShowSecondLine -> state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                                else -> null
                            }
                            if (secondText != null) {
                                Text(
                                    text = secondText,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = lyricFontFamily,
                                        fontWeight = lyricFontWeight
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (showControls) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Icon(
                                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPreviewPrompt(
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.62f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.80f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFFFFF1E0)
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun darkChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.White.copy(alpha = 0.08f),
    labelColor = Color.White.copy(alpha = 0.82f),
    selectedContainerColor = Color(0xFF064E3B).copy(alpha = 0.85f),
    selectedLabelColor = Color(0xFFA7F3D0)
)
