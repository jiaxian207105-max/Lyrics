package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.WidgetTextAlign
import com.example.engine.LyricsPlaybackState
import com.example.ui.components.AppleMusicIosClassicBackground
import com.example.ui.components.InstrumentalMusicNote
import com.example.ui.components.SyllableGlowText
import com.example.ui.components.SyncedMarqueeLyricLine
import com.example.ui.theme.rememberLyricFontFamily

/**
 * Multi-style Picture-in-Picture floating lyrics view:
 * - FLOATING_BAR: clean horizontal floating lyric strip
 * - COMPACT_CARD: rounded card with album cover thumbnail, title & lyric
 * - VINYL_CARD: spinning vinyl disc with cover center + synchronized lyric
 * - FULL_LYRICS_CARD: vertical ambient card showing previous, active & optional second line
 *
 * Supports adjustable font size, corner radius, background dim/opacity, and second-line mode
 * (NONE / NEXT_LINE / TRANSLATION — hides blank translation without reserving empty space).
 */
@Composable
fun PipLyricsScreen(
    state: LyricsPlaybackState,
    beatEnergy: Float = 0f,
    modifier: Modifier = Modifier
) {
    val prefs = state.preferences
    val accentColor = Color(prefs.pipAccentColor.colorHex)
    val upcomingColor = accentColor.copy(alpha = 0.42f)
    val textAlign = when (prefs.pipTextAlign) {
        WidgetTextAlign.LEFT -> TextAlign.Start
        WidgetTextAlign.CENTER -> TextAlign.Center
        WidgetTextAlign.RIGHT -> TextAlign.End
    }
    val horizontalAlignment = when (prefs.pipTextAlign) {
        WidgetTextAlign.LEFT -> Alignment.Start
        WidgetTextAlign.CENTER -> Alignment.CenterHorizontally
        WidgetTextAlign.RIGHT -> Alignment.End
    }
    val wordEnabled = prefs.wordByWordEnabled && prefs.pipWordByWord
    val preferredFontSize = prefs.pipFontSizeSp.coerceIn(14f, 28f)
    val cornerRadius = prefs.pipCornerRadiusDp.coerceIn(0f, 32f).dp
    val cornerShape = RoundedCornerShape(cornerRadius)
    val dimAlpha = prefs.pipBgDimOpacity.coerceIn(0f, 0.85f)
    val lyricFontFamily = rememberLyricFontFamily(prefs)
    val lyricFontWeight = remember(prefs.stageFontWeightValue) {
        FontWeight(prefs.stageFontWeightValue.coerceIn(400, 900))
    }
    val lyricLetterSpacing = prefs.stageLetterSpacingEm.em

    // Back-compat: if user only flipped pipShowTranslation in older config, treat as TRANSLATION
    val effectiveSecondLineMode = when (prefs.pipSecondLineMode) {
        PipSecondLineMode.NONE -> if (prefs.pipShowTranslation) PipSecondLineMode.TRANSLATION else PipSecondLineMode.NONE
        else -> prefs.pipSecondLineMode
    }

    val coverImg = remember(state.coverVersion, state.coverArtBitmap) {
        state.coverArtBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clip(cornerShape)
            .background(Color(0xFF0A0B12))
            .testTag("pip_lyrics_container"),
        contentAlignment = Alignment.Center
    ) {
        val boxMaxHeight = maxHeight
        val widthCapSp = (maxWidth.value / 13.5f).coerceIn(11f, preferredFontSize)
        val heightCapSp = (boxMaxHeight.value / 4.8f).coerceIn(11f, preferredFontSize)
        val fontSize = minOf(preferredFontSize, widthCapSp, heightCapSp)
        val lineHeight = (fontSize * 1.28f).sp
        val horizontalPad = (maxWidth * 0.055f).coerceIn(10.dp, 20.dp)
        val verticalPad = (maxHeight * 0.075f).coerceIn(6.dp, 16.dp)
        val thumbSize = (minOf(maxWidth, maxHeight) * 0.60f).coerceIn(36.dp, 88.dp)

        if (prefs.pipShowBackground) {
            AppleMusicIosClassicBackground(
                coverBitmap = state.coverArtBitmap,
                coverVersion = state.coverVersion,
                isPlaying = state.isPlaying,
                isCompactPip = true,
                beatEnergy = beatEnergy,
                pulseIntensity = prefs.audioPulseIntensity,
                backgroundStyle = prefs.stageBackgroundStyle,
                modifier = Modifier.fillMaxSize()
            )
        } else if (prefs.pipStyleMode == PipStyleMode.VINYL_CARD) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF141118), Color(0xFF231820), Color(0xFF111218))
                        )
                    )
            )
        }

        // Subtle user-tunable dim layer (respects transparency slider)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = dimAlpha))
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = cornerShape
                )
        )

        val currentLine = state.document?.lines?.getOrNull(state.currentLineIndex)
        val nextLineText = state.document?.lines?.getOrNull(state.currentLineIndex + 1)
            ?.text
            ?.takeIf { it.isNotBlank() && it != "♪" }
            ?.let { ChineseConverter.convert(it, prefs.chineseMode) }
        val prevLineText = state.document?.lines?.getOrNull(state.currentLineIndex - 1)
            ?.text
            ?.takeIf { it.isNotBlank() && it != "♪" }
            ?.let { ChineseConverter.convert(it, prefs.chineseMode) }
        val translationText = currentLine?.translation
            ?.takeIf { it.isNotBlank() }
            ?.let { ChineseConverter.convert(it, prefs.chineseMode) }

        val resolvedSecondLine = when (effectiveSecondLineMode) {
            PipSecondLineMode.NONE -> null
            PipSecondLineMode.NEXT_LINE -> nextLineText
            PipSecondLineMode.TRANSLATION -> translationText // Hide if absent (zero blank space!)
        }

        val activeContent: @Composable (Modifier, TextAlign, Alignment.Horizontal, Int) -> Unit =
            { contentModifier, align, hAlign, maxActiveLines ->
                AnimatedContent(
                    targetState = state.currentLineIndex,
                    transitionSpec = {
                        (slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(tween(220)))
                            .togetherWith(slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(160)))
                    },
                    label = "pip_lyric_transition",
                    modifier = contentModifier
                ) { lineIndex ->
                    val line = state.document?.lines?.getOrNull(lineIndex)
                    val showInstrumental = line?.isInstrumental == true || state.isCurrentInstrumental

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = when (hAlign) {
                            Alignment.Start -> Alignment.CenterStart
                            Alignment.End -> Alignment.CenterEnd
                            else -> Alignment.Center
                        }
                    ) {
                        if (showInstrumental) {
                            InstrumentalMusicNote(
                                isPlaying = state.isPlaying,
                                tint = accentColor,
                                iconSize = (fontSize * 1.45f).dp
                            )
                        } else if (line != null) {
                            Column(
                                horizontalAlignment = hAlign,
                                verticalArrangement = if (resolvedSecondLine != null) Arrangement.spacedBy(2.dp) else Arrangement.Top,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (maxActiveLines == 1 || prefs.pipStyleMode != PipStyleMode.FULL_LYRICS_CARD) {
                                    SyncedMarqueeLyricLine(
                                        line = line,
                                        effectivePositionMs = state.effectivePositionMs,
                                        chineseMode = prefs.chineseMode,
                                        activeColor = accentColor,
                                        upcomingColor = upcomingColor,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = lyricFontFamily,
                                            fontSize = fontSize.sp,
                                            lineHeight = lineHeight,
                                            fontWeight = lyricFontWeight,
                                            letterSpacing = lyricLetterSpacing
                                        ),
                                        textAlign = prefs.pipTextAlign,
                                        wordByWordEnabled = wordEnabled,
                                        isPlaying = state.isPlaying,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    val nextStartMs = state.document?.lines?.getOrNull(lineIndex + 1)?.startMs
                                    SyllableGlowText(
                                        line = line,
                                        effectivePositionMs = state.effectivePositionMs,
                                        chineseMode = prefs.chineseMode,
                                        activeColor = accentColor,
                                        upcomingColor = upcomingColor,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = lyricFontFamily,
                                            fontSize = fontSize.sp,
                                            lineHeight = lineHeight,
                                            fontWeight = lyricFontWeight,
                                            letterSpacing = lyricLetterSpacing
                                        ),
                                        textAlign = align,
                                        maxLines = maxActiveLines,
                                        wordByWordEnabled = wordEnabled,
                                        isPlaying = state.isPlaying,
                                        hdrGlowIntensity = prefs.hdrGlowIntensity,
                                        nextLineStartMs = nextStartMs,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (resolvedSecondLine != null) {
                                    SyncedMarqueeLyricLine(
                                        line = line,
                                        effectivePositionMs = state.effectivePositionMs,
                                        chineseMode = prefs.chineseMode,
                                        activeColor = accentColor.copy(alpha = 0.68f),
                                        upcomingColor = accentColor.copy(alpha = 0.68f),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = lyricFontFamily,
                                            fontSize = (fontSize * 0.66f).coerceIn(10f, 15f).sp,
                                            lineHeight = (fontSize * 0.86f).coerceIn(12f, 19f).sp,
                                            fontWeight = lyricFontWeight,
                                            letterSpacing = lyricLetterSpacing
                                        ),
                                        textAlign = prefs.pipTextAlign,
                                        wordByWordEnabled = false,
                                        isPlaying = state.isPlaying,
                                        overrideText = resolvedSecondLine,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = state.displayCurrentLine,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = lyricFontFamily,
                                    fontSize = fontSize.sp,
                                    lineHeight = lineHeight,
                                    fontWeight = lyricFontWeight,
                                    letterSpacing = lyricLetterSpacing
                                ),
                                color = accentColor,
                                textAlign = align,
                                maxLines = maxActiveLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

        when (prefs.pipStyleMode) {
            PipStyleMode.FLOATING_BAR -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                        .testTag("pip_style_floating_bar")
                ) {
                    activeContent(
                        Modifier.fillMaxWidth(),
                        textAlign,
                        horizontalAlignment,
                        1
                    )
                }
            }

            PipStyleMode.COMPACT_CARD -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                        .testTag("pip_style_compact_card")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(thumbSize)
                            .clip(RoundedCornerShape((prefs.pipCornerRadiusDp * 0.55f).coerceIn(6f, 16f).dp))
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        if (coverImg != null) {
                            Image(
                                bitmap = coverImg,
                                contentDescription = state.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(thumbSize * 0.48f)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = horizontalAlignment,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${state.displayTitle} · ${state.displayArtist}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = (fontSize * 0.56f).coerceIn(9f, 12f).sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accentColor.copy(alpha = 0.68f),
                            textAlign = textAlign,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        activeContent(
                            Modifier.fillMaxWidth(),
                            textAlign,
                            horizontalAlignment,
                            1
                        )
                    }
                }
            }

            PipStyleMode.VINYL_CARD -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                        .testTag("pip_style_vinyl_card")
                ) {
                    SpinningVinylDisc(
                        coverBitmap = coverImg,
                        isPlaying = state.isPlaying,
                        size = thumbSize
                    )

                    Column(
                        horizontalAlignment = horizontalAlignment,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = state.displayTitle,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = (fontSize * 0.54f).coerceIn(9f, 12f).sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accentColor.copy(alpha = 0.62f),
                            textAlign = textAlign,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        activeContent(
                            Modifier.fillMaxWidth(),
                            textAlign,
                            horizontalAlignment,
                            1
                        )
                    }
                }
            }

            PipStyleMode.FULL_LYRICS_CARD -> {
                Column(
                    horizontalAlignment = horizontalAlignment,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val fadePx = 14.dp.toPx().coerceAtMost(size.height * 0.18f)
                            if (fadePx > 1f) {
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
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                        .testTag("pip_style_full_lyrics_card")
                ) {
                    if (prevLineText != null && boxMaxHeight >= 96.dp) {
                        Text(
                            text = prevLineText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = lyricFontFamily,
                                fontSize = (fontSize * 0.64f).coerceIn(10f, 14f).sp,
                                fontWeight = lyricFontWeight,
                                letterSpacing = lyricLetterSpacing
                            ),
                            color = accentColor.copy(alpha = 0.34f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 3.dp)
                        )
                    }

                    activeContent(
                        Modifier.fillMaxWidth(),
                        textAlign,
                        horizontalAlignment,
                        if (resolvedSecondLine != null) 2 else 3
                    )

                    // Show an extra preview line below only when space allows and it wasn't already shown as second line
                    if (boxMaxHeight >= 118.dp && effectiveSecondLineMode != PipSecondLineMode.NEXT_LINE && nextLineText != null) {
                        Text(
                            text = nextLineText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = lyricFontFamily,
                                fontSize = (fontSize * 0.64f).coerceIn(10f, 14f).sp,
                                fontWeight = lyricFontWeight,
                                letterSpacing = lyricLetterSpacing
                            ),
                            color = accentColor.copy(alpha = 0.34f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpinningVinylDisc(
    coverBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    isPlaying: Boolean,
    size: Dp
) {
    val transition = rememberInfiniteTransition(label = "pip_vinyl_spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pip_vinyl_angle"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                rotationZ = if (isPlaying) angle else 0f
            }
            .clip(CircleShape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1F1F24), Color(0xFF0A0A0D), Color(0xFF19191E)),
                    radius = r
                )
            )
            // Subtle vinyl grooves
            listOf(0.88f, 0.78f, 0.68f).forEach { frac ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = r * frac,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            // Specular highlight arc
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = -55f,
                sweepAngle = 45f,
                useCenter = false,
                style = Stroke(width = r * 0.18f)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.50f)
                .clip(CircleShape)
                .background(Color(0xFF2B2330))
                .border(1.5.dp, Color(0xFFFFE6CC).copy(alpha = 0.35f), CircleShape)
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
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(size * 0.24f)
                )
            }
            Box(
                modifier = Modifier
                    .size(size * 0.11f)
                    .clip(CircleShape)
                    .background(Color(0xFF0B0B0F))
            )
        }
    }
}
