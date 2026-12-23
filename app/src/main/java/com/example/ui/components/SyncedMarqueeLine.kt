package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricLine
import com.example.data.model.WidgetTextAlign
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Pure edge-fade rule for horizontally scrolling single-line text:
 * - Not overflowing (`!isOverflowing` or `maxScrollPx <= 1f`) -> `(false, false)` (no fade)
 * - Resting at the start (`offsetPx <= 1f`) -> `(false, true)` (head crisp, right edge fades)
 * - Scrolling through the middle (`offsetPx > 1f && offsetPx < maxScrollPx - 1f`) -> `(true, true)` (both edges fade)
 * - Reached the end (`offsetPx >= maxScrollPx - 1f`) -> `(true, false)` (head fades cleanly, tail fully revealed & unclipped with no fade)
 */
fun computeMarqueeEdgeFade(
    isOverflowing: Boolean,
    offsetPx: Float,
    maxScrollPx: Float
): Pair<Boolean, Boolean> {
    if (!isOverflowing || maxScrollPx <= 1f) return false to false
    return when {
        offsetPx <= 1f -> false to true
        offsetPx >= maxScrollPx - 1f -> true to false
        else -> true to true
    }
}

/**
 * Single-line synchronized marquee lyric renderer for Picture-in-Picture / floating lyric bars:
 * - Never truncates overflowing text with an ellipsis ("...").
 * - Smoothly scrolls horizontally in lockstep with [line.startMs]..[line.endMs] and syllable timing
 *   so the currently sung word stays inside the visible viewport and the end of the line is fully
 *   revealed before the line transitions.
 * - Brief hold at start and end of the line; resets cleanly when the line changes.
 * - Pauses scrolling immediately when [isPlaying] is false and recalculates cleanly on seek.
 * - Honors [WidgetTextAlign] (LEFT / CENTER / RIGHT) identically for both fitting and scrolling text.
 */
