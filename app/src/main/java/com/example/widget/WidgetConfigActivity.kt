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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.LyricFlowApp
import com.example.engine.LyricsPlaybackState
import com.example.ui.screens.SpinningVinylDiscPreview
import com.example.ui.theme.LyricFlowTheme

/**
 * Per-instance Home Screen Widget configuration Activity.
 * Launched automatically when adding a new widget OR when tapping the settings gear icon on an existing widget.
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

        val providerInfo = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val defaultCoverStyle = when (providerInfo?.provider?.className) {
            PlaybackControlWidgetProvider::class.java.name -> WidgetInstanceCoverStyle.IMAGE
            else -> WidgetInstanceCoverStyle.VINYL
        }
        val initialConfig = WidgetInstanceConfigStore.get(this, appWidgetId, defaultCoverStyle)
        val app = application as? LyricFlowApp

        setContent {
            LyricFlowTheme {
                val state by (app?.lyricsEngine?.state
                    ?: kotlinx.coroutines.flow.MutableStateFlow(LyricsPlaybackState()))
                    .collectAsStateWithLifecycle()

                WidgetConfigScreen(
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
    initialConfig: WidgetInstanceConfig,
    playbackState: LyricsPlaybackState,
    onCancel: () -> Unit,
    onSave: (WidgetInstanceConfig) -> Unit
) {
    var config by remember { mutableStateOf(initialConfig) }
    val coverBitmap = remember(playbackState.coverVersion, playbackState.coverArtBitmap) {
        playbackState.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val previewBgBitmap = remember(config.themeColor, playbackState.coverVersion, playbackState.coverArtBitmap) {
        WidgetBackgroundRenderer.renderInstanceBackground(
            themeColor = config.themeColor,
            cornerRadiusDp = 24f,
            widthDp = 320,
            heightDp = 152,
            coverBitmap = playbackState.coverArtBitmap,
            coverVersion = playbackState.coverVersion
        ).asImageBitmap()
    }
    val isLight = config.themeColor == WidgetInstanceThemeColor.LIGHT
    val primaryTextColor = if (isLight) Color(0xFF18181B) else Color(0xFFFFF8F2)
    val subTextColor = if (isLight) Color(0xFF5A5D6A) else Color.White.copy(alpha = 0.72f)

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
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "取消",
                    tint = Color.White
                )
            }
            Text(
                text = "小工具獨立設定",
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Live WYSIWYG Preview Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                        .testTag("widget_config_preview")
                ) {
                    Image(
                        bitmap = previewBgBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playbackState.displayTitle.ifBlank { "詞韻同步歌詞" },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = playbackState.displayArtist.ifBlank { "即時音樂同步" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = subTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (config.showRefreshButton) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = subTextColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (config.showLyrics) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = playbackState.displayCurrentLine.ifBlank { "逐字歌詞即時隨節奏亮起" },
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp
                                        ),
                                        color = primaryTextColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subLine = if (config.showTranslation) {
                                        playbackState.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                                            ?: playbackState.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                                    } else {
                                        playbackState.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                                    }
                                    if (!subLine.isNullOrBlank()) {
                                        Text(
                                            text = subLine,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = subTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Filled.SkipPrevious, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = primaryTextColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Icon(Icons.Filled.SkipNext, null, tint = primaryTextColor, modifier = Modifier.size(18.dp))
                            }
                        }

                        if (config.coverStyle == WidgetInstanceCoverStyle.VINYL) {
                            SpinningVinylDiscPreview(
                                coverBitmap = coverBitmap,
                                isPlaying = playbackState.isPlaying,
                                size = 94.dp
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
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
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Display Toggles Group
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ConfigToggleRow(
                            title = "顯示歌詞",
                            subtitle = "在小工具中顯示目前同步歌詞與下一行",
                            checked = config.showLyrics,
                            testTag = "widget_cfg_show_lyrics",
                            onCheckedChange = { config = config.copy(showLyrics = it) }
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        ConfigToggleRow(
                            title = "顯示翻譯",
                            subtitle = "有中文翻譯時自動顯示在主歌詞下方",
                            checked = config.showTranslation,
                            testTag = "widget_cfg_show_translation",
                            onCheckedChange = { config = config.copy(showTranslation = it) }
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        ConfigToggleRow(
                            title = "顯示刷新按鈕",
                            subtitle = "在右上角保留一鍵重新同步歌詞按鈕",
                            checked = config.showRefreshButton,
                            testTag = "widget_cfg_show_refresh",
                            onCheckedChange = { config = config.copy(showRefreshButton = it) }
                        )
                    }
                }
            }

            // Theme Color Selector
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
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
                                            .size(40.dp)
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
                }
            }

            // Cover Style Selector (Vinyl vs Square Image)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "封面樣式",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WidgetInstanceCoverStyle.entries.forEach { styleOption ->
                                val selected = config.coverStyle == styleOption
                                Surface(
                                    onClick = { config = config.copy(coverStyle = styleOption) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) Color(0xFF0A84FF).copy(alpha = 0.22f) else Color(0xFF2C2C2E),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.10f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("widget_cfg_style_${styleOption.name.lowercase()}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 13.dp)
                                    ) {
                                        Text(
                                            text = styleOption.label,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) Color(0xFF64B5FF) else Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Save Action Button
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
            .padding(vertical = 10.dp)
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
