package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AutoCloseDurationMode
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.WidgetAccentColor
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsNotificationManager
import com.example.ui.components.extractCoverAccentColors
import com.example.ui.theme.rememberLyricFontFamily
import com.example.widget.WidgetSizeTemplate

private val IosGroupSurface = Color(0xFF1C1C1E)
private val IosDividerColor = Color(0xFF2C2C2E)
private val IosSecondaryLabel = Color(0xFF8E8E93)
private val IosSegmentedBg = Color(0xFF2C2C2E)
private val IosSegmentedActive = Color(0xFF48484A)

/**
 * Shared real-time WYSIWYG Live Activity preview card used on both Home and LiveActivityDetailScreen.
 * Uses dominant/vibrant colors extracted from the real album artwork (never generic gray/brown).
 */
@Composable
fun LiveActivityPreviewCard(
    state: LyricsPlaybackState,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val hasActiveTrack = state.document != null
    val coverBitmap = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val palette = remember(state.coverVersion, state.coverArtBitmap) {
        extractCoverAccentColors(state.coverArtBitmap)
    }
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(700, 900))
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
    ) {
        // Lock-screen / Notification real-time cover-color lyric card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette[0],
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                palette[1].copy(alpha = 0.82f),
                                palette[0].copy(alpha = 0.92f),
                                palette[2].copy(alpha = 0.72f)
                            )
                        )
                    )
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.36f)
                            .blur(26.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                ) {
                    if (!hasActiveTrack) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color(0xFFFFF1E0).copy(alpha = 0.72f),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "開啟播放器即可即時顯示通知歌詞",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFFFFF1E0).copy(alpha = 0.84f)
                            )
                        }
                    } else {
                        val prevLine = state.displayPreviousLine?.takeIf { it.isNotBlank() && it != "♪" }
                        if (prevLine != null) {
                            Text(
                                text = prevLine,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = lyricFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White.copy(alpha = 0.56f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = state.displayCurrentLine,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = lyricFontFamily,
                                fontWeight = lyricFontWeight,
                                fontSize = 18.sp,
                                lineHeight = 24.sp
                            ),
                            color = Color(0xFFFFF1E0),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val trans = if (prefs.showTranslation) {
                            state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                        } else null
                        if (trans != null) {
                            Text(
                                text = trans,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = lyricFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color(0xFFFFF1E0).copy(alpha = 0.80f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val nextLine = state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                        if (nextLine != null) {
                            Text(
                                text = nextLine,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = lyricFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White.copy(alpha = 0.62f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (prefs.showProgressInNotification || prefs.notificationStyleMode == NotificationStyleMode.MEDIA) {
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                color = Color(0xFFFFF1E0),
                                trackColor = Color.White.copy(alpha = 0.24f),
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }

        // Floating status-bar lyric pill capsule
        val pillText = if (hasActiveTrack) {
            LiveLyricsNotificationManager.resolveSystemScrollText(state)
        } else {
            "詞韻 · 等待音樂播放"
        }
        val pillTranslation = if (hasActiveTrack && prefs.islandShowTranslation) {
            state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
        } else null

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF141416),
                border = BorderStroke(1.dp, palette[2].copy(alpha = 0.42f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(palette[1].copy(alpha = 0.45f))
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
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color(0xFFFFF1E0),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = pillText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = lyricFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            ),
                            color = Color(0xFFFFF1E0),
                            maxLines = 1,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        if (pillTranslation != null) {
                            Text(
                                text = pillTranslation,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = lyricFontFamily,
                                    fontSize = 11.sp
                                ),
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                modifier = Modifier
                                    .widthIn(max = 240.dp)
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared real-time WYSIWYG Widget preview card (iOS Dynamic Lyrics style):
 * Left: song title + artist + bold current lyric + translucent next line / translation + playback & refresh controls.
 * Right: spinning vinyl disc with real circular album art & metallic tonearm (or rounded cover art image).
 */
@Composable
fun WidgetWysiwygPreviewCard(
    state: LyricsPlaybackState,
    onTogglePlayPause: (() -> Unit)? = null,
    onPrevTrack: (() -> Unit)? = null,
    onNextTrack: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val hasActiveTrack = state.document != null
    val coverBitmap = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val palette = remember(state.coverVersion, state.coverArtBitmap) {
        extractCoverAccentColors(state.coverArtBitmap)
    }
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(700, 900))
    }

    val isVinylStyle = prefs.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC ||
        prefs.widgetTheme == WidgetThemeStyle.VINYL_CARD
    val isTransparent = prefs.widgetTheme == WidgetThemeStyle.TRANSPARENT ||
        prefs.widgetLayoutPreset == WidgetLayoutPreset.MINIMAL_TRANSPARENT
    val isWarmLight = prefs.widgetTheme == WidgetThemeStyle.WARM_LIGHT

    val cornerRadius = prefs.widgetCornerRadiusDp.coerceIn(4f, 32f).dp
    val bgAlpha = if (isTransparent) 0.16f else prefs.widgetBgOpacity.coerceIn(0.25f, 1f)
    val primaryTextColor = if (isWarmLight) {
        Color(0xFF18181B)
    } else if (prefs.widgetAccentColor == WidgetAccentColor.CHARCOAL) {
        Color(0xFFFFF1E0)
    } else {
        Color(prefs.widgetAccentColor.colorHex)
    }
    val secondaryTextColor = if (isWarmLight) {
        Color(0xFF18181B).copy(alpha = 0.66f)
    } else {
        Color.White.copy(alpha = 0.68f)
    }

    val bgBrush = when (prefs.widgetTheme) {
        WidgetThemeStyle.WARM_LIGHT -> Brush.linearGradient(
            listOf(Color(0xFFF6F2EA).copy(alpha = bgAlpha), Color(0xFFEBE4D8).copy(alpha = bgAlpha))
        )
        WidgetThemeStyle.DARK_GLASS -> Brush.linearGradient(
            listOf(Color(0xFF1C1C22).copy(alpha = bgAlpha), Color(0xFF282832).copy(alpha = bgAlpha))
        )
        WidgetThemeStyle.OCEAN_MIST -> Brush.linearGradient(
            listOf(Color(0xFF0E3A5D).copy(alpha = bgAlpha), Color(0xFF125B6B).copy(alpha = bgAlpha))
        )
        WidgetThemeStyle.NEON_STAGE -> Brush.linearGradient(
            listOf(palette[2].copy(alpha = bgAlpha), palette[1].copy(alpha = bgAlpha))
        )
        WidgetThemeStyle.TRANSPARENT -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.04f))
        )
        else -> Brush.linearGradient(
            listOf(
                palette[1].copy(alpha = (bgAlpha * 0.90f).coerceIn(0.32f, 0.95f)),
                palette[0].copy(alpha = (bgAlpha * 0.96f).coerceIn(0.45f, 0.98f)),
                palette[3].copy(alpha = (bgAlpha * 0.85f).coerceIn(0.32f, 0.92f))
            )
        )
    }

    val textAlign = when (prefs.widgetTextAlign) {
        WidgetTextAlign.LEFT -> TextAlign.Start
        WidgetTextAlign.CENTER -> TextAlign.Center
        WidgetTextAlign.RIGHT -> TextAlign.End
    }
    val colAlignment = when (prefs.widgetTextAlign) {
        WidgetTextAlign.LEFT -> Alignment.Start
        WidgetTextAlign.CENTER -> Alignment.CenterHorizontally
        WidgetTextAlign.RIGHT -> Alignment.End
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (isWarmLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .then(if (onCardClick != null) Modifier.clickable(onClick = onCardClick) else Modifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
        ) {
            if (coverBitmap != null && !isTransparent && !isWarmLight) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.34f * bgAlpha)
                        .blur(24.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Left column: Title/artist + bold current lyric + next/translation + playback & refresh controls
                Column(
                    horizontalAlignment = colAlignment,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (prefs.widgetShowHeader) {
                        Text(
                            text = if (hasActiveTrack) {
                                "${state.displayTitle} · ${state.displayArtist}"
                            } else {
                                "詞韻 · 桌面小工具"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = secondaryTextColor,
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text(
                        text = if (hasActiveTrack) state.displayCurrentLine else "開啟播放器即可即時同步歌詞",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = lyricFontFamily,
                            fontWeight = lyricFontWeight,
                            fontSize = prefs.widgetFontSizeSp.coerceIn(13f, 24f).sp,
                            lineHeight = (prefs.widgetFontSizeSp.coerceIn(13f, 24f) * 1.28f).sp
                        ),
                        color = primaryTextColor,
                        textAlign = textAlign,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )

                    val showSecond = hasActiveTrack &&
                        prefs.widgetLayoutPreset != WidgetLayoutPreset.SINGLE_LINE &&
                        (prefs.widgetShowSecondLine || prefs.widgetShowTranslation)
                    if (showSecond) {
                        val secondLineText = when {
                            prefs.widgetLayoutPreset == WidgetLayoutPreset.CURRENT_PLUS_TRANSLATION ->
                                state.displayCurrentTranslation?.takeIf { it.isNotBlank() }
                            prefs.widgetShowTranslation && !state.displayCurrentTranslation.isNullOrBlank() ->
                                state.displayCurrentTranslation
                            prefs.widgetShowSecondLine ->
                                state.displayNextLine?.takeIf { it.isNotBlank() && it != "♪" }
                            else -> null
                        }
                        if (!secondLineText.isNullOrBlank()) {
                            Text(
                                text = secondLineText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = lyricFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = (prefs.widgetFontSizeSp * 0.72f).coerceIn(11f, 16f).sp
                                ),
                                color = secondaryTextColor,
                                textAlign = textAlign,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (prefs.widgetShowControls) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = { onPrevTrack?.invoke() },
                                enabled = onPrevTrack != null
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = "上一首",
                                    tint = primaryTextColor.copy(alpha = 0.86f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { onTogglePlayPause?.invoke() },
                                enabled = onTogglePlayPause != null
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (state.isPlaying) "暫停" else "播放",
                                    tint = primaryTextColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { onNextTrack?.invoke() },
                                enabled = onNextTrack != null
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "下一首",
                                    tint = primaryTextColor.copy(alpha = 0.86f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (onRefresh != null) {
                                IconButton(onClick = onRefresh) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "重新整理小工具",
                                        tint = secondaryTextColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Right column: Spinning vinyl disc + tonearm OR rounded cover image
                if (isVinylStyle) {
                    SpinningVinylDiscPreview(
                        coverBitmap = coverBitmap,
                        isPlaying = state.isPlaying && hasActiveTrack,
                        accentColor = palette[2],
                        size = 86.dp
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette[1].copy(alpha = 0.45f))
                            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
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
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color(0xFFFFF1E0),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Spinning vinyl record disc with concentric grooves, real circular album art label,
 * and metallic silver tonearm.
 */
@Composable
fun SpinningVinylDiscPreview(
    coverBitmap: ImageBitmap?,
    isPlaying: Boolean,
    accentColor: Color = Color(0xFFE12D63),
    size: Dp = 88.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "vinyl_spin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_rotation"
    )
    val effectiveAngle = if (isPlaying) spinAngle else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size)
    ) {
        // Stationary vinyl grooves + studio anisotropic diagonal sheen sweep
        Canvas(modifier = Modifier.fillMaxSize(0.92f)) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            // Deep obsidian vinyl body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1F1F26),
                        Color(0xFF0A0A0D),
                        Color(0xFF191920),
                        Color(0xFF09090C),
                        Color(0xFF24242C)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
            // 15 fine concentric micro-grooves
            for (i in 0 until 15) {
                val frac = 0.56f + (i / 14f) * 0.39f
                val alpha = when {
                    i % 4 == 0 -> 0.14f
                    i % 2 == 0 -> 0.075f
                    else -> 0.045f
                }
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = radius * frac,
                    center = center,
                    style = Stroke(width = 0.65.dp.toPx())
                )
            }
            // Dual anisotropic diagonal specular sheen sweeps
            val sheenSize = androidx.compose.ui.geometry.Size(radius * 1.54f, radius * 1.54f)
            val sheenTopLeft = Offset(center.x - sheenSize.width / 2f, center.y - sheenSize.height / 2f)
            val sheenBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.03f),
                    Color.White.copy(alpha = 0.16f)
                )
            )
            drawArc(
                brush = sheenBrush,
                startAngle = -62f,
                sweepAngle = 44f,
                useCenter = false,
                topLeft = sheenTopLeft,
                size = sheenSize,
                style = Stroke(width = radius * 0.34f)
            )
            drawArc(
                brush = sheenBrush,
                startAngle = 118f,
                sweepAngle = 44f,
                useCenter = false,
                topLeft = sheenTopLeft,
                size = sheenSize,
                style = Stroke(width = radius * 0.34f)
            )
            // Beveled outer rim highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.24f),
                radius = radius - 0.8.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Rotating circular real album art center label
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize(0.47f)
                .graphicsLayer { rotationZ = effectiveAngle }
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.65f))
                .border(1.5.dp, Color(0xFFFFF6EC).copy(alpha = 0.62f), CircleShape)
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
                    imageVector = Icons.Filled.Album,
                    contentDescription = null,
                    tint = Color(0xFFFFF1E0),
                    modifier = Modifier.size(size * 0.22f)
                )
            }
        }

        // Stationary metallic center spindle recess & steel pin
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.115f)
                .clip(CircleShape)
                .background(Color(0xFF0D0D12))
                .border(1.dp, Color(0xFFE0E4EE).copy(alpha = 0.72f), CircleShape)
        ) {
            Box(
                modifier = Modifier
                    .size(size * 0.048f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.White, Color(0xFF9DA3B2))
                        )
                    )
            )
        }

        // Multi-part brushed metallic tonearm (gimbal + counterweight + curved arm + headshell + stylus)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pivot = Offset(this.size.width * 0.88f, this.size.height * 0.15f)
            val counter = Offset(this.size.width * 0.91f, this.size.height * 0.06f)
            val elbow = Offset(this.size.width * 0.84f, this.size.height * 0.44f)
            val head = Offset(this.size.width * 0.72f, this.size.height * 0.59f)
            val tip = Offset(this.size.width * 0.67f, this.size.height * 0.64f)

            // Drop shadow
            val shadowOffset = Offset(1.5.dp.toPx(), 2.dp.toPx())
            drawLine(
                color = Color.Black.copy(alpha = 0.36f),
                start = pivot + shadowOffset,
                end = elbow + shadowOffset,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.36f),
                start = elbow + shadowOffset,
                end = head + shadowOffset,
                strokeWidth = 2.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Counterweight tail
            drawLine(
                color = Color(0xFF7D8291),
                start = pivot,
                end = counter,
                strokeWidth = 4.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Brushed steel curved arm
            val armBrush = Brush.linearGradient(
                colors = listOf(Color(0xFFF5F7FA), Color(0xFFB4BAC8), Color(0xFFE6EAF2)),
                start = pivot,
                end = head
            )
            drawLine(
                brush = armBrush,
                start = pivot,
                end = elbow,
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                brush = armBrush,
                start = elbow,
                end = head,
                strokeWidth = 2.1.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Headshell cartridge & stylus tip
            drawLine(
                color = Color(0xFF2B2E3A),
                start = head,
                end = tip,
                strokeWidth = 3.8.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color(0xFFF4F6FA),
                radius = 1.4.dp.toPx(),
                center = tip
            )
            // Gimbal pivot base
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFECEFF5), Color(0xFF8A909E), Color(0xFF3E4352)),
                    center = pivot,
                    radius = 5.4.dp.toPx()
                ),
                radius = 5.4.dp.toPx(),
                center = pivot
            )
            drawCircle(
                color = Color(0xFF232732),
                radius = 2.8.dp.toPx(),
                center = pivot
            )
            drawCircle(
                color = Color(0xFFE8ECF4),
                radius = 1.1.dp.toPx(),
                center = pivot
            )
        }
    }
}

