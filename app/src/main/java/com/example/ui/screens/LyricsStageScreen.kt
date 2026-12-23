package com.example.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricAlignment
import com.example.data.model.LyricFontPreset
import com.example.data.model.LyricLine
import com.example.data.model.LyricSourceConfig
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.SourceFetchLog
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.SyncSource
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.isRedundantTranslation
import com.example.engine.LyricsPlaybackState
import com.example.ui.SystemSurfaceStatus
import com.example.ui.components.InstrumentalMusicNote
import com.example.ui.components.StageSettingsSheet
import com.example.ui.components.SyllableGlowText
import com.example.ui.components.formatMillis
import com.example.ui.components.liquidGlassCard
import com.example.ui.theme.rememberLyricFontFamily
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsStageScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    isAudioPulseListening: Boolean,
    surfaceStatus: SystemSurfaceStatus,
    hasLiveMicSignal: Boolean = false,
    captureStatusText: String = "",
    outputDeviceLabel: String = "",
    activeRhythmSourceLabel: String = "",
    onRhythmSourceModeChange: (com.example.data.model.RhythmSourceMode) -> Unit = {},
    fetchLogs: List<SourceFetchLog> = emptyList(),
    matchedSourceCandidates: List<com.example.data.remote.MatchedSourceCandidate> = emptyList(),
    isProbingAllSources: Boolean = false,
    onProbeAllSources: () -> Unit = {},
    onSelectMatchedSource: (com.example.data.remote.MatchedSourceCandidate) -> Unit = {},
    libraryTracks: List<com.example.data.local.CachedLyricEntity> = emptyList(),
    onSelectCachedTrack: (com.example.data.local.CachedLyricEntity) -> Unit = {},
    onDeleteCachedTrack: (Long) -> Unit = {},
    onDeleteCachedTracks: (List<Long>) -> Unit = {},
    onSaveCustomLrc: (id: Long, title: String, artist: String, rawLrc: String) -> Unit = { _, _, _, _ -> },
    isVisualizerActive: Boolean = false,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onJumpToLine: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onCycleChineseMode: () -> Unit,
    onChineseModeChange: (ChineseConversionMode) -> Unit = {},
    onTranslateLyrics: (TranslationLanguage) -> Unit,
    onClearTranslation: () -> Unit,
    onToggleAudioPulse: () -> Unit,
    onAudioPulseIntensityChange: (Float) -> Unit = {},
    onFlowStrengthChange: (Float) -> Unit = {},
    onStageAnchorChange: (Float) -> Unit = {},
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit = {},
    onTranslationTargetLangChange: (TranslationLanguage) -> Unit = {},
    onShowTranslationChange: (Boolean) -> Unit = {},
    onPlaybackSourceModeChange: (PlaybackSourceMode) -> Unit = {},
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit = {},
    onPreferWordByWordChange: (Boolean) -> Unit = {},
    onWordByWordDisplayChange: (Boolean) -> Unit = {},
    onStageFontSizeChange: (Float) -> Unit = {},
    onStageTextAlignChange: (StageTextAlignMode) -> Unit = {},
    onStageLineSpacingChange: (StageLineSpacing) -> Unit = {},
    onStageBgDimOpacityChange: (Float) -> Unit = {},
    onStageBackgroundStyleChange: (com.example.data.model.StageBackgroundStyle) -> Unit = {},
    onStageShowPronunciationChange: (Boolean) -> Unit = {},
    onRefreshPlaybackAndLyrics: () -> Unit = {},
    onForceRefetch: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearAutoCacheOnly: () -> Unit = onClearCache,
    onRequestMediaAudioCapture: () -> Unit = {},
    onStopMediaAudioCapture: () -> Unit = {},
    onPinWidget: () -> Unit,
    onToggleLiveNotification: () -> Unit,
    onEnterPip: () -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenLibrary: (() -> Unit)? = null,
    onOpenSurfaces: (() -> Unit)? = null,
    onAdjustGlobalLyricDelayMs: (Long) -> Unit = {},
    onFuzzyMatchChange: (Boolean) -> Unit = {},
    onLiveActivityAutoStartChange: (Boolean) -> Unit = {},
    onDefaultFullscreenStageChange: (Boolean) -> Unit = {},
    onIslandWidthModeChange: (com.example.data.model.IslandWidthMode) -> Unit = {},
    onIslandFontSizeModeChange: (com.example.data.model.IslandFontSizeMode) -> Unit = {},
    onIslandUseCoverColorChange: (Boolean) -> Unit = {},
    onIslandShowTranslationChange: (Boolean) -> Unit = {},
    onShowRefreshButtonOnStageChange: (Boolean) -> Unit = {},
    onAutoCloseModeChange: (com.example.data.model.AutoCloseDurationMode) -> Unit = {},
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
    onDragProgressChanged: (Float) -> Unit = {},
    backdrop: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val lines = state.document?.lines.orEmpty()
    var showTranslateMenu by remember { mutableStateOf(false) }
    var showSourceSwitcherSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    val anchorFraction = state.preferences.stageAnchorFraction.coerceIn(0.0f, 0.70f)
    val dragOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    // Smooth ~500ms eased scroll positioning the active line at the configurable 0%–70% viewport anchor
    // (default 4% = 1st line of viewport)
    LaunchedEffect(state.currentLineIndex, state.document?.id, anchorFraction) {
        val target = state.currentLineIndex
        if (target !in lines.indices) return@LaunchedEffect
        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val desiredTopOffset = (viewportHeight * anchorFraction).toInt().coerceAtLeast(0)
        val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (visibleItem != null && viewportHeight > 0) {
            val deltaPx = (visibleItem.offset - desiredTopOffset).toFloat()
            if (abs(deltaPx) > 4f) {
                listState.animateScrollBy(
                    value = deltaPx,
                    animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing)
                )
            }
        } else {
            listState.animateScrollToItem(
                index = target,
                scrollOffset = -desiredTopOffset
            )
        }
    }

    val coverImageBitmap = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val prefs = state.preferences
    // Pure-white lyric palette with crisp readability over frosted-matte backgrounds
    val pureWhiteSung = Color.White
    val pureWhiteUnsung = Color.White.copy(alpha = 0.42f)
    val lyricSoftShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.20f),
            offset = Offset(0f, 1.5f),
            blurRadius = 8f
        )
    }
    val density = LocalDensity.current
    val stageFontSize = prefs.stageFontSizeSp.coerceIn(18f, 32f)
    val inactiveFontSize = (stageFontSize * 0.96f).coerceIn(17f, 30f)
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(400, 900))
    }
    val lyricLetterSpacing = prefs.stageLetterSpacingEm.em
    val lyricLineMult = prefs.stageLineHeightMultiplier.coerceIn(1.05f, 1.65f)

    val dragDismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragProgress = (dragOffsetY.value / (dragDismissThresholdPx * 1.8f)).coerceIn(0f, 1f)
    val dragCornerDp = (dragProgress * 32f).dp
    val dragScale = 1f - dragProgress * 0.06f

    LaunchedEffect(dragProgress) {
        onDragProgressChanged(dragProgress)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
                scaleX = dragScale
                scaleY = dragScale
                shape = RoundedCornerShape(dragCornerDp)
                clip = dragOffsetY.value > 1f
            },
        contentAlignment = Alignment.TopCenter
    ) {
        backdrop?.invoke()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp)
        ) {
            // Top Drag Handle + Swipe-down-to-dismiss header zone (does NOT conflict with lyric scrolling)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(onBack) {
                        if (onBack == null) return@pointerInput
                        detectVerticalDragGestures(
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (dragOffsetY.value >= dragDismissThresholdPx) {
                                        onBack()
                                        dragOffsetY.snapTo(0f)
                                    } else {
                                        dragOffsetY.animateTo(0f, spring(stiffness = 380f))
                                    }
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    dragOffsetY.animateTo(0f, spring(stiffness = 380f))
                                }
                            },
                            onVerticalDrag = { _, dragAmount ->
                                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                coroutineScope.launch { dragOffsetY.snapTo(next) }
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 8.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.42f))
                )

            // 1. Minimalist Top Track Info Bar: small cover + title/artist + offset pill + optional refresh + settings
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier.size(54.dp)
                            ) {
                                Crossfade(
                                    targetState = coverImageBitmap,
                                    animationSpec = tween(durationMillis = 800),
                                    label = "stage_cover_crossfade"
                                ) { bmp ->
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = state.displayTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.GraphicEq,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                com.example.ui.components.EdgeFadingMarqueeText(
                                    text = state.displayTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    endHoldMs = 5_000L,
                                    seamlessLoop = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = state.displayArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Top-right optional Refresh + Settings (time offset moved exclusively to Settings)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (prefs.showRefreshButtonOnStage) {
                                IconButton(
                                    onClick = onRefreshPlaybackAndLyrics,
                                    enabled = !state.isFetchingLyrics,
                                    modifier = Modifier.testTag("stage_refresh_button")
                                ) {
                                    if (state.isFetchingLyrics) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = "重新整理播放與逐字歌詞",
                                            tint = Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("stage_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = "開啟設定",
                                    tint = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                if (!state.statusNotice.isNullOrBlank()) {
                    Text(
                        text = state.statusNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFE4C4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Floating Status Tag Pills Row BELOW the info card
            val lyricsSourceRaw = state.document?.sourceLabel?.trim().orEmpty()
            val isBiniSource = lyricsSourceRaw.contains("BiniLyrics", ignoreCase = true)
            val isLrcRedSource = lyricsSourceRaw.contains("lrc.red", ignoreCase = true)
            val isAmllSource = lyricsSourceRaw.contains("AMLL", ignoreCase = true)
            val sourceLinkUrl = when {
                isLrcRedSource || isBiniSource -> "https://lrc.red"
                isAmllSource -> "https://amll.dev"
                else -> null
            }
            val uriHandler = LocalUriHandler.current
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                val sourceText = when (state.syncSource) {
                    SyncSource.SPOTIFY_API -> "Spotify API"
                    SyncSource.SYSTEM_MEDIA -> "系統 · ${state.systemMediaApp ?: "音樂"}"
                    SyncSource.BUILT_IN -> "內建同步"
                }
                StatusTagPill(
                    text = sourceText,
                    dotColor = if (state.isPlaying) Color(0xFF34D399) else Color.White.copy(alpha = 0.6f)
                )
                // Status pill displaying actual source + timing_type (e.g. "BiniLyrics・逐字")
                val isTrueWordTiming = state.document?.hasWordTiming == true
                val timingLabel = if (isTrueWordTiming) "逐字" else "逐行"
                val providerOnly = lyricsSourceRaw
                    .substringBefore("・")
                    .substringBefore(" ·")
                    .trim()
                val isWordOnlyMissPill = lines.isEmpty() && (
                    state.document?.formatLabel == "未找到逐字歌詞" ||
                        (!state.isFetchingLyrics && prefs.preferWordByWordLyrics && !prefs.lineSourcesEnabled && state.document?.formatLabel != "搜尋中")
                    )
                val displaySourceWithTiming = when {
                    isWordOnlyMissPill -> "未找到逐字歌詞"
                    lines.isEmpty() && state.isFetchingLyrics -> "搜尋中"
                    lines.isEmpty() -> "未找到歌詞"
                    providerOnly.isNotEmpty() -> "$providerOnly・$timingLabel"
                    else -> "${state.document?.formatLabel ?: "LRC"}・$timingLabel"
                }
                val dotColor = when {
                    lines.isEmpty() -> Color(0xFFFF9800)
                    isTrueWordTiming -> Color(0xFF34D399)
                    else -> Color(0xFFFF9800)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isBiniSource || isLrcRedSource) Color(0xFF1F2937).copy(alpha = 0.56f) else Color.Black.copy(alpha = 0.34f),
                    border = BorderStroke(
                        1.dp,
                        if (isTrueWordTiming && lines.isNotEmpty()) Color(0xFF34D399).copy(alpha = 0.50f)
                        else if (isLrcRedSource) Color(0xFFFCA5A5).copy(alpha = 0.45f)
                        else Color.White.copy(alpha = 0.18f)
                    ),
                    modifier = Modifier
                        .then(
                            if (sourceLinkUrl != null) {
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { runCatching { uriHandler.openUri(sourceLinkUrl) } }
                            } else {
                                Modifier
                            }
                        )
                        .testTag("stage_lyrics_source_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = displaySourceWithTiming,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1
                        )
                        if (sourceLinkUrl != null) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = "開啟詞源網站",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
                StatusTagPill(
                    text = if (state.isFetchingLyrics) "搜尋中" else if (state.isPlaying) "同步中" else "已暫停",
                    dotColor = when {
                        state.isFetchingLyrics -> Color(0xFFFF9800)
                        state.isPlaying -> Color(0xFF34D399)
                        else -> Color.White.copy(alpha = 0.5f)
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Scrollable Synchronized Lyrics Canvas floating directly over flowing background
            // (0% default dim — only applies user-configured dimming when > 0%)
            val stageDimAlpha = prefs.stageBgDimOpacity.coerceIn(0f, 0.60f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(
                        if (stageDimAlpha > 0.005f) {
                            Modifier.background(Color.Black.copy(alpha = stageDimAlpha))
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (lines.isEmpty()) {
                    val isWordOnlyMiss = state.document?.formatLabel == "未找到逐字歌詞" ||
                        (!state.isFetchingLyrics && prefs.preferWordByWordLyrics && !prefs.lineSourcesEnabled && state.document?.formatLabel != "搜尋中")
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = pureWhiteUnsung,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = when {
                                state.isFetchingLyrics -> "正在搜尋逐字歌詞…"
                                isWordOnlyMiss -> "未找到逐字歌詞"
                                else -> "目前沒有已載入的同步歌詞"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                shadow = lyricSoftShadow
                            ),
                            color = pureWhiteSung
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                state.isFetchingLyrics -> "優先查詢 BiniLyrics・lrc.red・網易雲 YRC"
                                isWordOnlyMiss -> "逐行詞源已關閉；可開啟 LRCLIB 作為備援或至「搜尋曲庫」手動選擇"
                                else -> "請前往「搜尋曲庫」搜尋多來源歌詞或匯入 .lrc 檔案"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = pureWhiteUnsung,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 42.dp),
                        verticalArrangement = Arrangement.spacedBy(prefs.stageLineSpacing.spacingDp.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val fadePx = 42.dp.toPx().coerceAtMost(size.height * 0.22f)
                                if (fadePx > 1f) {
                                    // Top soft edge fade
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.White),
                                            startY = 0f,
                                            endY = fadePx
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(size.width, fadePx),
                                        blendMode = BlendMode.DstIn
                                    )
                                    // Bottom soft edge fade
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.White, Color.Transparent),
                                            startY = size.height - fadePx,
                                            endY = size.height
                                        ),
                                        topLeft = Offset(0f, size.height - fadePx),
                                        size = Size(size.width, fadePx),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                            .testTag("lyrics_scroll_list")
                    ) {
                        itemsIndexed(lines, key = { idx, line -> "${idx}_${line.startMs}_${line.isInstrumental}" }) { index, line ->
                            val isActive = index == state.currentLineIndex
                            val distance = if (state.currentLineIndex >= 0) abs(index - state.currentLineIndex) else 1

                            val effectiveAlign = when (prefs.stageTextAlign) {
                                StageTextAlignMode.AUTO_DUET -> if (line.alignment == LyricAlignment.RIGHT) LyricAlignment.RIGHT else LyricAlignment.LEFT
                                StageTextAlignMode.LEFT -> LyricAlignment.LEFT
                                StageTextAlignMode.CENTER -> LyricAlignment.UNSPECIFIED
                                StageTextAlignMode.RIGHT -> LyricAlignment.RIGHT
                            }
                            val horizontalAlign = when (effectiveAlign) {
                                LyricAlignment.RIGHT -> Alignment.End
                                LyricAlignment.UNSPECIFIED -> Alignment.CenterHorizontally
                                LyricAlignment.LEFT -> Alignment.Start
                            }
                            val textAlignMode = when (effectiveAlign) {
                                LyricAlignment.RIGHT -> TextAlign.End
                                LyricAlignment.UNSPECIFIED -> TextAlign.Center
                                LyricAlignment.LEFT -> TextAlign.Start
                            }
                            val scaleOriginX = when (effectiveAlign) {
                                LyricAlignment.RIGHT -> 1f
                                LyricAlignment.UNSPECIFIED -> 0.5f
                                LyricAlignment.LEFT -> 0f
                            }

                            // Minimal gentle scale difference so the active line never jumps abruptly
                            val lineScale by animateFloatAsState(
                                targetValue = if (isActive && !line.isInfoLine) 1.0f else 0.97f,
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
                                label = "lyric_line_scale"
                            )
                            // Distance-based progressive fade & depth blur (closer lines clear, farther lines progressively softer & blurrier)
                            val targetInactiveAlpha = when {
                                isActive -> 1f
                                distance == 1 -> 0.48f
                                distance == 2 -> 0.32f
                                distance == 3 -> 0.20f
                                else -> 0.12f
                            }
                            val animatedInactiveAlpha by animateFloatAsState(
                                targetValue = targetInactiveAlpha,
                                animationSpec = tween(durationMillis = 320),
                                label = "lyric_inactive_alpha"
                            )
                            val inactiveWhiteColor = Color.White.copy(alpha = animatedInactiveAlpha)

                            val targetBlurDp by animateDpAsState(
                                targetValue = when {
                                    isActive || line.isInfoLine -> 0.dp
                                    distance == 1 -> 1.2.dp
                                    distance == 2 -> 2.2.dp
                                    distance == 3 -> 3.2.dp
                                    else -> 4.2.dp
                                },
                                animationSpec = tween(durationMillis = 320),
                                label = "lyric_depth_blur"
                            )

                            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetBlurDp > 0.05.dp) {
                                Modifier.blur(targetBlurDp)
                            } else {
                                Modifier
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(scaleOriginX, 0.5f)
                                    }
                                    .then(blurMod)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onJumpToLine(index) }
                                    .testTag("lyric_line_$index")
                            ) {
                                Column(
                                    horizontalAlignment = horizontalAlign,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = if (line.isInfoLine) 6.dp else 10.dp)
                                ) {
                                    val isBetterLyricsSource = lyricsSourceRaw.contains("BetterLyrics", ignoreCase = true)
                                    val allowPronunciation = prefs.stageShowPronunciation && !isBetterLyricsSource
                                    if (allowPronunciation && !line.isInstrumental && !line.isInfoLine && !line.pronunciation.isNullOrBlank()) {
                                        Text(
                                            text = line.pronunciation,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = 12.sp,
                                                fontWeight = lyricFontWeight,
                                                letterSpacing = lyricLetterSpacing,
                                                shadow = lyricSoftShadow
                                            ),
                                            color = if (isActive) pureWhiteSung.copy(alpha = 0.72f) else inactiveWhiteColor,
                                            textAlign = textAlignMode
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                    }

                                    if (line.isInstrumental) {
                                        if (isActive) {
                                            InstrumentalMusicNote(
                                                isPlaying = state.isPlaying,
                                                tint = pureWhiteSung,
                                                iconSize = 30.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.MusicNote,
                                                contentDescription = "音樂前奏或間奏",
                                                tint = inactiveWhiteColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    } else if (line.isInfoLine) {
                                        Text(
                                            text = ChineseConverter.convert(line.text, prefs.chineseMode),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = 13.sp,
                                                lineHeight = (13f * lyricLineMult).sp,
                                                fontWeight = lyricFontWeight,
                                                letterSpacing = lyricLetterSpacing,
                                                shadow = lyricSoftShadow
                                            ),
                                            color = if (isActive) pureWhiteUnsung else inactiveWhiteColor,
                                            textAlign = textAlignMode
                                        )
                                    } else if (isActive) {
                                        SyllableGlowText(
                                            line = line,
                                            effectivePositionMs = state.effectivePositionMs,
                                            chineseMode = prefs.chineseMode,
                                            activeColor = pureWhiteSung,
                                            upcomingColor = pureWhiteUnsung,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = stageFontSize.sp,
                                                lineHeight = (stageFontSize * lyricLineMult).sp,
                                                fontWeight = lyricFontWeight,
                                                letterSpacing = lyricLetterSpacing,
                                                shadow = lyricSoftShadow
                                            ),
                                            textAlign = textAlignMode,
                                            wordByWordEnabled = prefs.wordByWordEnabled,
                                            isPlaying = state.isPlaying,
                                            hdrGlowIntensity = 0f,
                                            nextLineStartMs = lines.getOrNull(index + 1)?.startMs
                                        )
                                    } else {
                                        Text(
                                            text = ChineseConverter.convert(line.text, prefs.chineseMode),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = inactiveFontSize.sp,
                                                lineHeight = (inactiveFontSize * lyricLineMult).sp,
                                                fontWeight = lyricFontWeight,
                                                letterSpacing = lyricLetterSpacing,
                                                shadow = lyricSoftShadow
                                            ),
                                            color = inactiveWhiteColor,
                                            textAlign = textAlignMode
                                        )
                                    }

                                    // Background vocal harmony / ad-lib line (TTML x-bg / Lyricify [7])
                                    if (prefs.stageShowBackgroundVocals && !line.isInstrumental && !line.backgroundText.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        val bgFormatted = "(${ChineseConverter.convert(line.backgroundText, prefs.chineseMode)})"
                                        val bgFontSize = (stageFontSize * 0.62f).coerceIn(13f, 18f)
                                        if (isActive && line.backgroundSyllables.isNotEmpty() && prefs.wordByWordEnabled) {
                                            SyllableGlowText(
                                                line = LyricLine(
                                                    startMs = line.backgroundSyllables.first().startMs,
                                                    endMs = line.backgroundSyllables.last().endMs,
                                                    text = line.backgroundText,
                                                    syllables = line.backgroundSyllables
                                                ),
                                                effectivePositionMs = state.effectivePositionMs,
                                                chineseMode = prefs.chineseMode,
                                                activeColor = pureWhiteSung.copy(alpha = 0.80f),
                                                upcomingColor = pureWhiteUnsung,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = lyricFontFamily,
                                                    fontSize = bgFontSize.sp,
                                                    lineHeight = (bgFontSize * lyricLineMult).sp,
                                                    fontWeight = lyricFontWeight,
                                                    letterSpacing = lyricLetterSpacing,
                                                    shadow = lyricSoftShadow
                                                ),
                                                textAlign = textAlignMode,
                                                wordByWordEnabled = true,
                                                isPlaying = state.isPlaying,
                                                hdrGlowIntensity = 0f
                                            )
                                        } else {
                                            Text(
                                                text = bgFormatted,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = lyricFontFamily,
                                                    fontSize = bgFontSize.sp,
                                                    lineHeight = (bgFontSize * lyricLineMult).sp,
                                                    fontWeight = lyricFontWeight,
                                                    letterSpacing = lyricLetterSpacing,
                                                    shadow = lyricSoftShadow
                                                ),
                                                color = if (isActive) pureWhiteUnsung else inactiveWhiteColor,
                                                textAlign = textAlignMode
                                            )
                                        }
                                    }

                                    val shouldShowTranslation = !line.isInstrumental &&
                                        !line.isInfoLine &&
                                        prefs.showTranslation &&
                                        !line.translation.isNullOrBlank() &&
                                        !isRedundantTranslation(line.text, line.translation, line.pronunciation) &&
                                        (prefs.translationDisplayMode == TranslationDisplayMode.ALL_LINES || isActive)
                                    if (shouldShowTranslation) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val transFontSize = (stageFontSize * 0.62f).coerceIn(13f, 18f)
                                        Text(
                                            text = ChineseConverter.convert(
                                                line.translation,
                                                prefs.chineseMode
                                            ),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = lyricFontFamily,
                                                fontSize = transFontSize.sp,
                                                lineHeight = (transFontSize * lyricLineMult).sp,
                                                fontWeight = lyricFontWeight,
                                                letterSpacing = lyricLetterSpacing,
                                                shadow = lyricSoftShadow
                                            ),
                                            color = if (isActive) pureWhiteSung.copy(alpha = 0.78f) else inactiveWhiteColor,
                                            textAlign = textAlignMode
                                        )
                                    }
                                }
                            }
                        }

                        val creditText = state.document?.sourceLabel?.trim().orEmpty()
                        if (creditText.isNotEmpty()) {
                            item(key = "lyrics_source_attribution_footer") {
                                val footerLinkUrl = when {
                                    creditText.contains("lrc.red", ignoreCase = true) -> "https://lrc.red"
                                    creditText.contains("AMLL", ignoreCase = true) -> "https://amll.dev"
                                    else -> null
                                }
                                val uriHandler = LocalUriHandler.current
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 18.dp, bottom = 12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.White.copy(alpha = if (footerLinkUrl != null) 0.12f else 0.08f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .then(
                                                if (footerLinkUrl != null) {
                                                    Modifier.clickable { runCatching { uriHandler.openUri(footerLinkUrl) } }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .testTag("stage_source_attribution_footer")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                        ) {
                                            Text(
                                                text = "歌詞來源：$creditText",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White.copy(alpha = 0.72f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (footerLinkUrl != null) {
                                                Icon(
                                                    imageVector = Icons.Outlined.OpenInNew,
                                                    contentDescription = "前往詞源網站",
                                                    tint = Color.White.copy(alpha = 0.68f),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Clean 3-corner footer action row (Page 9 spec — NO cluttered pill row!)
            // Bottom-left: Translate / Pronunciation / SC-TC menu
            // Bottom-right: Lyric source switcher / search sheet
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Box {
                    IconButton(
                        onClick = { showTranslateMenu = true },
                        modifier = Modifier.testTag("stage_bottom_translate_button")
                    ) {
                        if (state.isTranslating) {
                            CircularProgressIndicator(
                                color = Color(0xFFFFF1E0),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Translate,
                                contentDescription = "翻譯、發音與繁簡切換",
                                tint = if (state.hasAnyTranslation && prefs.showTranslation) {
                                    Color(0xFF34D399)
                                } else {
                                    Color.White.copy(alpha = 0.88f)
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showTranslateMenu,
                        onDismissRequest = { showTranslateMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        prefs.showTranslation && state.hasAnyTranslation -> "隱藏翻譯"
                                        prefs.showTranslation && !state.hasAnyTranslation -> "翻譯為繁體中文"
                                        else -> "顯示翻譯"
                                    }
                                )
                            },
                            onClick = {
                                showTranslateMenu = false
                                if (prefs.showTranslation && state.hasAnyTranslation) {
                                    onShowTranslationChange(false)
                                } else {
                                    onShowTranslationChange(true)
                                    if (!state.hasAnyTranslation) {
                                        onTranslateLyrics(TranslationLanguage.ZH_TW)
                                    }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (prefs.stageShowPronunciation) "關閉發音" else "顯示發音（預設關）") },
                            onClick = {
                                showTranslateMenu = false
                                onStageShowPronunciationChange(!prefs.stageShowPronunciation)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("簡繁切換（目前：${prefs.chineseMode.label}）") },
                            onClick = {
                                showTranslateMenu = false
                                onCycleChineseMode()
                            }
                        )
                        if (state.hasAnyTranslation) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("清除目前翻譯") },
                                onClick = {
                                    showTranslateMenu = false
                                    onClearTranslation()
                                }
                            )
                        }
                    }
                }

                // Bottom-right: Lyric source switcher / search button (duplicate middle -0.5s/+0.5s removed)
                IconButton(
                    onClick = { showSourceSwitcherSheet = true },
                    modifier = Modifier.testTag("stage_bottom_source_switch_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "切換歌詞來源與搜尋",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Playback Scrubber & Previous Track / Play-Pause / Next Track Deck (Dark Frosted Glass)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .liquidGlassCard(
                        shape = RoundedCornerShape(26.dp),
                        strength = prefs.liquidGlassStrength,
                        baseColor = Color(0xFF0A0C14),
                        accentTint = Color.White,
                        cornerRadiusDp = 26.dp
                    )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Slider(
                        value = state.progressFraction,
                        onValueChange = { fraction ->
                            onSeekTo((fraction * state.durationMs).toLong())
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playback_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMillis(state.positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Text(
                            text = formatMillis(state.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            IconButton(
                                onClick = onPrevTrack,
                                modifier = Modifier.testTag("prev_track_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = stringResource(R.string.cd_prev_track),
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            FilledIconButton(
                                onClick = onTogglePlayPause,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF141521)
                                ),
                                modifier = Modifier
                                    .size(58.dp)
                                    .testTag("play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            IconButton(
                                onClick = onNextTrack,
                                modifier = Modifier.testTag("next_track_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = stringResource(R.string.cd_next_track),
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourceSwitcherSheet) {
        LaunchedEffect(state.document?.title, state.document?.artist) {
            onProbeAllSources()
        }
        var showDiagLogs by remember { mutableStateOf(false) }
        val activeSourceNormalized = remember(state.document?.sourceLabel, state.document?.formatLabel) {
            (state.document?.sourceLabel?.ifBlank { state.document?.formatLabel.orEmpty() } ?: "")
                .removeSuffix(" · 手動")
                .trim()
        }
        ModalBottomSheet(
            onDismissRequest = { showSourceSwitcherSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF141622),
            contentColor = Color.White
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "切換歌詞來源",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "${state.displayTitle} · ${state.displayArtist}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isProbingAllSources) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(
                                color = Color(0xFF34D399),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "探測中…",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF34D399)
                            )
                        }
                    }
                }

                Text(
                    text = "目前採用：${state.document?.sourceLabel?.ifBlank { state.document?.formatLabel ?: "未知" } ?: "尚未載入"}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color(0xFF34D399)
                )

                if (matchedSourceCandidates.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isProbingAllSources) {
                                "正在向所有已啟用詞源查詢目前歌曲的可切換版本…"
                            } else {
                                "目前歌曲尚無其他命中來源，可點下方按鈕手動搜尋或重新整理。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.74f),
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        matchedSourceCandidates.forEach { candidate ->
                            val candNormalized = candidate.sourceLabel.removeSuffix(" · 手動").trim()
                            val isActive = activeSourceNormalized.isNotBlank() &&
                                (candNormalized.equals(activeSourceNormalized, ignoreCase = true) ||
                                    activeSourceNormalized.startsWith(candNormalized.substringBefore("・"), ignoreCase = true) &&
                                    candidate.hasWordTiming == (state.document?.hasWordTiming == true))
                            Surface(
                                onClick = {
                                    onSelectMatchedSource(candidate)
                                    showSourceSwitcherSheet = false
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (isActive) Color(0xFF064E3B).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f),
                                border = BorderStroke(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) Color(0xFF34D399) else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("matched_source_card_${candidate.provider.name.lowercase()}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = candidate.sourceLabel.substringBefore("・").ifBlank { candidate.provider.label },
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Color.White
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (candidate.hasWordTiming) {
                                                    Color(0xFF065F46).copy(alpha = 0.85f)
                                                } else {
                                                    Color(0xFF78350F).copy(alpha = 0.85f)
                                                }
                                            ) {
                                                Text(
                                                    text = if (candidate.hasWordTiming) "逐字" else "逐行",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (candidate.hasWordTiming) Color(0xFFA7F3D0) else Color(0xFFFDE68A),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (isActive) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color(0xFF10B981)
                                                ) {
                                                    Text(
                                                        text = "目前採用",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = Color(0xFF042217),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${candidate.matchedTitle} — ${candidate.matchedArtist}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.82f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${candidate.lineCount} 行" +
                                                if (candidate.wordCount > 0) " · ${candidate.wordCount} 逐字片段" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.62f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (isActive) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "目前採用來源",
                                            tint = Color(0xFF34D399),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "切換",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF60A5FA)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Collapsible diagnostic logs for the active track only
                Surface(
                    onClick = { showDiagLogs = !showDiagLogs },
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_source_toggle_logs")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "本曲詞源查詢診斷 Log (${fetchLogs.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Icon(
                            imageVector = if (showDiagLogs) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "展開或收合診斷記錄",
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                if (showDiagLogs) {
                    com.example.ui.components.SourceFetchLogList(logs = fetchLogs.take(12))
                }

                if (onOpenLibrary != null) {
                    OutlinedButton(
                        onClick = {
                            showSourceSwitcherSheet = false
                            onOpenLibrary()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stage_open_library_from_sources_button")
                    ) {
                        Icon(Icons.Outlined.Search, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("前往線上搜尋手動套用歌詞")
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        StageSettingsSheet(
            prefs = prefs,
            fetchLogs = fetchLogs,
            captureStatusText = captureStatusText,
            isVisualizerActive = isVisualizerActive,
            hasLiveMediaAudioSignal = isAudioPulseListening && hasLiveMicSignal,
            onDismiss = { showSettingsSheet = false },
            onPlaybackSourceModeChange = onPlaybackSourceModeChange,
            onPreferWordByWordChange = onPreferWordByWordChange,
            onWordByWordDisplayChange = onWordByWordDisplayChange,
            onSourceConfigsChange = onSourceConfigsChange,
            onForceRefetch = onForceRefetch,
            onClearCache = onClearCache,
            onClearAutoCacheOnly = onClearAutoCacheOnly,
            onStageFontSizeChange = onStageFontSizeChange,
            onStageTextAlignChange = onStageTextAlignChange,
            onStageLineSpacingChange = onStageLineSpacingChange,
            onStageBgDimOpacityChange = onStageBgDimOpacityChange,
            onStageBackgroundStyleChange = onStageBackgroundStyleChange,
            onStageShowPronunciationChange = onStageShowPronunciationChange,
            onShowTranslationChange = onShowTranslationChange,
            onTranslationDisplayModeChange = onTranslationDisplayModeChange,
            onTranslationTargetLangChange = onTranslationTargetLangChange,
            onChineseModeChange = onChineseModeChange,
            onStageAnchorChange = onStageAnchorChange,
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
            onOpenLibrary = onOpenLibrary,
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
            liveBeatValue = liveBeatValue,
            hasCoverArt = state.coverArtBitmap != null && !state.coverArtBitmap.isRecycled,
            controlledSessionPackage = state.controlledSessionPackage,
            outputDeviceLabel = outputDeviceLabel,
            activeRhythmSourceLabel = activeRhythmSourceLabel,
            onRhythmSourceModeChange = onRhythmSourceModeChange,
            currentTrackId = state.document?.id,
            libraryTracks = libraryTracks,
            onSelectCachedTrack = onSelectCachedTrack,
            onDeleteCachedTrack = onDeleteCachedTrack,
            onDeleteCachedTracks = onDeleteCachedTracks,
            onSaveCustomLrc = onSaveCustomLrc,
            onAdjustOffset = onAdjustOffset
        )
    }
}

@Composable
private fun StatusTagPill(
    text: String,
    dotColor: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.14f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SurfaceQuickActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    contentDesc: String,
    modifier: Modifier = Modifier,
    accentHighlight: Boolean = false
) {
    val bgColor = when {
        active -> Color(0xFF064E3B).copy(alpha = 0.72f)
        accentHighlight -> Color.White.copy(alpha = 0.18f)
        else -> Color.Black.copy(alpha = 0.30f)
    }
    val borderColor = when {
        active -> Color(0xFF34D399)
        accentHighlight -> Color.White.copy(alpha = 0.36f)
        else -> Color.White.copy(alpha = 0.18f)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
