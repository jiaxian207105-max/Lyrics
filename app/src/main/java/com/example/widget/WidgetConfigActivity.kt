package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.LyricFlowApp
import com.example.data.model.WidgetTextAlign
import com.example.engine.LyricsPlaybackState
import com.example.ui.screens.SpinningVinylDiscPreview
import com.example.ui.theme.LyricFlowTheme
import kotlin.math.roundToInt

/**
 * Fully independent per-instance Home Screen Widget configuration Activity.
 * All 14 settings are scoped strictly to this single appWidgetId (no bulk-apply button).
 */
class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setResult(RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val appWidgetManager = AppWidgetManager.getInstance(this)
        val providerClassName = appWidgetManager.getAppWidgetInfo(appWidgetId)?.provider?.className
        val widgetKind = LyricsAppWidgetProvider.widgetKindForProvider(providerClassName)
        val widgetTier = LyricsAppWidgetProvider.resolveWidgetTier(
            widgetKind = widgetKind,
            options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        )
        val defaultCoverStyle = LyricsAppWidgetProvider.defaultCoverForProvider(providerClassName, null)
        val defaultShowControls = LyricsAppWidgetProvider.defaultShowControlsFor(widgetKind, widgetTier)
        val defaultArtPos = LyricsAppWidgetProvider.defaultArtworkPositionFor(widgetKind, widgetTier)
        val initialConfig = WidgetInstanceConfigStore.get(
            context = this,
            appWidgetId = appWidgetId,
            defaultCoverStyle = defaultCoverStyle,
            defaultShowPlaybackControls = defaultShowControls,
            defaultArtworkPosition = defaultArtPos
        )
        val app = application as? LyricFlowApp

        setContent {
            LyricFlowTheme {
                val state by (app?.lyricsEngine?.state
                    ?: kotlinx.coroutines.flow.MutableStateFlow(LyricsPlaybackState()))
                    .collectAsStateWithLifecycle()

                WidgetConfigScreen(
                    widgetKind = widgetKind,
                    initialConfig = initialConfig,
                    playbackState = state,
                    onCancel = { finish() },
                    onSave = { updated ->
                        WidgetInstanceConfigStore.save(this, appWidgetId, updated)
                        LyricsAppWidgetProvider.updateSingleWidget(this, appWidgetId, state)
                        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    widgetKind: WidgetKind,
    initialConfig: WidgetInstanceConfig,
    playbackState: LyricsPlaybackState,
    onCancel: () -> Unit,
    onSave: (WidgetInstanceConfig) -> Unit
) {
    var config by remember { mutableStateOf(initialConfig) }
    val coverBitmap = remember(playbackState.coverVersion, playbackState.coverArtBitmap) {
        playbackState.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val previewHeightDp = when (widgetKind) {
        WidgetKind.PURE_LYRICS -> 88
        WidgetKind.LARGE_STAGE -> 236
        else -> 156
    }
    val previewBgBitmap = remember(
        config.themeColor,
        config.cornerRadiusDp,
        config.bgDimOpacity,
        previewHeightDp,
        playbackState.coverVersion,
        playbackState.coverArtBitmap
    ) {
        WidgetBackgroundRenderer.renderInstanceBackground(
            themeColor = config.themeColor,
            cornerRadiusDp = config.cornerRadiusDp,
            widthDp = 320,
            heightDp = previewHeightDp,
            coverBitmap = playbackState.coverArtBitmap,
            coverVersion = playbackState.coverVersion,
            bgDimOpacity = config.bgDimOpacity
        ).asImageBitmap()
    }
    val isLight = config.themeColor == WidgetInstanceThemeColor.LIGHT
    val primaryTextColor = if (isLight) Color(0xFF18181B) else Color(0xFFFFF8F2)
    val subTextColor = if (isLight) Color(0xFF5A5D6A) else Color.White.copy(alpha = 0.72f)
    val previewAlign = when (config.textAlign) {
        WidgetTextAlign.LEFT -> TextAlign.Start
        WidgetTextAlign.CENTER -> TextAlign.Center
        WidgetTextAlign.RIGHT -> TextAlign.End
    }
    val previewColAlign = when (config.textAlign) {
        WidgetTextAlign.LEFT -> Alignment.Start
        WidgetTextAlign.CENTER -> Alignment.CenterHorizontally
        WidgetTextAlign.RIGHT -> Alignment.End
    }

    val title = playbackState.displayTitle.trim().ifBlank { "詞韻同步歌詞" }
    val artist = playbackState.displayArtist.trim()
    val headerText = if (artist.isNotBlank() && artist != "選擇歌曲或連結播放器") "$title - $artist" else title
    val subLineText = when (config.secondLineMode) {
        WidgetSecondLineMode.NONE -> null
        WidgetSecondLineMode.TRANSLATION -> if (config.showTranslation) {
            playbackState.displayCurrentTranslation?.takeIf { it.isNotBlank() }
        } else null
        WidgetSecondLineMode.NEXT_LINE -> if (config.showTranslation && !playbackState.displayCurrentTranslation.isNullOrBlank()) {
            playbackState.displayCurrentTranslation
        } else {
            playbackState.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
    ) {
        // Top Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("widget_config_cancel")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "取消", tint = Color.White)
            }
            Text(
                text = "詞韻 · ${widgetKind.label}獨立設定",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
            Spacer(modifier = Modifier.size(48.dp))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Live WYSIWYG Preview reflecting ALL 14 settings
            item {
                val radius = config.cornerRadiusDp.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(previewHeightDp.dp)
                        .clip(RoundedCornerShape(radius))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(radius))
                        .testTag("widget_config_preview")
                ) {
                    Image(
                        bitmap = previewBgBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    val artworkComposable: @Composable () -> Unit = {
                        val artDp = when (widgetKind) {
                            WidgetKind.PURE_LYRICS -> (config.vinylSizeDp * 0.42f).coerceIn(32f, 52f).dp
                            WidgetKind.PLAYBACK_STATUS -> minOf(78f, config.vinylSizeDp).dp
                            WidgetKind.LARGE_STAGE -> (config.vinylSizeDp * 0.52f).coerceIn(40f, 64f).dp
                            WidgetKind.VINYL_LYRICS -> minOf(102f, config.vinylSizeDp).dp
                        }
                        if (config.coverStyle == WidgetInstanceCoverStyle.VINYL) {
                            SpinningVinylDiscPreview(
                                coverBitmap = coverBitmap,
                                isPlaying = playbackState.isPlaying,
                                size = artDp
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(artDp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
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
                                        tint = primaryTextColor,
                                        modifier = Modifier.size(artDp * 0.42f)
                                    )
                                }
                            }
                        }
                    }

                    when (widgetKind) {
                        WidgetKind.PLAYBACK_STATUS -> {
                            Column(
                                verticalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (config.artworkPosition == WidgetArtworkPosition.LEFT) {
                                        artworkComposable()
                                    }
                                    Column(
                                        horizontalAlignment = previewColAlign,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (config.showTitle) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = primaryTextColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                            if (config.showRefreshButton) {
                                                Icon(Icons.Filled.Refresh, null, tint = subTextColor, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        if (config.showTitle) {
                                            Text(
                                                text = artist.ifBlank { "詞韻" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = subTextColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (config.showLyrics) {
                                            Text(
                                                text = playbackState.displayCurrentLine.ifBlank { "開啟播放器即時同步歌詞" },
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = config.fontSizeSp.coerceIn(12f, 18f).sp
                                                ),
                                                color = primaryTextColor.copy(alpha = 0.90f),
                                                textAlign = previewAlign,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    if (config.artworkPosition == WidgetArtworkPosition.RIGHT) {
                                        artworkComposable()
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { playbackState.progressFraction.coerceIn(0.05f, 1f) },
                                    color = primaryTextColor,
                                    trackColor = primaryTextColor.copy(alpha = 0.22f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                                if (config.showPlaybackControls) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Filled.SkipPrevious, null, tint = primaryTextColor, modifier = Modifier.size(20.dp))
                                        Icon(
                                            if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            null, tint = primaryTextColor, modifier = Modifier.size(24.dp)
                                        )
                                        Icon(Icons.Filled.SkipNext, null, tint = primaryTextColor, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        WidgetKind.LARGE_STAGE -> {
                            Column(
                                verticalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                            ) {
                                Column(
                                    horizontalAlignment = previewColAlign,
                                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    if (config.showLyrics) {
                                        playbackState.displayPreviousLine?.takeIf { it.isNotBlank() && it != "♪" }?.let {
                                            Text(
                                                text = it,
                                                color = subTextColor.copy(alpha = 0.6f),
                                                fontSize = 13.sp,
                                                textAlign = previewAlign,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        Text(
                                            text = playbackState.displayCurrentLine.ifBlank { "多行大版面歌詞預覽" },
                                            color = primaryTextColor,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = (config.fontSizeSp + 2f).coerceIn(16f, 25f).sp,
                                            textAlign = previewAlign,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        if (!subLineText.isNullOrBlank()) {
                                            Text(
                                                text = subLineText,
                                                color = subTextColor,
                                                fontSize = 13.sp,
                                                textAlign = previewAlign,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (config.artworkPosition == WidgetArtworkPosition.LEFT) {
                                        artworkComposable()
                                    }
                                    if (config.showTitle) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(title, color = primaryTextColor, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(artist.ifBlank { "詞韻" }, color = subTextColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    if (config.showPlaybackControls) {
                                        Icon(Icons.Filled.SkipPrevious, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                                        Icon(if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = primaryTextColor, modifier = Modifier.size(22.dp))
                                        Icon(Icons.Filled.SkipNext, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                                    }
                                    if (config.showRefreshButton) {
                                        Icon(Icons.Filled.Refresh, null, tint = subTextColor, modifier = Modifier.size(18.dp))
                                    }
                                    if (config.artworkPosition == WidgetArtworkPosition.RIGHT) {
                                        artworkComposable()
                                    }
                                }
                            }
                        }

                        else -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                            ) {
                                if (config.artworkPosition == WidgetArtworkPosition.LEFT) {
                                    artworkComposable()
                                }
                                Column(
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = previewColAlign,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                ) {
                                    if (widgetKind != WidgetKind.PURE_LYRICS && (config.showTitle || config.showRefreshButton)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (config.showTitle) {
                                                Text(
                                                    text = headerText,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = subTextColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                            if (config.showRefreshButton) {
                                                Icon(Icons.Filled.Refresh, null, tint = subTextColor, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    if (config.showLyrics) {
                                        Column(
                                            horizontalAlignment = previewColAlign,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = playbackState.displayCurrentLine.ifBlank { "逐字歌詞即時隨節奏亮起" },
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = config.fontSizeSp.coerceIn(13f, 22f).sp
                                                ),
                                                color = primaryTextColor,
                                                textAlign = previewAlign,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (!subLineText.isNullOrBlank()) {
                                                Text(
                                                    text = subLineText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = subTextColor,
                                                    textAlign = previewAlign,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                    if (config.showPlaybackControls) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(Icons.Filled.SkipPrevious, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                                            Icon(
                                                if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                null, tint = primaryTextColor, modifier = Modifier.size(20.dp)
                                            )
                                            Icon(Icons.Filled.SkipNext, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (config.artworkPosition == WidgetArtworkPosition.RIGHT) {
                                    artworkComposable()
                                }
                            }
                        }
                    }
                }
            }

            // Group 1: Display Toggles + Second Line Mode (4 options)
            item {
                ConfigCard {
                    ConfigToggleRow(
                        title = "顯示歌詞",
                        subtitle = "在小工具中顯示目前同步歌詞",
                        checked = config.showLyrics,
                        testTag = "widget_cfg_show_lyrics",
                        onCheckedChange = { config = config.copy(showLyrics = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigToggleRow(
                        title = "顯示歌名",
                        subtitle = "關閉後只保留歌詞與封面／黑膠",
                        checked = config.showTitle,
                        testTag = "widget_cfg_show_title",
                        onCheckedChange = { config = config.copy(showTitle = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigToggleRow(
                        title = "顯示翻譯",
                        subtitle = "有中文翻譯時顯示在主歌詞下方",
                        checked = config.showTranslation,
                        testTag = "widget_cfg_show_translation",
                        onCheckedChange = { config = config.copy(showTranslation = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigToggleRow(
                        title = "顯示播放控制",
                        subtitle = "顯示上一首／播放暫停／下一首（4×1 預設隱藏以加大歌詞面積）",
                        checked = config.showPlaybackControls,
                        testTag = "widget_cfg_show_controls",
                        onCheckedChange = { config = config.copy(showPlaybackControls = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigToggleRow(
                        title = "顯示刷新按鈕",
                        subtitle = "在右上角保留一鍵重新同步歌詞按鈕",
                        checked = config.showRefreshButton,
                        testTag = "widget_cfg_show_refresh",
                        onCheckedChange = { config = config.copy(showRefreshButton = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSegmentedRow(
                        title = "第二行顯示",
                        options = WidgetSecondLineMode.entries,
                        selected = config.secondLineMode,
                        labelOf = { it.label },
                        tagPrefix = "widget_cfg_second",
                        onSelect = { config = config.copy(secondLineMode = it) }
                    )
                }
            }

            // Group 2: Theme Color, Cover Style, Artwork Position, Text Align (4 options)
            item {
                ConfigCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(
                            text = "背景主題色",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WidgetInstanceThemeColor.entries.forEach { theme ->
                                val selected = config.themeColor == theme
                                val swatchBrush = when (theme) {
                                    WidgetInstanceThemeColor.COVER -> Brush.linearGradient(
                                        listOf(Color(0xFF5D3FD3), Color(0xFFE12D63), Color(0xFFFF9F43))
                                    )
                                    WidgetInstanceThemeColor.DARK -> Brush.linearGradient(
                                        listOf(Color(0xFF181A24), Color(0xFF2B2E3D))
                                    )
                                    WidgetInstanceThemeColor.PINK_YELLOW -> Brush.linearGradient(
                                        listOf(Color(0xFFFF6B9D), Color(0xFFFFB86C), Color(0xFFFFE066))
                                    )
                                    WidgetInstanceThemeColor.LIGHT -> Brush.linearGradient(
                                        listOf(Color(0xFFFCF9F4), Color(0xFFEAE2D3))
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { config = config.copy(themeColor = theme) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("widget_cfg_theme_${theme.name.lowercase()}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(swatchBrush)
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = if (theme == WidgetInstanceThemeColor.LIGHT) Color(0xFF18181B) else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else Color(0xFF8E8E93)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSegmentedRow(
                        title = "封面樣式",
                        options = WidgetInstanceCoverStyle.entries,
                        selected = config.coverStyle,
                        labelOf = { it.label },
                        tagPrefix = "widget_cfg_style",
                        onSelect = { config = config.copy(coverStyle = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSegmentedRow(
                        title = "黑膠／封面位置",
                        options = WidgetArtworkPosition.entries,
                        selected = config.artworkPosition,
                        labelOf = { it.label },
                        tagPrefix = "widget_cfg_art_pos",
                        onSelect = { config = config.copy(artworkPosition = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSegmentedRow(
                        title = "文字對齊",
                        options = WidgetTextAlign.entries,
                        selected = config.textAlign,
                        labelOf = { it.label },
                        tagPrefix = "widget_cfg_align",
                        onSelect = { config = config.copy(textAlign = it) }
                    )
                }
            }

            // Group 3: Fine-grained numeric sliders (4 options)
            item {
                ConfigCard {
                    ConfigSliderRow(
                        label = "字體大小",
                        valueText = "${config.fontSizeSp.roundToInt()} sp",
                        value = config.fontSizeSp,
                        valueRange = 13f..26f,
                        testTag = "widget_cfg_font_slider",
                        onValueChange = { config = config.copy(fontSizeSp = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSliderRow(
                        label = "黑膠／封面大小",
                        valueText = "${config.vinylSizeDp.roundToInt()} dp",
                        value = config.vinylSizeDp,
                        valueRange = 64f..126f,
                        testTag = "widget_cfg_vinyl_slider",
                        onValueChange = { config = config.copy(vinylSizeDp = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSliderRow(
                        label = "背景暗度",
                        valueText = "${(config.bgDimOpacity * 100f).roundToInt()}%",
                        value = config.bgDimOpacity,
                        valueRange = 0f..0.72f,
                        testTag = "widget_cfg_dim_slider",
                        onValueChange = { config = config.copy(bgDimOpacity = it) }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    ConfigSliderRow(
                        label = "圓角弧度",
                        valueText = "${config.cornerRadiusDp.roundToInt()} dp",
                        value = config.cornerRadiusDp,
                        valueRange = 4f..34f,
                        testTag = "widget_cfg_radius_slider",
                        onValueChange = { config = config.copy(cornerRadiusDp = it) }
                    )
                }
            }

            // Usage Instructions Card (使用說明)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("widget_cfg_usage_guide")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "使用說明",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "• 此 14 項設定僅套用於目前這個桌面小工具，與桌面上其他小工具完全獨立、互不影響。\n• 「黑膠／封面大小」共用同一個滑桿，切換黑膠／圖片模式大小一致。\n• 拖曳小工具邊框可自動切換 2×1、4×1、2×2、4×2 與 4×4 大版面多行歌詞。\n• 隨時長按桌面小工具點「設定小工具」即可重新客製，小工具畫面不放置齒輪按鈕。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA1A1AA),
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }

        // Save Action Button (strictly single-instance)
        Button(
            onClick = { onSave(config) },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF0A84FF),
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .height(52.dp)
                .testTag("widget_config_save")
        ) {
            Text(
                text = "套用至此小工具",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun ConfigCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF1C1C1E),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            content()
        }
    }
}

@Composable
private fun ConfigToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8E8E93)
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
private fun <T> ConfigSegmentedRow(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            options.forEachIndexed { idx, opt ->
                val isSelected = opt == selected
                Surface(
                    onClick = { onSelect(opt) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) Color(0xFF0A84FF).copy(alpha = 0.24f) else Color(0xFF2C2C2E),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.10f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${tagPrefix}_$idx")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = labelOf(opt),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) Color(0xFF64B5FF) else Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFF64B5FF)
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
