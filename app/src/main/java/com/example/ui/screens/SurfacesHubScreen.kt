package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricSelectionStrategy
import com.example.data.model.LyricSourceConfig
import com.example.data.model.MatchQualityLevel
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipAspectMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.StageBackgroundStyle
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.UnavailableLyricAction
import com.example.data.model.WidgetAccentColor
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.data.remote.SpotifyWebApiManager
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsNotificationManager
import com.example.ui.SystemSurfaceStatus
import com.example.ui.components.LyricsSourcesSheet
import com.example.ui.components.ProviderTokenDialog
import com.example.ui.components.liquidGlassCard
import com.example.widget.WidgetSizeTemplate

private val LocalLiquidGlassStrength = compositionLocalOf { 0.65f }

@Composable
fun SurfacesHubScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    isAudioPulseListening: Boolean,
    surfaceStatus: SystemSurfaceStatus,
    onPinWidget: (WidgetSizeTemplate) -> Unit,
    onSyncWidgetNow: () -> Unit,
    onWidgetThemeChange: (WidgetThemeStyle) -> Unit,
    onWidgetBgOpacityChange: (Float) -> Unit,
    onWidgetCornerRadiusChange: (Float) -> Unit,
    onWidgetFontSizeChange: (Float) -> Unit,
    onWidgetTextAlignChange: (WidgetTextAlign) -> Unit,
    onWidgetAccentColorChange: (WidgetAccentColor) -> Unit,
    onWidgetShowHeaderChange: (Boolean) -> Unit,
    onWidgetShowControlsChange: (Boolean) -> Unit,
    onWidgetShowContextChange: (Boolean) -> Unit,
    onWidgetLayoutPresetChange: (WidgetLayoutPreset) -> Unit = {},
    onWidgetShowSecondLineChange: (Boolean) -> Unit = {},
    onWidgetShowTranslationChange: (Boolean) -> Unit = {},
    onToggleLiveNotification: (Boolean) -> Unit,
    onNotificationStyleModeChange: (NotificationStyleMode) -> Unit,
    onOpenPromotionSettings: () -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onTranslationTargetLangChange: (TranslationLanguage) -> Unit,
    onToggleShowProgressInNotif: (Boolean) -> Unit,
    onToggleWordByWord: (Boolean) -> Unit,
    onToggleAudioPulse: (Boolean) -> Unit,
    onAudioPulseIntensityChange: (Float) -> Unit,
    onEnterPip: () -> Unit,
    onPipAspectModeChange: (PipAspectMode) -> Unit,
    onPipStyleModeChange: (PipStyleMode) -> Unit = {},
    onPipSecondLineModeChange: (PipSecondLineMode) -> Unit = {},
    onPipCornerRadiusChange: (Float) -> Unit = {},
    onToggleAutoEnterPip: (Boolean) -> Unit,
    onPipFontSizeChange: (Float) -> Unit,
    onPipTextAlignChange: (WidgetTextAlign) -> Unit,
    onPipAccentColorChange: (WidgetAccentColor) -> Unit,
    onPipShowTranslationChange: (Boolean) -> Unit,
    onPipShowBackgroundChange: (Boolean) -> Unit,
    onPipBgDimOpacityChange: (Float) -> Unit,
    onPipWordByWordChange: (Boolean) -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onChineseModeChange: (ChineseConversionMode) -> Unit,
    onSaveProviderTokens: (appleToken: String, musixmatchToken: String) -> Unit,
    onVerifyAppleMusicToken: (String, (Boolean, String) -> Unit) -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onSelectionStrategyChange: (LyricSelectionStrategy) -> Unit,
    onMinMatchLevelChange: (MatchQualityLevel) -> Unit,
    onPreferredMatchLevelChange: (MatchQualityLevel) -> Unit,
    onUnavailableActionChange: (UnavailableLyricAction) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onStageFontSizeChange: (Float) -> Unit,
    onStageTextAlignChange: (StageTextAlignMode) -> Unit,
    onStageAccentColorChange: (WidgetAccentColor) -> Unit,
    onStageLineSpacingChange: (StageLineSpacing) -> Unit,
    onStageShowPronunciationChange: (Boolean) -> Unit,
    onStageShowBackgroundVocalsChange: (Boolean) -> Unit,
    onStageShowActiveCardChange: (Boolean) -> Unit,
    onStageBgDimOpacityChange: (Float) -> Unit,
    onStageBackgroundStyleChange: (StageBackgroundStyle) -> Unit,
    onLiquidGlassStrengthChange: (Float) -> Unit,
    onHdrGlowIntensityChange: (Float) -> Unit,
    onBluetoothLyricsChange: (Boolean) -> Unit,
    onPlaybackSourceModeChange: (PlaybackSourceMode) -> Unit,
    onSpotifyClientIdChange: (String) -> Unit,
    onConnectSpotify: (String) -> Unit,
    onDisconnectSpotify: () -> Unit,
    onCopyTextMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val clipboardManager = LocalClipboardManager.current
    var selectedWidgetTemplate by remember { mutableStateOf(WidgetSizeTemplate.STANDARD_4X2) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var clientIdInput by remember(prefs.spotifyClientId) { mutableStateOf(prefs.spotifyClientId) }

    CompositionLocalProvider(LocalLiquidGlassStrength provides prefs.liquidGlassStrength) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "多端歌詞顯示中心",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "播放來源（Spotify Web API / Media Session）、舞台自訂、無邊框小工具與子母畫面",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            // 0. PLAYBACK SOURCE SELECTOR (MEDIA SESSION vs SPOTIFY WEB API OAUTH PKCE)
            item {
                val spotifyConnected = prefs.spotifyAccessToken.isNotBlank() && prefs.spotifyClientId.isNotBlank()
                val isSpotifyMode = prefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API
                SurfaceHubCard(
                    icon = Icons.Filled.Headphones,
                    title = "播放來源選擇",
                    badgeText = when {
                        isSpotifyMode && spotifyConnected -> "已連結 Spotify"
                        isSpotifyMode -> "待連結帳號"
                        else -> "Media Session"
                    },
                    badgeActive = (isSpotifyMode && spotifyConnected) || (!isSpotifyMode && surfaceStatus.mediaListenerEnabled)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        PlaybackSourceMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.playbackSourceMode == mode,
                                onClick = { onPlaybackSourceModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("playback_source_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = prefs.playbackSourceMode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    if (isSpotifyMode) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = clientIdInput,
                            onValueChange = {
                                clientIdInput = it
                                onSpotifyClientIdChange(it)
                            },
                            label = { Text("Spotify Client ID") },
                            placeholder = { Text("請貼上 Spotify Developer Dashboard 的 Client ID") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("spotify_client_id_input")
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Redirect URI（請加入 Spotify 後台）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = SpotifyWebApiManager.REDIRECT_URI,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(SpotifyWebApiManager.REDIRECT_URI))
                                        onCopyTextMessage("已複製 Redirect URI：${SpotifyWebApiManager.REDIRECT_URI}")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("copy_spotify_redirect_button")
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

                        if (spotifyConnected) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "已登入：${prefs.spotifyUserDisplayName.ifBlank { "Spotify 使用者" }}（OAuth 2.0 PKCE 安全連線）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { onConnectSpotify(clientIdInput) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("spotify_connect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (spotifyConnected) "重新授權 Spotify" else "連結 Spotify 帳號")
                            }
                            if (spotifyConnected) {
                                OutlinedButton(
                                    onClick = onDisconnectSpotify,
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier.testTag("spotify_disconnect_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LinkOff,
                                        contentDescription = "中斷 Spotify 連結",
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("中斷")
                                }
                            }
                        }
                    }
                }
            }

            // 0.5. LYRICS STAGE CUSTOMIZATION CARD
            item {
                SurfaceHubCard(
                    icon = Icons.Filled.GraphicEq,
                    title = "歌詞舞台外觀自訂",
                    badgeText = "${prefs.stageFontSizeSp.toInt()} sp",
                    badgeActive = true
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "主歌詞字體大小",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${prefs.stageFontSizeSp.toInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.stageFontSizeSp,
                        onValueChange = onStageFontSizeChange,
                        valueRange = 18f..32f,
                        steps = 13,
                        modifier = Modifier.testTag("stage_font_slider")
                    )

                    Text(
                        text = "舞台歌詞對齊方式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        StageTextAlignMode.entries.forEach { align ->
                            FilterChip(
                                selected = prefs.stageTextAlign == align,
                                onClick = { onStageTextAlignChange(align) },
                                label = { Text(align.label) },
                                modifier = Modifier.testTag("stage_align_${align.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "歌詞行距",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StageLineSpacing.entries.forEach { spacing ->
                            FilterChip(
                                selected = prefs.stageLineSpacing == spacing,
                                onClick = { onStageLineSpacingChange(spacing) },
                                label = { Text(spacing.label) },
                                modifier = Modifier.testTag("stage_spacing_${spacing.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "舞台主歌詞顏色",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetAccentColor.entries.forEach { accent ->
                            val selected = prefs.stageAccentColor == accent
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { onStageAccentColorChange(accent) }
                                    .semantics { contentDescription = "歌詞舞台顏色：${accent.label}" }
                                    .testTag("stage_color_${accent.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(accent.colorHex))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "舞台背景暗化程度",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${(prefs.stageBgDimOpacity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.stageBgDimOpacity,
                        onValueChange = onStageBgDimOpacityChange,
                        valueRange = 0f..0.72f,
                        modifier = Modifier.testTag("stage_dim_slider")
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    Text(
                        text = "動態背景風格",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        StageBackgroundStyle.entries.forEach { bgStyle ->
                            FilterChip(
                                selected = prefs.stageBackgroundStyle == bgStyle,
                                onClick = { onStageBackgroundStyleChange(bgStyle) },
                                label = { Text(bgStyle.label) },
                                modifier = Modifier.testTag("bg_style_${bgStyle.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = prefs.stageBackgroundStyle.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "液態玻璃通透／描邊強度",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${(prefs.liquidGlassStrength * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.liquidGlassStrength.coerceIn(0f, 1f),
                        onValueChange = onLiquidGlassStrengthChange,
                        valueRange = 0f..1f,
                        modifier = Modifier.testTag("liquid_glass_strength_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "HDR 逐字高光強度",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${(prefs.hdrGlowIntensity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.hdrGlowIntensity.coerceIn(0f, 1f),
                        onValueChange = onHdrGlowIntensityChange,
                        valueRange = 0f..1f,
                        modifier = Modifier.testTag("hdr_glow_intensity_slider")
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示音譯／羅馬拼音",
                        subtitle = "於支援拼音之詞源（如 Apple Music、網易雲）顯示發音列",
                        checked = prefs.stageShowPronunciation,
                        onCheckedChange = onStageShowPronunciationChange,
                        testTag = "stage_pronunciation_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示和聲／背景副歌",
                        subtitle = "於 TTML / Lyricify 等格式顯示括號和聲歌詞行",
                        checked = prefs.stageShowBackgroundVocals,
                        onCheckedChange = onStageShowBackgroundVocalsChange,
                        testTag = "stage_bg_vocals_switch"
                    )
                }
            }

            // 1. BORDERLESS CUSTOMIZABLE HOME SCREEN WIDGET CARD
            item {
                SurfaceHubCard(
                    icon = Icons.Filled.Widgets,
                    title = "無邊框桌面歌詞小工具",
                    badgeText = if (surfaceStatus.activeWidgetCount > 0) {
                        "已放置 ${surfaceStatus.activeWidgetCount} 個"
                    } else {
                        "無邊框模式"
                    },
                    badgeActive = surfaceStatus.activeWidgetCount > 0
                ) {
                    // Live widget preview reflecting selected size template, background, opacity & corner radius
                    WidgetLivePreview(state = state, sizeTemplate = selectedWidgetTemplate)

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "小工具尺寸範本（加入桌面後可自由縮放 2×1～5×5）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetSizeTemplate.entries.forEach { template ->
                            FilterChip(
                                selected = selectedWidgetTemplate == template,
                                onClick = { selectedWidgetTemplate = template },
                                label = { Text(template.label) },
                                modifier = Modifier.testTag("widget_size_${template.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "小工具樣式版型",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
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
                                modifier = Modifier.testTag("widget_preset_${preset.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "無邊框背景風格",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetThemeStyle.entries.forEach { style ->
                            FilterChip(
                                selected = prefs.widgetTheme == style,
                                onClick = { onWidgetThemeChange(style) },
                                label = { Text(style.label) },
                                modifier = Modifier.testTag("widget_theme_${style.name.lowercase()}")
                            )
                        }
                    }

                    if (prefs.widgetTheme != WidgetThemeStyle.TRANSPARENT) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "背景不透明度",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(prefs.widgetBgOpacity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = prefs.widgetBgOpacity,
                            onValueChange = onWidgetBgOpacityChange,
                            valueRange = 0f..1f,
                            modifier = Modifier.testTag("widget_opacity_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "背景圓角弧度",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${prefs.widgetCornerRadiusDp.toInt()} dp",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = prefs.widgetCornerRadiusDp,
                            onValueChange = onWidgetCornerRadiusChange,
                            valueRange = 0f..36f,
                            modifier = Modifier.testTag("widget_corner_radius_slider")
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "文字對齊方式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        WidgetTextAlign.entries.forEach { align ->
                            FilterChip(
                                selected = prefs.widgetTextAlign == align,
                                onClick = { onWidgetTextAlignChange(align) },
                                label = { Text(align.label) },
                                modifier = Modifier.testTag("widget_align_${align.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "主歌詞顏色",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetAccentColor.entries.forEach { accent ->
                            val selected = prefs.widgetAccentColor == accent
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { onWidgetAccentColorChange(accent) }
                                    .semantics { contentDescription = "小工具顏色：${accent.label}" }
                                    .testTag("widget_color_${accent.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(accent.colorHex))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "主歌詞字體大小",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${prefs.widgetFontSizeSp.toInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.widgetFontSizeSp,
                        onValueChange = onWidgetFontSizeChange,
                        valueRange = 14f..28f,
                        steps = 13,
                        modifier = Modifier.testTag("widget_font_slider")
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示歌名與歌手列",
                        subtitle = "關閉可讓桌面只留下純粹漂浮的歌詞",
                        checked = prefs.widgetShowHeader,
                        onCheckedChange = onWidgetShowHeaderChange,
                        testTag = "widget_show_header_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示上下句預覽",
                        subtitle = "關閉只保留目前正在唱的主歌詞",
                        checked = prefs.widgetShowContextLines,
                        onCheckedChange = onWidgetShowContextChange,
                        testTag = "widget_show_context_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示第二行（下一句）",
                        subtitle = "於支援多行之版型顯示下一句預告",
                        checked = prefs.widgetShowSecondLine,
                        onCheckedChange = onWidgetShowSecondLineChange,
                        testTag = "widget_show_second_line_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示翻譯行",
                        subtitle = "僅在有翻譯資料時顯示，無翻譯時自動隱藏不留白",
                        checked = prefs.widgetShowTranslation,
                        onCheckedChange = onWidgetShowTranslationChange,
                        testTag = "widget_show_translation_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示播放控制鍵",
                        subtitle = "上一首／播放暫停／下一首快捷鍵",
                        checked = prefs.widgetShowControls,
                        onCheckedChange = onWidgetShowControlsChange,
                        testTag = "widget_show_controls_switch"
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onPinWidget(selectedWidgetTemplate) },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hub_pin_widget_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Widgets,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("加入 ${selectedWidgetTemplate.label}")
                        }

                        OutlinedButton(
                            onClick = onSyncWidgetNow,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            modifier = Modifier.testTag("hub_sync_widget_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "重新整理小工具",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 2. LIVE NOTIFICATION CARD (Selectable Category: Default Live Updates vs Media Style)
            item {
                val notifOn = prefs.liveNotificationEnabled && surfaceStatus.notificationPermissionGranted
                val isMediaStyle = prefs.notificationStyleMode == NotificationStyleMode.MEDIA
                SurfaceHubCard(
                    icon = Icons.Filled.NotificationsActive,
                    title = "即時通知歌詞",
                    badgeText = when {
                        !notifOn -> "已關閉"
                        isMediaStyle -> "媒體通知版"
                        else -> "Live Updates"
                    },
                    badgeActive = notifOn
                ) {
                    LiveNotificationPreview(state = state)

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "通知顯示類別",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NotificationStyleMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.notificationStyleMode == mode,
                                onClick = { onNotificationStyleModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("notif_style_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = prefs.notificationStyleMode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SettingSwitchRow(
                        title = "開啟即時通知歌詞",
                        subtitle = if (isMediaStyle) {
                            "以標準媒體播放器通知顯示封面、目前歌詞與播放控制鍵"
                        } else {
                            "將完整歌詞交由系統狀態列與即時更新膠囊自動捲動，並顯示封面與進度條"
                        },
                        checked = prefs.liveNotificationEnabled,
                        onCheckedChange = onToggleLiveNotification,
                        testTag = "hub_live_notif_switch"
                    )

                    if (!isMediaStyle) {
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onOpenPromotionSettings,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_open_promotion_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (surfaceStatus.promotedNotificationsAllowed) {
                                    "管理 Live Updates 狀態列顯示權限（已允許）"
                                } else {
                                    "前往系統允許 Live Updates 顯示於狀態列"
                                }
                            )
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )

                        SettingSwitchRow(
                            title = "通知中顯示播放進度條",
                            subtitle = "隨目前歌曲時間同步推進通知進度",
                            checked = prefs.showProgressInNotification,
                            onCheckedChange = onToggleShowProgressInNotif,
                            testTag = "hub_notif_progress_switch"
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "車載／藍牙歌詞廣播（AVRCP）",
                        subtitle = "透過系統媒體資訊同步目前歌詞至藍牙耳機與車機螢幕（不影響兩行即時通知）",
                        checked = prefs.bluetoothLyricsEnabled,
                        onCheckedChange = onBluetoothLyricsChange,
                        testTag = "hub_bluetooth_lyrics_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "顯示雙語翻譯歌詞",
                        subtitle = "於歌詞舞台、桌面小工具、即時通知與（可選）子母畫面顯示翻譯",
                        checked = prefs.showTranslation,
                        onCheckedChange = onToggleShowTranslation,
                        testTag = "hub_show_translation_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "自動翻譯無翻譯歌詞",
                        subtitle = "載入不含內建翻譯的歌曲時自動翻譯為目標語言",
                        checked = prefs.autoTranslateEnabled,
                        onCheckedChange = onToggleAutoTranslate,
                        testTag = "hub_auto_translate_switch"
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "預設翻譯目標語言",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        TranslationLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = prefs.translationTargetLang == lang,
                                onClick = { onTranslationTargetLangChange(lang) },
                                label = { Text(lang.label) },
                                modifier = Modifier.testTag("translate_lang_${lang.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // 3. PURE PICTURE-IN-PICTURE & AUDIO-REACTIVE PULSE CARD
            item {
                SurfaceHubCard(
                    icon = Icons.Filled.PictureInPictureAlt,
                    title = "純歌詞子母畫面 & 律動背景",
                    badgeText = if (isAudioPulseListening) "律動收音中" else prefs.pipAspectMode.label,
                    badgeActive = true
                ) {
                    val previewAspect = prefs.pipAspectMode.ratioWidth.toFloat() /
                        prefs.pipAspectMode.ratioHeight.toFloat()

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .aspectRatio(previewAspect)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF0A0B12))
                        ) {
                            PipLyricsScreen(state = state, beatEnergy = beatEnergy)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SettingSwitchRow(
                        title = "背景律動",
                        subtitle = "優先使用 Visualizer 輸出混音讀取（免分享畫面、免麥克風）；若被阻擋或靜音，自動改依播放進度與歌詞節拍推估",
                        checked = prefs.audioPulseEnabled,
                        onCheckedChange = onToggleAudioPulse,
                        testTag = "hub_audio_pulse_switch"
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    val strengthPct = (prefs.audioPulseIntensity * 100f).toInt().coerceIn(0, 100)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "律動強度",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$strengthPct",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = strengthPct.toFloat(),
                        onValueChange = { onAudioPulseIntensityChange((it / 100f).coerceIn(0f, 1f)) },
                        valueRange = 0f..100f,
                        enabled = prefs.audioPulseEnabled,
                        modifier = Modifier.testTag("audio_pulse_intensity_slider")
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "原生逐字掃描效果",
                        subtitle = "僅在歌詞具備真實逐字時間軸（TTML / YRC / QRC / KRC / RichSync）時啟用；一般 LRC 會清晰整行顯示",
                        checked = prefs.wordByWordEnabled,
                        onCheckedChange = onToggleWordByWord,
                        testTag = "hub_word_by_word_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    Text(
                        text = "子母畫面風格",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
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
                                modifier = Modifier.testTag("pip_style_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "第二行顯示",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PipSecondLineMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.pipSecondLineMode == mode,
                                onClick = { onPipSecondLineModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("pip_second_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "浮動視窗比例",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PipAspectMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.pipAspectMode == mode,
                                onClick = { onPipAspectModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("pip_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "子母畫面圓角弧度",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${prefs.pipCornerRadiusDp.toInt()} dp",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.pipCornerRadiusDp,
                        onValueChange = onPipCornerRadiusChange,
                        valueRange = 0f..32f,
                        modifier = Modifier.testTag("pip_corner_radius_slider")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "子母畫面歌詞字體大小",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${prefs.pipFontSizeSp.toInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.pipFontSizeSp,
                        onValueChange = onPipFontSizeChange,
                        valueRange = 14f..28f,
                        steps = 13,
                        modifier = Modifier.testTag("pip_font_slider")
                    )

                    Text(
                        text = "子母畫面對齊方式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        WidgetTextAlign.entries.forEach { align ->
                            FilterChip(
                                selected = prefs.pipTextAlign == align,
                                onClick = { onPipTextAlignChange(align) },
                                label = { Text(align.label) },
                                modifier = Modifier.testTag("pip_align_${align.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "子母畫面歌詞顏色",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        WidgetAccentColor.entries.forEach { accent ->
                            val selected = prefs.pipAccentColor == accent
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { onPipAccentColorChange(accent) }
                                    .semantics { contentDescription = "子母畫面顏色：${accent.label}" }
                                    .testTag("pip_color_${accent.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(accent.colorHex))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "子母畫面顯示動態背景",
                        subtitle = "關閉可改為純深色背景以專注閱讀歌詞",
                        checked = prefs.pipShowBackground,
                        onCheckedChange = onPipShowBackgroundChange,
                        testTag = "pip_show_bg_switch"
                    )

                    if (prefs.pipShowBackground) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "背景遮罩暗度",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(prefs.pipBgDimOpacity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = prefs.pipBgDimOpacity,
                            onValueChange = onPipBgDimOpacityChange,
                            valueRange = 0f..0.75f,
                            modifier = Modifier.testTag("pip_dim_slider")
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "子母畫面顯示翻譯",
                        subtitle = "預設關閉保持純歌詞，開啟後同步顯示下方翻譯行",
                        checked = prefs.pipShowTranslation,
                        onCheckedChange = onPipShowTranslationChange,
                        testTag = "pip_show_translation_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "子母畫面逐字流光掃描",
                        subtitle = "獨立控制子母畫面是否顯示 Apple Music 風格逐字推進效果",
                        checked = prefs.pipWordByWord,
                        onCheckedChange = onPipWordByWordChange,
                        testTag = "pip_word_by_word_switch"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    SettingSwitchRow(
                        title = "返回桌面時自動進入子母畫面",
                        subtitle = "播放歌詞時按 Home 鍵自動縮小成純歌詞浮動視窗",
                        checked = prefs.autoEnterPip,
                        onCheckedChange = onToggleAutoEnterPip,
                        testTag = "hub_auto_pip_switch"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = onEnterPip,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hub_launch_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureInPictureAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("立即開啟純歌詞子母畫面")
                    }
                }
            }

            // 4. SYSTEM MUSIC SYNC & CHINESE CONVERSION
            item {
                SurfaceHubCard(
                    icon = Icons.Filled.Headphones,
                    title = "系統音樂自動同步 & 簡繁轉換",
                    badgeText = if (surfaceStatus.mediaListenerEnabled) "已授權監聽" else "未授權",
                    badgeActive = surfaceStatus.mediaListenerEnabled
                ) {
                    Text(
                        text = "開啟「通知存取權」後，播放 Spotify、YouTube Music 或 Apple Music 時會自動從 Apple Music、Musixmatch、網易雲、QQ 音樂、酷狗與 LRCLIB 匹配最佳逐字／同步歌詞與封面。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    FilledTonalButton(
                        onClick = onOpenNotificationListenerSettings,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_media_listener_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (surfaceStatus.mediaListenerEnabled) {
                                "管理通知存取權限（已啟用）"
                            } else {
                                "前往授權系統媒體通知監聽"
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = { showSourcesSheet = true },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hub_open_sources_sheet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("歌詞來源順序、選擇策略與逐字設定")
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )

                    Text(
                        text = "繁簡字體即時轉換",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ChineseConversionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.chineseMode == mode,
                                onClick = { onChineseModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("chinese_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
    }

    if (showSourcesSheet) {
        LyricsSourcesSheet(
            prefs = prefs,
            onDismiss = { showSourcesSheet = false },
            onSourceConfigsChange = onSourceConfigsChange,
            onSelectionStrategyChange = onSelectionStrategyChange,
            onMinMatchLevelChange = onMinMatchLevelChange,
            onPreferredMatchLevelChange = onPreferredMatchLevelChange,
            onUnavailableActionChange = onUnavailableActionChange,
            onPreferWordByWordChange = onPreferWordByWordChange,
            onWordByWordDisplayChange = onToggleWordByWord,
            onOpenTokenDialog = {
                showSourcesSheet = false
                showTokenDialog = true
            }
        )
    }

    if (showTokenDialog) {
        ProviderTokenDialog(
            initialAppleToken = prefs.appleMusicToken,
            initialMusixmatchToken = prefs.musixmatchToken,
            onDismiss = { showTokenDialog = false },
            onVerifyAppleToken = onVerifyAppleMusicToken,
            onSave = onSaveProviderTokens
        )
    }
}

@Composable
private fun SurfaceHubCard(
    icon: ImageVector,
    title: String,
    badgeText: String,
    badgeActive: Boolean,
    content: @Composable () -> Unit
) {
    val glassStrength = LocalLiquidGlassStrength.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                strength = glassStrength,
                baseColor = Color(0xFF0E1019),
                accentTint = Color.White,
                cornerRadiusDp = 24.dp
            )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (badgeActive) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (badgeActive) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun WidgetLivePreview(
    state: LyricsPlaybackState,
    sizeTemplate: WidgetSizeTemplate
) {
    val prefs = state.preferences
    val opacity = if (prefs.widgetTheme == WidgetThemeStyle.TRANSPARENT) 0f else prefs.widgetBgOpacity
    val isLightSurface = prefs.widgetTheme == WidgetThemeStyle.WARM_LIGHT && opacity >= 0.45f
    val isCompactBar = sizeTemplate == WidgetSizeTemplate.BAR_4X1
    val isLargeStage = sizeTemplate == WidgetSizeTemplate.LARGE_4X4
    val cornerShape = RoundedCornerShape(prefs.widgetCornerRadiusDp.coerceIn(0f, 36f).dp)

    val coverImg = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    val widgetBgBrush = when (prefs.widgetTheme) {
        WidgetThemeStyle.TRANSPARENT -> Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
        WidgetThemeStyle.ALBUM_BLUR -> Brush.linearGradient(
            listOf(Color(0xFF1D2340).copy(alpha = opacity), Color(0xFF3A213C).copy(alpha = opacity))
        )
        WidgetThemeStyle.DARK_GLASS -> Brush.linearGradient(
            listOf(Color(0xFF111422).copy(alpha = opacity), Color(0xFF1B2036).copy(alpha = opacity))
        )
        WidgetThemeStyle.NEON_STAGE -> Brush.linearGradient(
            listOf(Color(0xFF1C1538).copy(alpha = opacity), Color(0xFF472034).copy(alpha = opacity))
        )
        WidgetThemeStyle.OCEAN_MIST -> Brush.linearGradient(
            listOf(Color(0xFF0D1B2A).copy(alpha = opacity), Color(0xFF154858).copy(alpha = opacity))
        )
        WidgetThemeStyle.WARM_LIGHT -> Brush.linearGradient(
            listOf(Color(0xFFFCF9F4).copy(alpha = opacity), Color(0xFFECE5DA).copy(alpha = opacity))
        )
        WidgetThemeStyle.VINYL_CARD -> Brush.linearGradient(
            listOf(Color(0xFF161118).copy(alpha = opacity), Color(0xFF281A24).copy(alpha = opacity))
        )
    }

    val titleColor = if (isLightSurface) Color(0xFF18181B) else Color.White
    val subColor = if (isLightSurface) Color(0xFF5A5D6A) else Color.White.copy(alpha = 0.78f)
    val contextColor = if (isLightSurface) Color(0xFF18181B).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.56f)

    val textAlign = when (prefs.widgetTextAlign) {
        WidgetTextAlign.LEFT -> TextAlign.Start
        WidgetTextAlign.CENTER -> TextAlign.Center
        WidgetTextAlign.RIGHT -> TextAlign.End
    }

    // Subtle simulated wallpaper backdrop so borderless transparency & backgrounds are immediately clear
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1D2442), Color(0xFF352248), Color(0xFF422335))
                )
            )
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cornerShape)
                .background(widgetBgBrush)
        ) {
            if (prefs.widgetTheme == WidgetThemeStyle.ALBUM_BLUR && coverImg != null && opacity > 0.02f) {
                Image(
                    bitmap = coverImg,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(opacity)
                        .blur(18.dp)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.42f * opacity))
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(if (isLargeStage) 8.dp else 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (isCompactBar) 10.dp else if (isLargeStage) 24.dp else 14.dp)
            ) {
                if (prefs.widgetShowHeader && !isCompactBar) {
                    Text(
                        text = "${state.displayTitle} · ${state.displayArtist}",
                        style = MaterialTheme.typography.labelMedium,
                        color = subColor,
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                if (prefs.widgetShowContextLines && !isCompactBar) {
                    state.displayPreviousLine?.let { prev ->
                        Text(
                            text = prev,
                            style = MaterialTheme.typography.bodySmall,
                            color = contextColor,
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val previewFont = when {
                    isCompactBar -> prefs.widgetFontSizeSp.coerceAtMost(19f)
                    isLargeStage -> (prefs.widgetFontSizeSp + 3f).coerceAtMost(26f)
                    else -> prefs.widgetFontSizeSp.coerceAtMost(23f)
                }

                Text(
                    text = state.displayCurrentLine,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = previewFont.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(prefs.widgetAccentColor.colorHex),
                    textAlign = textAlign,
                    maxLines = if (isLargeStage) 3 else if (isCompactBar) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                state.displayCurrentTranslation?.let { trans ->
                    Text(
                        text = trans,
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor,
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (prefs.widgetShowContextLines && !isCompactBar && !state.isCurrentInstrumental) {
                    state.displayNextLine?.takeIf { it != "♪" }?.let { next ->
                        Text(
                            text = next,
                            style = MaterialTheme.typography.bodySmall,
                            color = contextColor,
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (prefs.widgetShowControls && !isCompactBar) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = null,
                            tint = titleColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = titleColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                            tint = titleColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNotificationPreview(state: LyricsPlaybackState) {
    val coverBitmap = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val fullLyricChip = LiveLyricsNotificationManager.resolveSystemScrollText(state)
    val isMediaStyle = state.preferences.notificationStyleMode == NotificationStyleMode.MEDIA

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isMediaStyle) {
            // Mini simulated Android 16 Live Update status bar chip preview (system-style marquee)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "狀態列膠囊預覽",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "♫ $fullLyricChip",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        modifier = Modifier
                            .widthIn(max = 156.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (isMediaStyle) Color(0xFF1A1B2E).copy(alpha = 0.88f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isMediaStyle && coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.28f)
                            .blur(18.dp)
                    )
                }
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = state.displayCurrentLine,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val nextLyric = state.displayNextLine
                                ?.trim()
                                ?.takeIf { it.isNotBlank() && it != "♪" }
                            val secondaryLine = when {
                                !nextLyric.isNullOrBlank() -> nextLyric
                                !state.displayCurrentTranslation.isNullOrBlank() -> state.displayCurrentTranslation!!
                                else -> "${state.displayTitle} · ${state.displayArtist}"
                            }
                            Text(
                                text = secondaryLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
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
                                    imageVector = Icons.Filled.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    if (isMediaStyle || state.preferences.showProgressInNotification) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { state.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = if (isMediaStyle) Color.White else MaterialTheme.colorScheme.primary,
                            trackColor = if (isMediaStyle) Color.White.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surface
                        )
                    }
                    if (isMediaStyle) {
                        Spacer(modifier = Modifier.height(8.dp))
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
                                modifier = Modifier.size(24.dp)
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
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
