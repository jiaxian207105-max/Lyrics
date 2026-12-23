package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricLine
import com.example.data.model.LyricSyllable

private fun isCjkToken(text: String): Boolean {
    return text.any { ch ->
        val code = ch.code
        code in 0x2E80..0x9FFF || code in 0xAC00..0xD7AF || code in 0xF900..0xFAFF || code in 0x3040..0x30FF
    }
}

private data class LyricWordUnit(
    val syllables: List<LyricSyllable>,
    val text: String,
    val trailingSpace: Boolean
)

/**
 * Groups consecutive timed syllable spans into unbreakable word units:
 * - Breaks immediately when [LyricSyllable.spaceAfter] is true (rendering a real space after the unit).
 * - Keeps multi-syllable Latin/word spans (e.g., "feel" + "s") in ONE unbreakable unit so they never
 *   split across lines mid-word.
 * - Allows CJK tokens to wrap naturally with zero extra space between adjacent characters.
 */
private fun buildWordUnits(syllables: List<LyricSyllable>): List<LyricWordUnit> {
    if (syllables.isEmpty()) return emptyList()
    val units = mutableListOf<LyricWordUnit>()
    val current = mutableListOf<LyricSyllable>()

    fun flush(trailingSpace: Boolean) {
        if (current.isEmpty()) return
        val combined = current.joinToString("") { it.text }
        units.add(
            LyricWordUnit(
                syllables = current.toList(),
                text = combined,
                trailingSpace = trailingSpace
            )
        )
        current.clear()
    }

    for (i in syllables.indices) {
        val syl = syllables[i]
        val isCjk = isCjkToken(syl.text)
        if (isCjk) {
            // Flush any preceding Latin word before CJK token
            flush(trailingSpace = false)
            current.add(syl)
            flush(trailingSpace = syl.spaceAfter && i < syllables.lastIndex)
        } else {
            current.add(syl)
            if (syl.spaceAfter || i == syllables.lastIndex) {
                flush(trailingSpace = syl.spaceAfter && i < syllables.lastIndex)
            }
        }
    }
    flush(trailingSpace = false)
    return units
}

