package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AutoCloseDurationMode
import com.example.data.model.ChineseConversionMode
import com.example.data.model.DisplayPreferences
import com.example.data.model.IslandFontSizeMode
import com.example.data.model.IslandWidthMode
import com.example.data.model.LyricFontPreset
import com.example.data.model.LyricSourceConfig
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.RhythmSourceMode
import com.example.data.model.SourceFetchLog
import com.example.data.model.StageBackgroundStyle
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.remote.SpotifyWebApiManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-featured Settings ModalBottomSheet for the Lyrics Stage containing all 5 sections:
 * 1. 播放來源 (Media Session / Spotify Web API)
 * 2. 歌詞來源 (逐字優先、詞源開關與排序、重新抓取、清除快取、來源診斷 Log)
 * 3. 舞台外觀 (字體大小、對齊、行距、背景暗化、翻譯顯示、目標語言、原文/繁體/簡體)
 * 4. 當前歌詞高度 (30%–70% viewport anchor slider with live stage preview)
 * 5. 律動 (開關、強度 0–100、流動強度 0–100、目前來源狀態、授權讀取媒體聲音)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StageSettingsSheet(
    prefs: DisplayPreferences,
    fetchLogs: List<SourceFetchLog>,
    captureStatusText: String,
    isVisualizerActive: Boolean,
    hasLiveMediaAudioSignal: Boolean,
    onDismiss: () -> Unit,
    onPlaybackSourceModeChange: (PlaybackSourceMode) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onWordByWordDisplayChange: (Boolean) -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onForceRefetch: () -> Unit,
    onClearCache: () -> Unit,
    onStageFontSizeChange: (Float) -> Unit,
    onStageTextAlignChange: (StageTextAlignMode) -> Unit,
    onStageLineSpacingChange: (StageLineSpacing) -> Unit,
    onStageBgDimOpacityChange: (Float) -> Unit,
    onStageBackgroundStyleChange: (StageBackgroundStyle) -> Unit = {},
    onStageShowPronunciationChange: (Boolean) -> Unit = {},
    onShowTranslationChange: (Boolean) -> Unit,
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit,
    onTranslationTargetLangChange: (TranslationLanguage) -> Unit,
    onChineseModeChange: (ChineseConversionMode) -> Unit,
    onStageAnchorChange: (Float) -> Unit,
    onToggleAudioPulse: () -> Unit,
    onAudioPulseIntensityChange: (Float) -> Unit,
    onFlowStrengthChange: (Float) -> Unit,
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
    onClearAutoCacheOnly: () -> Unit = onClearCache,
    onOpenLibrary: (() -> Unit)? = null,
    onOpenSurfaces: (() -> Unit)? = null,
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
    liveBeatValue: Float = 0f,
    hasCoverArt: Boolean = false,
    controlledSessionPackage: String? = null,
    outputDeviceLabel: String = "",
    activeRhythmSourceLabel: String = "",
    onRhythmSourceModeChange: (RhythmSourceMode) -> Unit = {},
    currentTrackId: Long? = null,
    libraryTracks: List<com.example.data.local.CachedLyricEntity> = emptyList(),
    onSelectCachedTrack: (com.example.data.local.CachedLyricEntity) -> Unit = {},
    onDeleteCachedTrack: (Long) -> Unit = {},
    onDeleteCachedTracks: (List<Long>) -> Unit = {},
    onSaveCustomLrc: (id: Long, title: String, artist: String, rawLrc: String) -> Unit = { _, _, _, _ -> },
    onAdjustOffset: (Long) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showLogsExpanded by remember { mutableStateOf(false) }
    var showCacheManagerSheet by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141622),
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.28f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "設定",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_done_button")
                ) {
                    Text("完成", color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            }

            // 0. 一般設定 (Page 10)
            SettingsSectionCard(icon = Icons.Filled.Tune, title = "一般設定") {
                SettingsSwitchRow(
                    title = "顯示繁體中文",
                    subtitle = "開啟時將簡體歌詞即時轉換為台灣繁體顯示",
                    checked = prefs.chineseMode == ChineseConversionMode.TRADITIONAL,
                    onCheckedChange = { enabled ->
                        onChineseModeChange(if (enabled) ChineseConversionMode.TRADITIONAL else ChineseConversionMode.ORIGINAL)
                    },
                    testTag = "settings_traditional_chinese_switch"
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("全域歌詞延遲", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Text(
                            text = "與單曲時間軸偏移疊加（目前 ${if (prefs.globalLyricDelayMs >= 0) "+" else ""}${prefs.globalLyricDelayMs} ms）",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { onAdjustGlobalLyricDelayMs(-100L) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("settings_global_delay_minus")
                        ) { Text("-") }
                        OutlinedButton(
                            onClick = { onAdjustGlobalLyricDelayMs(100L) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("settings_global_delay_plus")
                        ) { Text("+") }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val offsetSecLabel = if (prefs.lyricOffsetMs == 0L) "0.0s" else "%+.1fs".format(prefs.lyricOffsetMs / 1000f)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("目前歌曲時間軸偏移", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Text(
                            text = "僅微調目前歌詞同步（目前 $offsetSecLabel）",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onAdjustOffset(-500L) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("settings_track_offset_minus")
                        ) { Text("-0.5s") }
                        if (prefs.lyricOffsetMs != 0L) {
                            TextButton(
                                onClick = { onAdjustOffset(-prefs.lyricOffsetMs) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("settings_track_offset_reset")
                            ) { Text("歸零") }
                        }
                        OutlinedButton(
                            onClick = { onAdjustOffset(500L) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("settings_track_offset_plus")
                        ) { Text("+0.5s") }
                    }
                }

                SettingsSwitchRow(
                    title = "優先使用 Apple Music 式逐字歌詞",
                    subtitle = "優先查詢 BiniLyrics/lrc.red 與 BetterLyrics TTML；切換後會重抓歌詞",
                    checked = prefs.preferWordByWordLyrics,
                    onCheckedChange = onPreferWordByWordChange,
                    testTag = "settings_apple_word_priority_switch"
                )

                SettingsSwitchRow(
                    title = "模糊匹配",
                    subtitle = "精確匹配不到時才啟用模糊比對（可能配到錯誤版本）",
                    checked = prefs.fuzzyMatchEnabled,
                    onCheckedChange = onFuzzyMatchChange,
                    testTag = "settings_fuzzy_match_switch"
                )

                SettingsSwitchRow(
                    title = "即時活動歌詞自動開始顯示",
                    subtitle = "偵測到播放時自動啟用即時活動與狀態列歌詞",
                    checked = prefs.liveActivityAutoStart,
                    onCheckedChange = onLiveActivityAutoStartChange,
                    testTag = "settings_live_auto_start_switch"
                )

                SettingsSwitchRow(
                    title = "預設開啟全螢幕歌詞",
                    subtitle = "App 啟動時直接展開完整歌詞舞台",
                    checked = prefs.defaultFullscreenStage,
                    onCheckedChange = onDefaultFullscreenStageChange,
                    testTag = "settings_default_fullscreen_switch"
                )

                OutlinedButton(
                    onClick = onClearAutoCacheOnly,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_clear_auto_cache_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("清除自動歌詞快取（保留手動匯入／選定）")
                }

                OutlinedButton(
                    onClick = { showCacheManagerSheet = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_open_cache_manager_button")
                ) {
                    Icon(Icons.Filled.LibraryMusic, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("管理已快取歌詞 (${libraryTracks.size})")
                }
            }

            // Note: 「動態島／鎖定畫面設定」區塊與即時活動三項已依新版規格移除，
            // 僅保留於首頁「即時活動」設定視窗中。

            // 1. 播放來源（Media Session / Spotify Web API 連接與狀態管理）
            SettingsSectionCard(icon = Icons.Filled.Tune, title = "播放來源") {
                val clipboardManager = LocalClipboardManager.current
                val spotifyConnected = prefs.spotifyAccessToken.isNotBlank() || prefs.spotifyRefreshToken.isNotBlank()
                var clientIdInput by remember(prefs.spotifyClientId) { mutableStateOf(prefs.spotifyClientId) }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PlaybackSourceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.playbackSourceMode == mode,
                            onClick = { onPlaybackSourceModeChange(mode) },
                            label = {
                                Text(
                                    if (mode == PlaybackSourceMode.MEDIA_SESSION) "Media Session" else "Spotify API"
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_playback_${mode.name.lowercase()}")
                        )
                    }
                }

                // Active controlled MediaSession package status (for transport / seek debugging)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (!controlledSessionPackage.isNullOrBlank()) {
                        Color(0xFF1E3A5F).copy(alpha = 0.55f)
                    } else {
                        Color.White.copy(alpha = 0.06f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (!controlledSessionPackage.isNullOrBlank()) {
                            Color(0xFF60A5FA).copy(alpha = 0.55f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_controlled_media_session_badge")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (!controlledSessionPackage.isNullOrBlank()) {
                                "目前控制中的 Media Session：$controlledSessionPackage"
                            } else {
                                "目前控制中的 Media Session：無作用中播放器"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (!controlledSessionPackage.isNullOrBlank()) Color(0xFFBFDBFE) else Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = if (!controlledSessionPackage.isNullOrBlank()) {
                                "點擊歌詞跳轉、播放／暫停與上下首將優先轉送至此播放器"
                            } else {
                                "請確認「通知存取權」已開啟並正在播放音樂"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.58f)
                        )
                    }
                }

                // Compact Spotify connection status pill (always visible in Settings)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (spotifyConnected) Color(0xFF064E3B).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(
                        1.dp,
                        if (spotifyConnected) Color(0xFF34D399).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (spotifyConnected) {
                                "Spotify：已連結（${prefs.spotifyUserDisplayName.ifBlank { "Spotify 使用者" }}）"
                            } else {
                                "Spotify：未連結"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (spotifyConnected) Color(0xFFA7F3D0) else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.weight(1f)
                        )
                        if (prefs.playbackSourceMode != PlaybackSourceMode.SPOTIFY_WEB_API) {
                            Text(
                                text = "切至 Spotify API 設定",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF34D399)
                            )
                        }
                    }
                }

                if (prefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API) {
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = {
                            clientIdInput = it
                            onSpotifyClientIdChange(it)
                        },
                        label = { Text("Spotify Client ID") },
                        placeholder = { Text("請貼上 Spotify Developer Dashboard 的 Client ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF34D399),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                            focusedLabelColor = Color(0xFF34D399),
                            unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
                            cursorColor = Color(0xFF34D399)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_spotify_client_id_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.06f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Redirect URI（請加入 Spotify 後台）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.68f)
                                )
                                Text(
                                    text = SpotifyWebApiManager.REDIRECT_URI,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(SpotifyWebApiManager.REDIRECT_URI))
                                    onCopyTextMessage("已複製 Redirect URI：${SpotifyWebApiManager.REDIRECT_URI}")
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_copy_spotify_redirect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "複製 Redirect URI",
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("複製")
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onConnectSpotify(clientIdInput) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1DB954),
                                contentColor = Color(0xFF04220E)
                            ),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_spotify_connect_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Link,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (spotifyConnected) "重新授權 Spotify" else "連結 Spotify 帳號",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (spotifyConnected) {
                            OutlinedButton(
                                onClick = onDisconnectSpotify,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier.testTag("settings_spotify_disconnect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LinkOff,
                                    contentDescription = "登出 Spotify 帳號",
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("登出")
                            }
                        }
                    }

                    Text(
                        text = "Client ID、Redirect URI 與登入憑證會持久保存（更新 App、清除歌詞快取或切換設定皆不會清除）。Token 過期會自動更新，失敗時提示重新登入；若 API 暫時不可用會自動退回 Media Session。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            }

            // 2. 歌詞來源
            SettingsSectionCard(icon = Icons.Filled.LibraryMusic, title = "歌詞來源與快取") {
                SettingsSwitchRow(
                    title = "自動抓取優先逐字歌詞",
                    subtitle = "依序查 BiniLyrics → BetterLyrics → QQ QRC → Unison → 網易雲 YRC",
                    checked = prefs.preferWordByWordLyrics,
                    onCheckedChange = onPreferWordByWordChange,
                    testTag = "settings_prefer_word_switch"
                )
                SettingsSwitchRow(
                    title = "啟用逐字平滑填色顯示",
                    subtitle = "僅對真正的逐字／逐音節時間軸生效",
                    checked = prefs.wordByWordEnabled,
                    onCheckedChange = onWordByWordDisplayChange,
                    testTag = "settings_word_display_switch"
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                Text(
                    text = "詞源開關與順序（關閉逐行源 LRCLIB 後將完全不查詢）",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f)
                )

                val configs = prefs.sourceConfigs
                configs.forEachIndexed { idx, config ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${config.provider.label}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (config.enabled) Color.White else Color.White.copy(alpha = 0.45f)
                            )
                            Text(
                                text = if (config.provider.supportsNativeWordByWord) "逐字詞源" else "逐行詞源",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (config.provider.supportsNativeWordByWord) Color(0xFF34D399) else Color(0xFFFFB74D)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val mutable = configs.toMutableList()
                                    val tmp = mutable[idx - 1]
                                    mutable[idx - 1] = mutable[idx]
                                    mutable[idx] = tmp
                                    onSourceConfigsChange(mutable)
                                }
                            },
                            enabled = idx > 0
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = "上移詞源",
                                tint = if (idx > 0) Color.White else Color.White.copy(alpha = 0.25f)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (idx < configs.lastIndex) {
                                    val mutable = configs.toMutableList()
                                    val tmp = mutable[idx + 1]
                                    mutable[idx + 1] = mutable[idx]
                                    mutable[idx] = tmp
                                    onSourceConfigsChange(mutable)
                                }
                            },
                            enabled = idx < configs.lastIndex
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = "下移詞源",
                                tint = if (idx < configs.lastIndex) Color.White else Color.White.copy(alpha = 0.25f)
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = { enabled ->
                                val mutable = configs.toMutableList()
                                mutable[idx] = config.copy(enabled = enabled)
                                onSourceConfigsChange(mutable)
                            },
                            modifier = Modifier.testTag("settings_source_toggle_${config.provider.name.lowercase()}")
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        onClick = onForceRefetch,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_force_refetch_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("重新抓取歌詞")
                    }
                    OutlinedButton(
                        onClick = onClearCache,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_clear_cache_button")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("清除快取")
                    }
                }

                // Expandable Source Fetch Diagnostic Logs
                Surface(
                    onClick = { showLogsExpanded = !showLogsExpanded },
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_toggle_fetch_logs")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "來源查詢診斷 Log (${fetchLogs.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Icon(
                            imageVector = if (showLogsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "展開或收合診斷記錄",
                            tint = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
                if (showLogsExpanded) {
                    SourceFetchLogList(logs = fetchLogs)
                }
            }

            // 3. 舞台外觀
            SettingsSectionCard(icon = Icons.Filled.Palette, title = "舞台外觀與語系") {
                val fontChipColors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.White.copy(alpha = 0.08f),
                    labelColor = Color.White.copy(alpha = 0.85f),
                    selectedContainerColor = Color(0xFF064E3B),
                    selectedLabelColor = Color(0xFFA7F3D0)
                )
                Text("歌詞字體（同步套用至舞台、子母畫面與預覽）", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    LyricFontPreset.entries.forEach { preset ->
                        val isCustomEmpty = preset == LyricFontPreset.CUSTOM && prefs.stageCustomFontPath.isBlank()
                        FilterChip(
                            selected = prefs.stageFontPreset == preset,
                            onClick = {
                                if (isCustomEmpty) onImportCustomFont() else onStageFontPresetChange(preset)
                            },
                            label = {
                                Text(
                                    if (preset == LyricFontPreset.CUSTOM && prefs.stageCustomFontName.isNotBlank()) {
                                        prefs.stageCustomFontName.substringBeforeLast('.').take(10)
                                    } else {
                                        preset.label
                                    }
                                )
                            },
                            colors = fontChipColors,
                            modifier = Modifier.testTag("settings_font_${preset.name.lowercase()}")
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onImportCustomFont,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_import_custom_font_button")
                    ) {
                        Text("匯入字體 (TTF/OTF)")
                    }
                    if (prefs.stageCustomFontPath.isNotBlank()) {
                        TextButton(
                            onClick = onClearCustomFont,
                            modifier = Modifier.testTag("settings_clear_custom_font_button")
                        ) {
                            Text("重設預設", color = Color(0xFFFFB74D))
                        }
                    }
                }

                Text("字重（預設 800）", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(600 to "600", 700 to "700", 800 to "800", 900 to "900").forEach { (w, label) ->
                        FilterChip(
                            selected = prefs.stageFontWeightValue == w,
                            onClick = { onStageFontWeightChange(w) },
                            label = { Text(label) },
                            colors = fontChipColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_font_weight_$w")
                        )
                    }
                }

                SliderRow(
                    label = "主歌詞字體大小",
                    valueText = "${prefs.stageFontSizeSp.roundToInt()} sp",
                    value = prefs.stageFontSizeSp,
                    valueRange = 18f..32f,
                    onValueChange = onStageFontSizeChange,
                    testTag = "settings_font_size_slider"
                )
                SliderRow(
                    label = "行距倍率",
                    valueText = "${"%.2f".format(prefs.stageLineHeightMultiplier)}x",
                    value = prefs.stageLineHeightMultiplier,
                    valueRange = 1.05f..1.65f,
                    onValueChange = onStageLineHeightChange,
                    testTag = "settings_line_height_slider"
                )
                SliderRow(
                    label = "字距",
                    valueText = "${"%.2f".format(prefs.stageLetterSpacingEm)} em",
                    value = prefs.stageLetterSpacingEm,
                    valueRange = -0.02f..0.12f,
                    onValueChange = onStageLetterSpacingChange,
                    testTag = "settings_letter_spacing_slider"
                )
                SliderRow(
                    label = "背景暗化程度（預設 0%）",
                    valueText = "${(prefs.stageBgDimOpacity * 100f).roundToInt()}%",
                    value = prefs.stageBgDimOpacity,
                    valueRange = 0f..0.60f,
                    onValueChange = onStageBgDimOpacityChange,
                    testTag = "settings_bg_dim_slider"
                )

                Text("舞台背景模式（與子母畫面獨立設定）", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    StageBackgroundStyle.entries.forEach { bgStyle ->
                        FilterChip(
                            selected = prefs.stageBackgroundStyle == bgStyle,
                            onClick = { onStageBackgroundStyleChange(bgStyle) },
                            label = { Text(bgStyle.label) },
                            modifier = Modifier.testTag("settings_stage_bg_${bgStyle.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = prefs.stageBackgroundStyle.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.56f)
                )

                Text("對齊方式", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    StageTextAlignMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.stageTextAlign == mode,
                            onClick = { onStageTextAlignChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Text("行距", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StageLineSpacing.entries.forEach { spacing ->
                        FilterChip(
                            selected = prefs.stageLineSpacing == spacing,
                            onClick = { onStageLineSpacingChange(spacing) },
                            label = { Text(spacing.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SettingsSwitchRow(
                    title = "顯示發音／羅馬拼音",
                    subtitle = "BetterLyrics 來源依規格預設關閉，僅顯示主歌詞與翻譯",
                    checked = prefs.stageShowPronunciation,
                    onCheckedChange = onStageShowPronunciationChange,
                    testTag = "settings_show_pronunciation_switch"
                )

                SettingsSwitchRow(
                    title = "顯示翻譯行",
                    subtitle = "優先採用 TTML 內建翻譯，否則使用線上逐行翻譯快取",
                    checked = prefs.showTranslation,
                    onCheckedChange = onShowTranslationChange,
                    testTag = "settings_show_translation_switch"
                )

                Text("翻譯顯示方式", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TranslationDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.translationDisplayMode == mode,
                            onClick = { onTranslationDisplayModeChange(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text("翻譯目標語言", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    TranslationLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = prefs.translationTargetLang == lang,
                            onClick = { onTranslationTargetLangChange(lang) },
                            label = { Text(lang.label) }
                        )
                    }
                }

                Text("簡繁轉換（預設繁體・逐字保留時間軸）", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val labels = listOf(
                        ChineseConversionMode.ORIGINAL to "原文",
                        ChineseConversionMode.TRADITIONAL to "繁體",
                        ChineseConversionMode.SIMPLIFIED to "簡體"
                    )
                    labels.forEach { (mode, label) ->
                        FilterChip(
                            selected = prefs.chineseMode == mode,
                            onClick = { onChineseModeChange(mode) },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_chinese_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // 4. 當前歌詞高度（0%–70% viewport anchor；預設約 4% = 第一行）
            SettingsSectionCard(icon = Icons.Filled.VerticalAlignCenter, title = "當前歌詞高度") {
                SliderRow(
                    label = "視窗定位（預設第一行，調整時舞台即時預覽）",
                    valueText = "${(prefs.stageAnchorFraction * 100f).roundToInt()}%",
                    value = prefs.stageAnchorFraction.coerceIn(0.0f, 0.70f),
                    valueRange = 0.0f..0.70f,
                    onValueChange = onStageAnchorChange,
                    testTag = "settings_stage_anchor_slider"
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val anchorPresets = listOf(
                        0.04f to "第一行 (4%)",
                        0.16f to "第二行 (16%)",
                        0.38f to "中間 (38%)"
                    )
                    anchorPresets.forEach { (frac, label) ->
                        FilterChip(
                            selected = abs(prefs.stageAnchorFraction - frac) < 0.025f,
                            onClick = { onStageAnchorChange(frac) },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_stage_anchor_preset_${(frac * 100).roundToInt()}")
                        )
                    }
                }
            }

            // 5. 律動（背景流動與 Visualizer 輸出混音偵測）
            SettingsSectionCard(icon = Icons.Filled.GraphicEq, title = "背景流動與律動") {
                SettingsSwitchRow(
                    title = "啟用背景律動",
                    subtitle = "0 完全靜止，100 強烈放大／變亮／變飽和",
                    checked = prefs.audioPulseEnabled,
                    onCheckedChange = { onToggleAudioPulse() },
                    testTag = "settings_rhythm_enabled_switch"
                )

                val intensityPct = (prefs.audioPulseIntensity * 100f).roundToInt().coerceIn(0, 100)
                SliderRow(
                    label = "律動強度（預設 70）",
                    valueText = "$intensityPct",
                    value = intensityPct.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onAudioPulseIntensityChange((it / 100f).coerceIn(0f, 1f)) },
                    testTag = "settings_rhythm_intensity_slider"
                )

                val flowPct = (prefs.flowStrength * 100f).roundToInt().coerceIn(0, 100)
                SliderRow(
                    label = "背景色塊流動幅度",
                    valueText = "$flowPct",
                    value = flowPct.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onFlowStrengthChange((it / 100f).coerceIn(0f, 1f)) },
                    testTag = "settings_flow_strength_slider"
                )

                // Cover art extraction status pill (shows neutral misty gray notice when no cover is provided)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (hasCoverArt) Color(0xFF10B981).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(
                        1.dp,
                        if (hasCoverArt) Color(0xFF34D399).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (hasCoverArt) {
                            "封面取色：已套用通知／Spotify 封面色盤"
                        } else {
                            "封面取色：目前無通知封面，使用深霧灰微漸層中性背景"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasCoverArt) Color(0xFF6EE7B7) else Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                // Multi-option rhythm source mode selector
                Text(
                    text = "律動來源模式",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    RhythmSourceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.rhythmSourceMode == mode,
                            onClick = { onRhythmSourceModeChange(mode) },
                            label = { Text(mode.label, maxLines = 1) },
                            modifier = Modifier.testTag("settings_rhythm_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = prefs.rhythmSourceMode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f)
                )

                val resolvedSourceLabel = when {
                    !prefs.audioPulseEnabled -> "關閉"
                    isVisualizerActive && hasLiveMediaAudioSignal -> "Visualizer 輸出混音"
                    activeRhythmSourceLabel.isNotBlank() -> activeRhythmSourceLabel
                    else -> prefs.rhythmSourceMode.label
                }
                val beatReadout = "%.2f".format(liveBeatValue.coerceIn(0f, 1f))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "目前來源：$resolvedSourceLabel",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (resolvedSourceLabel.startsWith("Visualizer")) Color(0xFF34D399) else Color.White
                            )
                            Text(
                                text = "beatValue：$beatReadout",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFFFFF1E0)
                            )
                        }
                        if (outputDeviceLabel.isNotBlank()) {
                            Text(
                                text = "偵測輸出裝置：$outputDeviceLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF93C5FD)
                            )
                        }
                        Text(
                            text = captureStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }

                Text(
                    text = "可自由切換自動、Visualizer 輸出混音（session 0，不需分享畫面、不用麥克風）、逐字時間節拍推估、音訊輸出裝置輔助或 BPM 網格。不收錄環境音、不上傳任何音訊資料。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )

                if (isVisualizerActive) {
                    OutlinedButton(
                        onClick = onStopMediaAudioCapture,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_stop_media_audio_button")
                    ) {
                        Text("停止 Visualizer 輸出混音")
                    }
                } else {
                    Button(
                        onClick = onRequestMediaAudioCapture,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF10B981),
                            contentColor = Color(0xFF06291D)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_grant_media_audio_button")
                    ) {
                        Text("啟用 Visualizer 輸出混音律動", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showCacheManagerSheet) {
        CacheManagerSheet(
            currentTrackId = currentTrackId,
            libraryTracks = libraryTracks,
            onDismiss = { showCacheManagerSheet = false },
            onSelectCachedTrack = { entity ->
                onSelectCachedTrack(entity)
                showCacheManagerSheet = false
                onDismiss()
            },
            onDeleteTrack = onDeleteCachedTrack,
            onDeleteTracks = onDeleteCachedTracks,
            onClearAutoCacheOnly = onClearAutoCacheOnly,
            onSaveCustomLrc = onSaveCustomLrc
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF34D399)
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF34D399),
                activeTrackColor = Color(0xFF34D399),
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
fun SourceFetchLogList(
    logs: List<SourceFetchLog>,
    modifier: Modifier = Modifier
) {
    if (logs.isEmpty()) {
        Text(
            text = "尚無查詢記錄。切換歌曲或點擊「重新抓取歌詞」後，這裡會顯示各詞源的 HTTP 狀態與解析結果。",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.60f),
            modifier = modifier.padding(vertical = 4.dp)
        )
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        logs.forEach { log ->
            val accent = if (log.accepted) Color(0xFF34D399) else Color(0xFFFFB74D)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.30f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = log.source,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Text(
                            text = "HTTP ${if (log.httpStatus > 0) log.httpStatus else "-"} · 筆數 ${log.resultCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                    if (log.query.isNotBlank()) {
                        Text(
                            text = "查詢：${log.query}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    Text(
                        text = "timing=${log.timingType.ifBlank { "-" }} · ${log.lineCount} 行 / ${log.wordCount} 字" +
                            if (log.selectedTitle.isNotBlank()) " · 命中「${log.selectedTitle}」" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    if (log.reason.isNotBlank()) {
                        Text(
                            text = "原因：${log.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (log.accepted) Color(0xFFA7F3D0) else Color(0xFFFFD5C4)
                        )
                    }
                }
            }
        }
    }
}