/**
 * Shared real-time WYSIWYG PiP preview frame used on Home and PipDetailScreen.
 */
@Composable
fun PipPreviewFrame(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val hasActiveTrack = state.document != null

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        AnimatedContent(
            targetState = prefs.pipStyleMode,
            transitionSpec = {
                (scaleIn(initialScale = 0.94f, animationSpec = tween(240)) + fadeIn(tween(200)))
                    .togetherWith(scaleOut(targetScale = 0.94f, animationSpec = tween(160)) + fadeOut(tween(140)))
            },
            label = "pip_wysiwyg_preview"
        ) { mode ->
            val aspect = when (mode) {
                PipStyleMode.FLOATING_BAR -> 2.45f
                PipStyleMode.COMPACT_CARD -> 1.85f
                PipStyleMode.VINYL_CARD -> 1.75f
                PipStyleMode.FULL_LYRICS_CARD -> 1.38f
            }
            val radius = prefs.pipCornerRadiusDp.coerceIn(0f, 32f).dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(radius))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(radius))
            ) {
                if (hasActiveTrack) {
                    PipLyricsScreen(state = state, beatEnergy = beatEnergy)
                } else {
                    Surface(
                        shape = RoundedCornerShape(radius),
                        color = Color(0xFF141418),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "懸浮歌詞條 · 子母畫面預覽",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFFFFF1E0)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "播放音樂後即會即時顯示逐字高亮與翻譯",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.62f)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================================
// 1. LIVE ACTIVITY DETAIL SCREEN (即時活動詳情頁)
// ============================================================================================

@Composable
fun LiveActivityDetailScreen(
    state: LyricsPlaybackState,
    onBack: () -> Unit,
    onToggleLiveNotification: (Boolean) -> Unit,
    onNotificationStyleModeChange: (NotificationStyleMode) -> Unit,
    onShowTranslationChange: (Boolean) -> Unit,
    onIslandShowTranslationChange: (Boolean) -> Unit,
    onShowProgressInNotifChange: (Boolean) -> Unit,
    onLiveActivityAutoStartChange: (Boolean) -> Unit,
    onAutoCloseModeChange: (AutoCloseDurationMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        DetailTopBar(
            title = "即時活動",
            onBack = onBack,
            backTestTag = "detail_live_back",
            trailing = {
                Switch(
                    checked = prefs.liveNotificationEnabled,
                    onCheckedChange = onToggleLiveNotification,
                    modifier = Modifier.testTag("detail_live_switch")
                )
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                LiveActivityPreviewCard(state = state)
            }

            item {
                IosSectionTitle("顯示樣式")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    IosSegmentedRow(
                        label = "通知樣式",
                        options = NotificationStyleMode.entries,
                        selected = prefs.notificationStyleMode,
                        labelOf = {
                            when (it) {
                                NotificationStyleMode.LIVE_UPDATES -> "即時膠囊"
                                NotificationStyleMode.MEDIA -> "媒體通知"
                            }
                        },
                        onSelect = onNotificationStyleModeChange,
                        tagPrefix = "detail_live_style"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "通知歌詞卡顯示翻譯（如有）",
                        subtitle = "有對應翻譯行時顯示在當前歌詞下方",
                        checked = prefs.showTranslation,
                        onCheckedChange = onShowTranslationChange,
                        testTag = "detail_live_show_trans"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "懸浮膠囊條顯示翻譯（若有）",
                        subtitle = "於膠囊預覽與展開通知第二行同步顯示翻譯",
                        checked = prefs.islandShowTranslation,
                        onCheckedChange = onIslandShowTranslationChange,
                        testTag = "detail_live_island_trans"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示播放進度條",
                        checked = prefs.showProgressInNotification,
                        onCheckedChange = onShowProgressInNotifChange,
                        testTag = "detail_live_progress"
                    )
                }
            }

            item {
                IosSectionTitle("自動化行為")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    IosToggleRow(
                        title = "播放音樂時自動啟動即時活動",
                        subtitle = "偵測到外部音樂開始播放時自動顯示即時通知歌詞",
                        checked = prefs.liveActivityAutoStart,
                        onCheckedChange = onLiveActivityAutoStartChange,
                        testTag = "detail_live_autostart"
                    )
                    IosHairlineDivider()
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "音樂暫停後自動關閉",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            AutoCloseDurationMode.entries.forEach { mode ->
                                IosChoicePill(
                                    text = mode.label,
                                    selected = prefs.autoCloseMode == mode,
                                    onClick = { onAutoCloseModeChange(mode) },
                                    testTag = "detail_live_autoclose_${mode.name.lowercase()}"
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "使用說明：開啟「即時活動」後，詞韻會透過 Android 前台媒體服務（mediaPlayback）即時顯示專輯封面、逐字高亮歌詞、下一行與播放控制。切歌與換行皆會即時更新，調整任何選項預覽都會即時同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = IosSecondaryLabel,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

// ============================================================================================
// 2. PICTURE-IN-PICTURE DETAIL SCREEN (子母畫面詳情頁)
// ============================================================================================

@Composable
fun PipDetailScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onPipStyleModeChange: (PipStyleMode) -> Unit,
    onPipSecondLineModeChange: (PipSecondLineMode) -> Unit,
    onPipTextAlignChange: (WidgetTextAlign) -> Unit,
    onPipFontSizeChange: (Float) -> Unit,
    onPipBgDimOpacityChange: (Float) -> Unit,
    onPipCornerRadiusChange: (Float) -> Unit,
    onPipAccentColorChange: (WidgetAccentColor) -> Unit,
    onPipWordByWordChange: (Boolean) -> Unit,
    onAutoEnterPipChange: (Boolean) -> Unit,
    onPipShowBackgroundChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        DetailTopBar(
            title = "子母畫面",
            onBack = onBack,
            backTestTag = "detail_pip_back",
            trailing = {
                Button(
                    onClick = onEnterPip,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0A84FF),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("detail_pip_launch_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureInPictureAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("開啟", fontWeight = FontWeight.Bold)
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                PipPreviewFrame(state = state, beatEnergy = beatEnergy)
            }

            item {
                IosSectionTitle("版面與內容")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "懸浮窗樣式",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            PipStyleMode.entries.forEach { mode ->
                                IosChoicePill(
                                    text = mode.label,
                                    selected = prefs.pipStyleMode == mode,
                                    onClick = { onPipStyleModeChange(mode) },
                                    testTag = "detail_pip_style_${mode.name.lowercase()}"
                                )
                            }
                        }
                    }
                    IosHairlineDivider()
                    IosSegmentedRow(
                        label = "第二行顯示",
                        options = PipSecondLineMode.entries,
                        selected = prefs.pipSecondLineMode,
                        labelOf = { it.label },
                        onSelect = onPipSecondLineModeChange,
                        tagPrefix = "detail_pip_second"
                    )
                    IosHairlineDivider()
                    IosSegmentedRow(
                        label = "文字對齊",
                        options = listOf(WidgetTextAlign.LEFT, WidgetTextAlign.CENTER, WidgetTextAlign.RIGHT),
                        selected = prefs.pipTextAlign,
                        labelOf = { it.label },
                        onSelect = onPipTextAlignChange,
                        tagPrefix = "detail_pip_align"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "逐字高亮填滿",
                        checked = prefs.pipWordByWord,
                        onCheckedChange = onPipWordByWordChange,
                        testTag = "detail_pip_wbw"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示專輯封面背景",
                        checked = prefs.pipShowBackground,
                        onCheckedChange = onPipShowBackgroundChange,
                        testTag = "detail_pip_bg"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "退回桌面自動切換子母畫面",
                        checked = prefs.autoEnterPip,
                        onCheckedChange = onAutoEnterPipChange,
                        testTag = "detail_pip_auto_enter"
                    )
                }
            }

            item {
                IosSectionTitle("外觀微調")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    IosSliderRow(
                        label = "字體大小",
                        valueText = "${prefs.pipFontSizeSp.toInt()} sp",
                        value = prefs.pipFontSizeSp,
                        range = 14f..28f,
                        onValueChange = onPipFontSizeChange,
                        testTag = "detail_pip_font_slider"
                    )
                    IosHairlineDivider()
                    IosSliderRow(
                        label = "背景暗度",
                        valueText = "${(prefs.pipBgDimOpacity * 100).toInt()}%",
                        value = prefs.pipBgDimOpacity,
                        range = 0f..0.85f,
                        onValueChange = onPipBgDimOpacityChange,
                        testTag = "detail_pip_dim_slider"
                    )
                    IosHairlineDivider()
                    IosSliderRow(
                        label = "圓角弧度",
                        valueText = "${prefs.pipCornerRadiusDp.toInt()} dp",
                        value = prefs.pipCornerRadiusDp,
                        range = 0f..32f,
                        onValueChange = onPipCornerRadiusChange,
                        testTag = "detail_pip_radius_slider"
                    )
                    IosHairlineDivider()
                    IosColorDotsRow(
                        label = "主題顏色",
                        selected = prefs.pipAccentColor,
                        onSelect = onPipAccentColorChange,
                        tagPrefix = "detail_pip_color"
                    )
                }
            }

            item {
                Text(
                    text = "使用說明：點選右上角「開啟」即可將歌詞懸浮於其他 App 上方，支援黑膠轉盤旋轉、逐字高亮、長歌詞平滑左捲不截斷與系統播放控制鍵。",
                    style = MaterialTheme.typography.bodySmall,
                    color = IosSecondaryLabel,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

// ============================================================================================
// 3. WIDGET DETAIL SCREEN (小工具詳情頁)
// ============================================================================================

@Composable
fun WidgetDetailScreen(
    state: LyricsPlaybackState,
    activeWidgetCount: Int,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSyncWidgetNow: () -> Unit,
    onPinWidget: (WidgetSizeTemplate) -> Unit,
    onWidgetLayoutPresetChange: (WidgetLayoutPreset) -> Unit,
    onWidgetThemeChange: (WidgetThemeStyle) -> Unit,
    onWidgetShowHeaderChange: (Boolean) -> Unit,
    onWidgetShowControlsChange: (Boolean) -> Unit,
    onWidgetShowSecondLineChange: (Boolean) -> Unit,
    onWidgetShowTranslationChange: (Boolean) -> Unit,
    onWidgetFontSizeChange: (Float) -> Unit,
    onWidgetTextAlignChange: (WidgetTextAlign) -> Unit,
    onWidgetBgOpacityChange: (Float) -> Unit,
    onWidgetCornerRadiusChange: (Float) -> Unit,
    onWidgetAccentColorChange: (WidgetAccentColor) -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val isVinylCover = prefs.widgetLayoutPreset == WidgetLayoutPreset.VINYL_DISC ||
        prefs.widgetTheme == WidgetThemeStyle.VINYL_CARD

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        DetailTopBar(
            title = "小工具",
            onBack = onBack,
            backTestTag = "detail_widget_back",
            trailing = {
                IconButton(
                    onClick = onSyncWidgetNow,
                    modifier = Modifier.testTag("detail_widget_refresh")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "立即重新整理小工具",
                        tint = Color.White
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                WidgetWysiwygPreviewCard(
                    state = state,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevTrack = onPrevTrack,
                    onNextTrack = onNextTrack,
                    onRefresh = onSyncWidgetNow
                )
            }

            // Three dedicated Android AppWidgetProviders ready to pin
            item {
                IosSectionTitle(
                    if (activeWidgetCount > 0) "新增至桌面（目前桌面已有 $activeWidgetCount 個）"
                    else "新增至桌面（三種專用小工具）"
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WidgetSizeTemplate.entries.forEach { template ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = IosGroupSurface,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPinWidget(template) }
                                .testTag("detail_pin_${template.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = when (template) {
                                        WidgetSizeTemplate.VINYL_WIDGET -> Icons.Filled.Album
                                        WidgetSizeTemplate.PLAYBACK_CONTROL_WIDGET -> Icons.Filled.PlayArrow
                                        WidgetSizeTemplate.LYRICS_WIDGET -> Icons.Filled.Widgets
                                    },
                                    contentDescription = null,
                                    tint = Color(0xFF0A84FF),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = template.label.removeSuffix("小工具"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddCircleOutline,
                                        contentDescription = null,
                                        tint = IosSecondaryLabel,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "新增",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IosSecondaryLabel
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                IosSectionTitle("顯示設定")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    IosSegmentedRow(
                        label = "封面樣式",
                        options = listOf(true, false),
                        selected = isVinylCover,
                        labelOf = { if (it) "黑膠" else "圖片" },
                        onSelect = { useVinyl ->
                            if (useVinyl) {
                                onWidgetLayoutPresetChange(WidgetLayoutPreset.VINYL_DISC)
                            } else {
                                onWidgetLayoutPresetChange(WidgetLayoutPreset.COVER_CONTROLS)
                                if (prefs.widgetTheme == WidgetThemeStyle.VINYL_CARD) {
                                    onWidgetThemeChange(WidgetThemeStyle.ALBUM_BLUR)
                                }
                            }
                        },
                        tagPrefix = "detail_widget_cover_style"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示第二行（下一句）",
                        checked = prefs.widgetShowSecondLine,
                        onCheckedChange = onWidgetShowSecondLineChange,
                        testTag = "detail_widget_second_line"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示翻譯（如有）",
                        checked = prefs.widgetShowTranslation,
                        onCheckedChange = onWidgetShowTranslationChange,
                        testTag = "detail_widget_translation"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示歌名與歌手標題",
                        checked = prefs.widgetShowHeader,
                        onCheckedChange = onWidgetShowHeaderChange,
                        testTag = "detail_widget_header"
                    )
                    IosHairlineDivider()
                    IosToggleRow(
                        title = "顯示播放控制與刷新按鈕",
                        checked = prefs.widgetShowControls,
                        onCheckedChange = onWidgetShowControlsChange,
                        testTag = "detail_widget_controls"
                    )
                }
            }

            item {
                IosSectionTitle("版型與主題")
                Spacer(modifier = Modifier.height(6.dp))
                IosSettingsGroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "小工具版型",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            WidgetLayoutPreset.entries.forEach { preset ->
                                IosChoicePill(
                                    text = preset.label,
                                    selected = prefs.widgetLayoutPreset == preset,
                                    onClick = { onWidgetLayoutPresetChange(preset) },
                                    testTag = "detail_widget_preset_${preset.name.lowercase()}"
                                )
                            }
                        }
                    }
                    IosHairlineDivider()
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "背景風格",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            WidgetThemeStyle.entries.forEach { theme ->
                                IosChoicePill(
                                    text = theme.label,
                                    selected = prefs.widgetTheme == theme,
                                    onClick = { onWidgetThemeChange(theme) },
                                    testTag = "detail_widget_theme_${theme.name.lowercase()}"
                                )
                            }
                        }
                    }
                    IosHairlineDivider()
                    IosSegmentedRow(
                        label = "文字對齊",
                        options = listOf(WidgetTextAlign.LEFT, WidgetTextAlign.CENTER, WidgetTextAlign.RIGHT),
                        selected = prefs.widgetTextAlign,
                        labelOf = { it.label },
                        onSelect = onWidgetTextAlignChange,
                        tagPrefix = "detail_widget_align"
                    )
                    IosHairlineDivider()
                    IosSliderRow(
                        label = "字體大小",
                        valueText = "${prefs.widgetFontSizeSp.toInt()} sp",
                        value = prefs.widgetFontSizeSp,
                        range = 13f..26f,
                        onValueChange = onWidgetFontSizeChange,
                        testTag = "detail_widget_font_slider"
                    )
                    IosHairlineDivider()
                    IosSliderRow(
                        label = "背景不透明度",
                        valueText = "${(prefs.widgetBgOpacity * 100).toInt()}%",
                        value = prefs.widgetBgOpacity,
                        range = 0.25f..1f,
                        onValueChange = onWidgetBgOpacityChange,
                        testTag = "detail_widget_opacity_slider"
                    )
                    IosHairlineDivider()
                    IosSliderRow(
                        label = "圓角弧度",
                        valueText = "${prefs.widgetCornerRadiusDp.toInt()} dp",
                        value = prefs.widgetCornerRadiusDp,
                        range = 4f..32f,
                        onValueChange = onWidgetCornerRadiusChange,
                        testTag = "detail_widget_radius_slider"
                    )
                    IosHairlineDivider()
                    IosColorDotsRow(
                        label = "主題顏色",
                        selected = prefs.widgetAccentColor,
                        onSelect = onWidgetAccentColorChange,
                        tagPrefix = "detail_widget_color"
                    )
                }
            }

            item {
                Text(
                    text = "使用說明：可透過上方按鈕直接固定「歌詞小工具」、「黑膠轉盤小工具」或「播放控制小工具」到桌面，或長按桌面空白處由系統小工具清單加入。切歌與換行皆會即時同步真實專輯封面與歌詞。",
                    style = MaterialTheme.typography.bodySmall,
                    color = IosSecondaryLabel,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

// ============================================================================================
// SHARED iOS-STYLE GROUPED SETTINGS PRIMITIVES
// ============================================================================================

@Composable
private fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    backTestTag: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag(backTestTag)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回首頁",
                    tint = Color.White
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = Color.White
            )
        }
        if (trailing != null) {
            Box(modifier = Modifier.padding(end = 8.dp)) {
                trailing()
            }
        }
    }
}

@Composable
private fun IosSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = IosSecondaryLabel,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

@Composable
private fun IosSettingsGroupCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = IosGroupSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun IosHairlineDivider() {
    HorizontalDivider(
        color = IosDividerColor,
        thickness = 0.75.dp,
        modifier = Modifier.padding(start = 16.dp)
    )
}

@Composable
private fun IosToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = IosSecondaryLabel
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun <T> IosSegmentedRow(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    tagPrefix: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = Color.White
        )
        Spacer(modifier = Modifier.width(12.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = IosSegmentedBg
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEachIndexed { idx, opt ->
                    val isSelected = opt == selected
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) IosSegmentedActive else Color.Transparent)
                            .clickable { onSelect(opt) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("${tagPrefix}_$idx")
                    ) {
                        Text(
                            text = labelOf(opt),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.70f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IosChoicePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Color(0xFF0A84FF) else Color(0xFF2C2C2E),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun IosSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = IosSecondaryLabel
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color(0xFF0A84FF),
                inactiveTrackColor = Color(0xFF3A3A3C)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun IosColorDotsRow(
    label: String,
    selected: WidgetAccentColor,
    onSelect: (WidgetAccentColor) -> Unit,
    tagPrefix: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = Color.White
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetAccentColor.entries.forEach { accent ->
                val isSelected = accent == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(accent.colorHex))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(accent) }
                        .testTag("${tagPrefix}_${accent.name.lowercase()}")
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = accent.label,
                            tint = if (accent == WidgetAccentColor.CHARCOAL) Color.White else Color.Black,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