/**
 * Apple Music-style fluid word-by-word karaoke lyric renderer:
 * - Renders each word as an unbreakable unit inside a FlowRow so words never glue together
 *   and multi-syllable words (like "feel" + "s") never break mid-word across lines.
 * - Honors [LyricSyllable.spaceAfter] strictly: outputs a real space only when spaceAfter=true.
 * - Keeps active line bright even when paused right at the start of the line.
 * - Sweeps a crisp horizontal wipe smoothly across every syllable in the Draw Phase (60/120Hz).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SyllableGlowText(
    line: LyricLine,
    effectivePositionMs: Long,
    chineseMode: ChineseConversionMode,
    activeColor: Color,
    upcomingColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    wordByWordEnabled: Boolean = true,
    isPlaying: Boolean = false,
    hdrGlowIntensity: Float = 0f,
    nextLineStartMs: Long? = null
) {
    // Strict PDF rule:
    // - NEVER synthesize fake word timestamps by evenly distributing line duration!
    // - For word/syllable lyrics, convert EACH token individually via OpenCC (s2twp/tw2sp)
    //   keeping its exact startMs/endMs and spaceAfter so highlight boundaries never drift.
    val convertedSyllables = remember(line.syllables, chineseMode, wordByWordEnabled) {
        if (!wordByWordEnabled || line.syllables.isEmpty()) {
            emptyList()
        } else {
            line.syllables.map { syl ->
                syl.copy(text = ChineseConverter.convert(syl.text, chineseMode))
            }
        }
    }

    val fullText = remember(convertedSyllables, line.text, chineseMode) {
        if (convertedSyllables.isNotEmpty()) {
            buildString {
                convertedSyllables.forEachIndexed { idx, s ->
                    append(s.text)
                    if (s.spaceAfter && idx < convertedSyllables.lastIndex) append(' ')
                }
            }
        } else {
            ChineseConverter.convert(line.text, chineseMode)
        }
    }

    val activeTextStyle = style

    // Strict line-synced rendering: uniform whole-line activeColor with NO partial wipe/cursor/highlight mask!
    if (convertedSyllables.isEmpty()) {
        Text(
            text = fullText,
            style = activeTextStyle,
            color = activeColor,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
        return
    }

    val wordUnits = remember(convertedSyllables) { buildWordUnits(convertedSyllables) }

    // Pure draw-phase vsync position clock: runs at native 60/90/120Hz without recomposing text
    val displayPosMs = remember(line.startMs, convertedSyllables) {
        mutableLongStateOf(effectivePositionMs)
    }
    val latestEnginePos by rememberUpdatedState(effectivePositionMs)

    LaunchedEffect(isPlaying, line.startMs, convertedSyllables) {
        if (!isPlaying) {
            displayPosMs.longValue = latestEnginePos
            return@LaunchedEffect
        }
        var lastObservedEnginePos = latestEnginePos
        var anchorPosMs = latestEnginePos
        var anchorFrameNanos = withFrameNanos { it }
        displayPosMs.longValue = anchorPosMs

        while (true) {
            val frameNanos = withFrameNanos { it }
            val incoming = latestEnginePos
            val extrapolated = anchorPosMs + ((frameNanos - anchorFrameNanos) / 1_000_000L)
            if (incoming != lastObservedEnginePos) {
                lastObservedEnginePos = incoming
                if (kotlin.math.abs(incoming - extrapolated) > 55L) {
                    anchorPosMs = incoming
                    anchorFrameNanos = frameNanos
                    displayPosMs.longValue = incoming
                } else {
                    displayPosMs.longValue = extrapolated
                }
            } else {
                displayPosMs.longValue = extrapolated
            }
        }
    }

    if (!isPlaying) {
        displayPosMs.longValue = effectivePositionMs
    }

    val firstSylStartMs = convertedSyllables.first().startMs
    // When paused before the first syllable begins, keep the active line bright (not grayed out)
    val highlightWholeLineWhilePaused = !isPlaying && effectivePositionMs <= firstSylStartMs

    val rowArrangement = when (textAlign) {
        TextAlign.Center -> Arrangement.Center
        TextAlign.End, TextAlign.Right -> Arrangement.End
        else -> Arrangement.Start
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val spaceChar = remember(style, textMeasurer) {
        val w = textMeasurer.measure(" ", style = style).size.width
        with(density) { w.toDp() }
    }

    FlowRow(
        horizontalArrangement = rowArrangement,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
    ) {
        wordUnits.forEach { unit ->
            val unitText = if (unit.trailingSpace) "${unit.text} " else unit.text
            if (highlightWholeLineWhilePaused) {
                Text(
                    text = unitText,
                    style = activeTextStyle,
                    color = activeColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible
                )
            } else {
                WordUnitGlowText(
                    unitText = unitText,
                    coreSyllables = unit.syllables,
                    coreTextLen = unit.text.length,
                    displayPosMs = displayPosMs,
                    activeColor = activeColor,
                    upcomingColor = upcomingColor,
                    style = activeTextStyle,
                    trailingSpaceWidthDp = if (unit.trailingSpace) spaceChar else 0.dp
                )
            }
        }
    }
}

@Composable
private fun WordUnitGlowText(
    unitText: String,
    coreSyllables: List<LyricSyllable>,
    coreTextLen: Int,
    displayPosMs: androidx.compose.runtime.MutableLongState,
    activeColor: Color,
    upcomingColor: Color,
    style: TextStyle,
    trailingSpaceWidthDp: Dp
) {
    val syllableRanges = remember(coreSyllables, coreTextLen) {
        var cursor = 0
        coreSyllables.mapIndexed { index, s ->
            val start = cursor.coerceAtMost(coreTextLen)
            val end = if (index == coreSyllables.lastIndex) {
                coreTextLen
            } else {
                (cursor + s.text.length).coerceAtMost(coreTextLen)
            }
            cursor = end
            Triple(start, end, s)
        }
    }

    var textLayout by remember(unitText, style) { mutableStateOf<TextLayoutResult?>(null) }

    Box {
        Text(
            text = unitText,
            style = style,
            color = upcomingColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible
        )
        Text(
            text = unitText,
            style = style,
            color = activeColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            onTextLayout = { textLayout = it },
            modifier = Modifier
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val layout = textLayout ?: return@drawWithContent
                    if (coreTextLen <= 0) return@drawWithContent

                    val renderPosMs = displayPosMs.longValue
                    val firstStart = coreSyllables.first().startMs
                    val lastEnd = coreSyllables.last().endMs

                    when {
                        renderPosMs >= lastEnd -> return@drawWithContent
                        renderPosMs <= firstStart -> {
                            drawRect(
                                color = Color.Transparent,
                                topLeft = Offset.Zero,
                                size = Size(size.width, size.height),
                                blendMode = BlendMode.DstIn
                            )
                        }
                        else -> {
                            var continuousCharPos = 0f
                            var foundActive = false
                            for (entry in syllableRanges) {
                                val (startIdx, endIdx, syl) = entry
                                when {
                                    renderPosMs >= syl.endMs -> {
                                        continuousCharPos = endIdx.toFloat()
                                    }
                                    renderPosMs <= syl.startMs -> {
                                        if (!foundActive) continuousCharPos = startIdx.toFloat()
                                        break
                                    }
                                    else -> {
                                        val span = (syl.endMs - syl.startMs).coerceAtLeast(1L)
                                        val p = ((renderPosMs - syl.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                                        continuousCharPos = startIdx + (endIdx - startIdx).coerceAtLeast(1) * p
                                        foundActive = true
                                        break
                                    }
                                }
                            }
                            val maxIdx = (coreTextLen - 1).coerceAtLeast(0)
                            val safeIdx = continuousCharPos.toInt().coerceIn(0, maxIdx)
                            val frac = (continuousCharPos - safeIdx.toFloat()).coerceIn(0f, 1f)
                            val box = layout.getBoundingBox(safeIdx)
                            val wipeX = box.left + (box.right - box.left) * frac

                            val featherPx = 3.5.dp.toPx()
                            val maskStart = (wipeX - featherPx * 0.45f).coerceAtLeast(0f)
                            val maskEnd = (wipeX + featherPx * 0.55f).coerceAtLeast(maskStart + 1f)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.White, Color.Transparent),
                                    startX = maskStart,
                                    endX = maskEnd
                                ),
                                topLeft = Offset.Zero,
                                size = Size(size.width, size.height),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
                }
        )
    }
}

/**
 * Single music-note visual placeholder shown during song Intros (前奏), Interludes (間奏),
 * and Outros so the display does not prematurely jump to the next lyric line.
 */
@Composable
fun InstrumentalMusicNote(
    isPlaying: Boolean,
    tint: Color,
    iconSize: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "instrumental_note_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "note_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.68f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "note_alpha"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = "音樂前奏或間奏",
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .scale(if (isPlaying) pulseScale else 1f)
                .alpha(if (isPlaying) pulseAlpha else 0.75f)
        )
    }
}

fun formatMillis(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = safeSec / 60L
    val seconds = safeSec % 60L
    return "%02d:%02d".format(minutes, seconds)
}