@Composable
fun SyncedMarqueeLyricLine(
    line: LyricLine,
    effectivePositionMs: Long,
    chineseMode: ChineseConversionMode,
    activeColor: Color,
    upcomingColor: Color,
    style: TextStyle,
    textAlign: WidgetTextAlign,
    wordByWordEnabled: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    overrideText: String? = null
) {
    val convertedSyllables = remember(line.syllables, chineseMode, wordByWordEnabled, overrideText) {
        if (overrideText != null || !wordByWordEnabled || line.syllables.isEmpty()) {
            emptyList()
        } else {
            line.syllables.map { syl ->
                syl.copy(text = ChineseConverter.convert(syl.text, chineseMode))
            }
        }
    }

    val fullText = remember(overrideText, convertedSyllables, line.text, chineseMode) {
        when {
            overrideText != null -> overrideText
            convertedSyllables.isNotEmpty() -> buildString {
                convertedSyllables.forEachIndexed { idx, s ->
                    append(s.text)
                    if (s.spaceAfter && idx < convertedSyllables.lastIndex) append(' ')
                }
            }
            else -> ChineseConverter.convert(line.text, chineseMode)
        }
    }

    val syllableRanges = remember(convertedSyllables, fullText) {
        var cursor = 0
        val maxLen = fullText.length
        convertedSyllables.mapIndexed { index, s ->
            val start = cursor.coerceAtMost(maxLen)
            val end = if (index == convertedSyllables.lastIndex) {
                maxLen
            } else {
                (cursor + s.text.length).coerceAtMost(maxLen)
            }
            cursor = (end + if (s.spaceAfter && index < convertedSyllables.lastIndex) 1 else 0).coerceAtMost(maxLen)
            Triple(start, end, s)
        }
    }

    // Pure draw-phase vsync position clock so scrolling and word fill move in lockstep at 60/120Hz
    val displayPosMs = remember(line.startMs, fullText) {
        mutableLongStateOf(effectivePositionMs)
    }
    val latestEnginePos by rememberUpdatedState(effectivePositionMs)

    LaunchedEffect(isPlaying, line.startMs, fullText) {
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
                if (abs(incoming - extrapolated) > 55L) {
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

    val density = LocalDensity.current
    val tailClearancePx = with(density) { 2.dp.toPx() }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    var textLayout by remember(fullText, style) { mutableStateOf<TextLayoutResult?>(null) }

    val textWidthPx = textLayout?.size?.width?.toFloat() ?: 0f
    val isOverflowing = containerWidthPx > 0f && textWidthPx > containerWidthPx + 1f

    val boxAlignment = when {
        isOverflowing -> Alignment.CenterStart
        textAlign == WidgetTextAlign.CENTER -> Alignment.Center
        textAlign == WidgetTextAlign.RIGHT -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    fun computeWipeX(renderPosMs: Long, layout: TextLayoutResult): Float {
        if (syllableRanges.isEmpty() || fullText.isEmpty()) return 0f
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
        val maxIdx = (fullText.length - 1).coerceAtLeast(0)
        val safeIdx = continuousCharPos.toInt().coerceIn(0, maxIdx)
        val frac = (continuousCharPos - safeIdx.toFloat()).coerceIn(0f, 1f)
        val box = layout.getBoundingBox(safeIdx)
        return (box.left + (box.right - box.left) * frac).coerceIn(0f, layout.size.width.toFloat())
    }

    fun computeScrollOffsetPx(renderPosMs: Long, layout: TextLayoutResult?): Float {
        if (layout == null || containerWidthPx <= 0f) return 0f
        val measuredWidth = layout.size.width.toFloat()
        val rawOverflowPx = (measuredWidth - containerWidthPx).coerceAtLeast(0f)
        if (rawOverflowPx <= 1f) return 0f
        val overflowPx = rawOverflowPx + tailClearancePx

        val durationMs = (line.endMs - line.startMs).coerceAtLeast(600L)
        val holdStartMs = (durationMs * 0.10f).toLong().coerceIn(180L, 600L)
        val holdEndMs = (durationMs * 0.15f).toLong().coerceIn(240L, 800L)
        val scrollWindowMs = (durationMs - holdStartMs - holdEndMs).coerceAtLeast(150L)

        // Base time-synced progress with start/end holds
        val timeProgress = ((renderPosMs - line.startMs - holdStartMs).toFloat() / scrollWindowMs.toFloat())
            .coerceIn(0f, 1f)

        val timeTargetPx = when (textAlign) {
            WidgetTextAlign.LEFT -> overflowPx * timeProgress
            WidgetTextAlign.CENTER -> {
                // Smoothly travel from left edge -> centered phrasing -> tail flush right
                val eased = if (timeProgress < 0.5f) {
                    2f * timeProgress * timeProgress
                } else {
                    1f - ((-2f * timeProgress + 2f) * (-2f * timeProgress + 2f)) / 2f
                }
                overflowPx * eased
            }
            WidgetTextAlign.RIGHT -> {
                // Reach right-aligned tail slightly earlier so the phrase settles cleanly at the right edge
                val rightProgress = ((renderPosMs - line.startMs - (holdStartMs * 0.6f).toLong()).toFloat() /
                    (scrollWindowMs * 0.90f).coerceAtLeast(150f)).coerceIn(0f, 1f)
                overflowPx * rightProgress
            }
        }

        if (syllableRanges.isEmpty()) {
            return timeTargetPx.coerceIn(0f, overflowPx)
        }

        // For word-by-word lines, lock horizontal scroll to keep the currently sung word visible
        val wipeX = computeWipeX(renderPosMs, layout)
        val leadFraction = when (textAlign) {
            WidgetTextAlign.LEFT -> 0.42f
            WidgetTextAlign.CENTER -> 0.50f
            WidgetTextAlign.RIGHT -> 0.68f
        }
        val wordFollowPx = (wipeX - containerWidthPx * leadFraction).coerceIn(0f, overflowPx)

        // Guarantee the tail is completely visible before the line ends
        val tailLockPx = if (timeProgress >= 0.96f) overflowPx else maxOf(wordFollowPx, timeTargetPx * 0.35f)
        return tailLockPx.coerceIn(0f, overflowPx)
    }

    Box(
        contentAlignment = boxAlignment,
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .then(
                if (isOverflowing) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val measuredWidth = textLayout?.size?.width?.toFloat() ?: 0f
                            val rawOverflow = (measuredWidth - containerWidthPx).coerceAtLeast(0f)
                            val maxScrollPx = if (rawOverflow > 1f) rawOverflow + tailClearancePx else 0f
                            val offsetPx = computeScrollOffsetPx(displayPosMs.longValue, textLayout)
                            val (fadeLeft, fadeRight) = computeMarqueeEdgeFade(
                                isOverflowing = isOverflowing,
                                offsetPx = offsetPx,
                                maxScrollPx = maxScrollPx
                            )
                            val edgePx = 14.dp.toPx().coerceAtMost(size.width * 0.14f)
                            if (edgePx > 1f) {
                                if (fadeLeft) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, Color.White),
                                            startX = 0f,
                                            endX = edgePx
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(edgePx, size.height),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                                if (fadeRight) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.White, Color.Transparent),
                                            startX = size.width - edgePx,
                                            endX = size.width
                                        ),
                                        topLeft = Offset(size.width - edgePx, 0f),
                                        size = Size(edgePx, size.height),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        val scrollLayerModifier = Modifier
            .wrapContentWidth(align = Alignment.Start, unbounded = true)
            .graphicsLayer {
                val offsetPx = computeScrollOffsetPx(displayPosMs.longValue, textLayout)
                translationX = -offsetPx
            }

        val highlightWholeLineWhilePaused = !isPlaying &&
            convertedSyllables.isNotEmpty() &&
            effectivePositionMs <= convertedSyllables.first().startMs

        if (convertedSyllables.isEmpty() || highlightWholeLineWhilePaused) {
            Text(
                text = fullText,
                style = style,
                color = activeColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                onTextLayout = { textLayout = it },
                modifier = scrollLayerModifier
            )
        } else {
            Box(modifier = scrollLayerModifier) {
                Text(
                    text = fullText,
                    style = style,
                    color = upcomingColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible
                )
                Text(
                    text = fullText,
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
                            if (fullText.isEmpty()) return@drawWithContent
                            val wipeX = computeWipeX(displayPosMs.longValue, layout)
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
                )
            }
        }
    }
}

/**
 * Reusable single-line marquee text with exact edge-fade behavior:
 * - Fits container: stationary, no fade.
 * - Resting at start: right edge fades only (head crisp).
 * - Scrolling through middle: both left and right edges fade.
 * - Reached end: left edge fades cleanly, tail completely clear & unclipped with NO right fade, holds [endHoldMs].
 * - When [seamlessLoop] is true, after holding at the end it seamlessly scrolls a second copy in from the right
 *   and loops infinitely with zero abrupt jump back.
 */
@Composable
fun EdgeFadingMarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: WidgetTextAlign = WidgetTextAlign.LEFT,
    fadeEdgeDp: Dp = 14.dp,
    speedDpPerSec: Float = 36f,
    startHoldMs: Long = 1_400L,
    endHoldMs: Long = 1_600L,
    seamlessLoop: Boolean = false,
    loopGapDp: Dp = 48.dp
) {
    val density = LocalDensity.current
    val tailClearancePx = with(density) { 2.dp.toPx() }
    val gapPx = with(density) { loopGapDp.toPx() }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    var textLayout by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }

    val textWidthPx = textLayout?.size?.width?.toFloat() ?: 0f
    val rawOverflowPx = (textWidthPx - containerWidthPx).coerceAtLeast(0f)
    val isOverflowing = containerWidthPx > 0f && rawOverflowPx > 1f
    val maxScrollPx = if (isOverflowing) rawOverflowPx + tailClearancePx else 0f
    val cycleSpanPx = if (isOverflowing && seamlessLoop) textWidthPx + gapPx else maxScrollPx

    val scrollOffsetPx = remember(text) { mutableFloatStateOf(0f) }

    LaunchedEffect(text, isOverflowing, maxScrollPx, cycleSpanPx, speedDpPerSec, startHoldMs, endHoldMs, seamlessLoop) {
        scrollOffsetPx.floatValue = 0f
        if (!isOverflowing || maxScrollPx <= 1f) return@LaunchedEffect
        val speedPxPerSec = with(density) { speedDpPerSec.dp.toPx() }.coerceAtLeast(18f)
        while (true) {
            // Phase 1: hold at start (offset = 0, head crisp, right fades)
            scrollOffsetPx.floatValue = 0f
            delay(startHoldMs)

            // Phase 2: scroll smoothly until tail is fully revealed at right edge
            var lastNanos = withFrameNanos { it }
            while (scrollOffsetPx.floatValue < maxScrollPx) {
                val nowNanos = withFrameNanos { it }
                val dtSec = ((nowNanos - lastNanos).coerceAtLeast(0L)) / 1_000_000_000f
                lastNanos = nowNanos
                scrollOffsetPx.floatValue = (scrollOffsetPx.floatValue + speedPxPerSec * dtSec)
                    .coerceAtMost(maxScrollPx)
            }
            scrollOffsetPx.floatValue = maxScrollPx

            // Phase 3: hold cleanly at the tail (fadeLeft=true, fadeRight=false, tail 100% crisp)
            delay(endHoldMs)

            if (seamlessLoop) {
                // Phase 4: continue scrolling seamlessly so copy #2 enters from the right and lands at x = 0
                lastNanos = withFrameNanos { it }
                while (scrollOffsetPx.floatValue < cycleSpanPx) {
                    val nowNanos = withFrameNanos { it }
                    val dtSec = ((nowNanos - lastNanos).coerceAtLeast(0L)) / 1_000_000_000f
                    lastNanos = nowNanos
                    scrollOffsetPx.floatValue = (scrollOffsetPx.floatValue + speedPxPerSec * dtSec)
                        .coerceAtMost(cycleSpanPx)
                }
                scrollOffsetPx.floatValue = 0f
            }
        }
    }

    val boxAlignment = when {
        isOverflowing -> Alignment.CenterStart
        textAlign == WidgetTextAlign.CENTER -> Alignment.Center
        textAlign == WidgetTextAlign.RIGHT -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    Box(
        contentAlignment = boxAlignment,
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .then(
                if (isOverflowing) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val currentOffset = scrollOffsetPx.floatValue
                            val (fadeLeft, fadeRight) = if (seamlessLoop && currentOffset > maxScrollPx + 1f) {
                                // During seamless wrap-in, both outgoing tail and incoming head smoothly cross edges
                                true to true
                            } else {
                                computeMarqueeEdgeFade(
                                    isOverflowing = isOverflowing,
                                    offsetPx = currentOffset.coerceAtMost(maxScrollPx),
                                    maxScrollPx = maxScrollPx
                                )
                            }
                            val edgePx = fadeEdgeDp.toPx().coerceAtMost(size.width * 0.16f)
                            if (edgePx > 1f) {
                                if (fadeLeft) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, Color.White),
                                            startX = 0f,
                                            endX = edgePx
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(edgePx, size.height),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                                if (fadeRight) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.White, Color.Transparent),
                                            startX = size.width - edgePx,
                                            endX = size.width
                                        ),
                                        topLeft = Offset(size.width - edgePx, 0f),
                                        size = Size(edgePx, size.height),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            onTextLayout = { textLayout = it },
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .graphicsLayer {
                    translationX = if (isOverflowing) -scrollOffsetPx.floatValue else 0f
                }
        )
        if (isOverflowing && seamlessLoop && textWidthPx > 1f) {
            Text(
                text = text,
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                modifier = Modifier
                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                    .graphicsLayer {
                        translationX = cycleSpanPx - scrollOffsetPx.floatValue
                    }
            )
        }
    }
}

