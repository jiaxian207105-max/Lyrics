package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.LyricLine
import com.example.data.model.StageBackgroundStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * 5-color album palette extracted directly from the cover bitmap for flowing blobs.
 */
private data class FlowingAlbumPalette(
    val baseDeep: Color,
    val color1: Color, // dominant
    val color2: Color, // vibrant highlight
    val color3: Color, // complementary / muted
    val color4: Color, // secondary accent
    val shadowAnchor: Color
)

private fun buildReactiveColorFilter(
    saturation: Float,
    brightness: Float,
    contrast: Float = 1.12f
): ColorFilter {
    val satMatrix = ColorMatrix().apply { setToSaturation(saturation) }
    val scale = contrast * brightness
    val translate = (-0.5f * contrast + 0.5f) * 255f
    val bcMatrix = ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    satMatrix.timesAssign(bcMatrix)
    return ColorFilter.colorMatrix(satMatrix)
}

private data class LyricBeatGrid(
    val bpm: Float,
    val beatPeriodMs: Float,
    val offsetMs: Long
)

private fun deriveBeatGridFromLyrics(lines: List<LyricLine>): LyricBeatGrid {
    val vocalLines = lines.filter { !it.isInstrumental && !it.isInfoLine && it.startMs >= 0L }
    if (vocalLines.isEmpty()) {
        return LyricBeatGrid(bpm = 104f, beatPeriodMs = 60_000f / 104f, offsetMs = 0L)
    }
    val offsetMs = vocalLines.first().startMs
    val intervals = mutableListOf<Long>()

    for (line in vocalLines.take(40)) {
        val syls = line.syllables
        if (syls.size >= 3) {
            for (i in 1 until syls.size) {
                val d = syls[i].startMs - syls[i - 1].startMs
                if (d in 350L..900L) intervals.add(d)
            }
        }
    }
    if (intervals.size < 6) {
        for (i in 1 until vocalLines.size.coerceAtMost(40)) {
            var d = vocalLines[i].startMs - vocalLines[i - 1].startMs
            if (d <= 0L) continue
            while (d > 820L) d /= 2L
            if (d in 400L..820L) intervals.add(d)
        }
    }

    val periodMs = if (intervals.isNotEmpty()) {
        val sorted = intervals.sorted()
        sorted[sorted.size / 2].toFloat().coerceIn(422f, 769f)
    } else {
        60_000f / 104f
    }
    return LyricBeatGrid(
        bpm = (60_000f / periodMs).coerceIn(78f, 142f),
        beatPeriodMs = periodMs,
        offsetMs = offsetMs
    )
}

private fun computeSectionEnergy(lines: List<LyricLine>, positionMs: Long): Float {
    if (lines.isEmpty()) return 0.55f
    val windowStart = positionMs - 4_000L
    val windowEnd = positionMs + 4_000L
    var charWeight = 0f
    var activeLineCount = 0
    var inInstrumental = false
    for (line in lines) {
        if (positionMs in line.startMs..line.endMs && line.isInstrumental) {
            inInstrumental = true
        }
        if (line.isInstrumental || line.isInfoLine) continue
        if (line.endMs < windowStart || line.startMs > windowEnd) continue
        activeLineCount++
        charWeight += if (line.syllables.isNotEmpty()) {
            line.syllables.size * 1.15f
        } else {
            line.text.length.toFloat()
        }
    }
    if (inInstrumental && activeLineCount <= 1) return 0.24f
    val normalized = ((charWeight - 10f) / 60f).coerceIn(0f, 1f)
    val lineBoost = ((activeLineCount - 1) * 0.08f).coerceIn(0f, 0.24f)
    return (0.28f + normalized * 0.62f + lineBoost).coerceIn(0.24f, 1.0f)
}

private fun isSystemReducedMotionEnabled(context: android.content.Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale <= 0.01f
    }.getOrDefault(false)
}

/**
 * Flowing 4-blob album atmosphere strictly matching the PDF specification (Pages 5–7):
 * - Bottom blurred album cover ONLY as subtle texture (max opacity 0.35).
 * - Extracts 4–5 rich colors from the cover bitmap with 800ms crossfade on track change.
 * - Renders 4 large radial gradient color blobs (radius 45%–75% of screen width), each orbiting
 *   continuously on Lissajous / sin-cos paths with distinct periods (~9s, 13s, 17s, 23s) so
 *   positions, radii, and opacities visibly shift across 0s / 5s / 10s.
 * - Applies heavy blur (60–90dp on API 31+) with Screen / Overlay / Softlight blending.
 * - Dark scrim (35%–55%) keeps warm-white lyrics sharp without washing colors gray.
 * - Beats smoothly amplify scale, opacity, brightness, saturation, radial glow (0.18->0.45),
 *   and breathing vignette (0.52->0.24) without ever teleporting blobs.
 * - GPU-composited 60fps; respects system reduced motion.
 */
@Composable
fun AppleMusicIosClassicBackground(
    coverBitmap: Bitmap?,
    coverVersion: Int,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    isCompactPip: Boolean = false,
    beatEnergy: Float = 0f,
    beatValue: Float = beatEnergy,
    bassEnergy: Float = beatEnergy,
    pulseEnabled: Boolean = true,
    pulseIntensity: Float = 0.70f,
    flowStrength: Float = 0.78f,
    hasLiveMicSignal: Boolean = false,
    playbackPositionMs: Long = 0L,
    lyricLines: List<LyricLine> = emptyList(),
    trackKey: String = "",
    backgroundStyle: StageBackgroundStyle = StageBackgroundStyle.APPLE_MUSIC,
    isTransitioning: Boolean = false,
    onBeatValueUpdated: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isSystemReducedMotionEnabled(context) }
    val isLowEndDevice = remember(context) {
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        (am?.isLowRamDevice == true) || Runtime.getRuntime().availableProcessors() <= 4
    }

    val extracted = remember(coverVersion, coverBitmap) {
        extractAlbumFiveColorPalette(coverBitmap)
    }

    val latestCoverImage = remember(coverVersion, coverBitmap) {
        coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }?.let { src ->
            runCatching {
                val targetDim = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 128 else 24
                Bitmap.createScaledBitmap(src, targetDim, targetDim, true).asImageBitmap()
            }.getOrNull()
        }
    }

    var prevCoverImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var currentCoverImage by remember { mutableStateOf<ImageBitmap?>(latestCoverImage) }
    val crossfade = remember { Animatable(1f) }

    LaunchedEffect(latestCoverImage) {
        if (latestCoverImage != currentCoverImage) {
            prevCoverImage = currentCoverImage
            currentCoverImage = latestCoverImage
            if (reducedMotion) {
                crossfade.snapTo(1f)
            } else {
                crossfade.snapTo(0f)
                crossfade.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
                )
            }
            prevCoverImage = null
        }
    }

    val colorSpec = tween<Color>(durationMillis = if (reducedMotion) 0 else 800, easing = FastOutSlowInEasing)
    val baseColor by animateColorAsState(extracted.baseDeep, colorSpec, label = "album_base")
    val blobColor1 by animateColorAsState(extracted.color1, colorSpec, label = "album_blob_1")
    val blobColor2 by animateColorAsState(extracted.color2, colorSpec, label = "album_blob_2")
    val blobColor3 by animateColorAsState(extracted.color3, colorSpec, label = "album_blob_3")
    val blobColor4 by animateColorAsState(extracted.color4, colorSpec, label = "album_blob_4")
    val shadowColor by animateColorAsState(extracted.shadowAnchor, colorSpec, label = "album_shadow")

    val beatGrid = remember(trackKey, lyricLines.size, lyricLines.firstOrNull()?.startMs) {
        deriveBeatGridFromLyrics(lyricLines)
    }

    val intensity = if (reducedMotion || !pulseEnabled) 0f else pulseIntensity.coerceIn(0f, 1f)
    val effectiveFlow = if (reducedMotion) 0f else flowStrength.coerceIn(0f, 1f)

    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestPosMs by rememberUpdatedState(playbackPositionMs)
    val latestLines by rememberUpdatedState(lyricLines)
    val latestGrid by rememberUpdatedState(beatGrid)
    val latestLiveAudio by rememberUpdatedState(hasLiveMicSignal)
    val latestAudioBeat by rememberUpdatedState(beatValue)
    val latestAudioBass by rememberUpdatedState(bassEnergy)
    val latestIntensity by rememberUpdatedState(intensity)
    val latestFlow by rememberUpdatedState(effectiveFlow)
    val latestTransitioning by rememberUpdatedState(isTransitioning)
    val latestBeatCallback by rememberUpdatedState(onBeatValueUpdated)

    val smoothBeatState = remember { mutableFloatStateOf(0f) }
    val smoothBassState = remember { mutableFloatStateOf(0f) }
    val flowTimeSecState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(trackKey, reducedMotion) {
        smoothBeatState.floatValue = 0f
        smoothBassState.floatValue = 0f
        if (reducedMotion) return@LaunchedEffect

        var lastFrameNanos = withFrameNanos { it }
        var lastObservedPosMs = latestPosMs
        var anchorPosMs = latestPosMs
        var anchorNanos = lastFrameNanos
        var lastBeatIndex = Long.MIN_VALUE
        var lastGridTriggerNanos = 0L
        var beatHoldUntilNanos = 0L
        var heldBeatStrength = 0f
        var currBeat = 0f
        var currBass = 0f
        var flowTimeSec = 0f
        var lastReportedBeat = -1f
        var lastReportNanos = 0L

        while (true) {
            val frameNanos = withFrameNanos { it }
            val dtMs = ((frameNanos - lastFrameNanos) / 1_000_000f).coerceIn(1f, 64f)
            val dtSec = dtMs / 1000f
            lastFrameNanos = frameNanos

            val activeFlow = latestFlow
            val activeIntensity = latestIntensity

            if (!latestIsPlaying) {
                // Keep ultra-slow ambient drift (or pause neatly) while settling beat envelope to zero
                val releaseAlpha = 1f - exp(-dtMs / 180f)
                currBeat += (0f - currBeat) * releaseAlpha
                currBass += (0f - currBass) * releaseAlpha
                heldBeatStrength = 0f
                beatHoldUntilNanos = 0L
                val settled = if (currBeat < 0.002f) 0f else currBeat
                smoothBeatState.floatValue = settled
                smoothBassState.floatValue = if (currBass < 0.002f) 0f else currBass
                if (latestBeatCallback != null && kotlin.math.abs(settled - lastReportedBeat) > 0.02f) {
                    lastReportedBeat = settled
                    lastReportNanos = frameNanos
                    latestBeatCallback?.invoke(settled)
                }
                anchorPosMs = latestPosMs
                anchorNanos = frameNanos
                lastObservedPosMs = latestPosMs
                lastBeatIndex = Long.MIN_VALUE
                continue
            }

            // Continuous smooth flow clock (never jumps on beats, only advances smoothly in time)
            if (activeFlow > 0.005f) {
                flowTimeSec += dtSec * (0.45f + activeFlow * 0.85f)
                flowTimeSecState.floatValue = flowTimeSec
            }

            if (activeIntensity <= 0.001f) {
                val releaseAlpha = 1f - exp(-dtMs / 180f)
                currBeat += (0f - currBeat) * releaseAlpha
                currBass += (0f - currBass) * releaseAlpha
                smoothBeatState.floatValue = if (currBeat < 0.002f) 0f else currBeat
                smoothBassState.floatValue = if (currBass < 0.002f) 0f else currBass
                continue
            }

            // Detect seek jump and reset beat phase cleanly
            val incomingPos = latestPosMs
            if (incomingPos != lastObservedPosMs) {
                val expectedPos = anchorPosMs + ((frameNanos - anchorNanos) / 1_000_000L)
                if (abs(incomingPos - expectedPos) > 1_200L) {
                    lastBeatIndex = Long.MIN_VALUE
                    heldBeatStrength = 0f
                    beatHoldUntilNanos = 0L
                    currBeat *= 0.15f
                }
                lastObservedPosMs = incomingPos
                anchorPosMs = incomingPos
                anchorNanos = frameNanos
            }
            val livePosMs = anchorPosMs + ((frameNanos - anchorNanos) / 1_000_000L)

            val targetBeat: Float
            val targetBass: Float

            if (latestLiveAudio) {
                targetBeat = latestAudioBeat.coerceIn(0f, 1f)
                targetBass = latestAudioBass.coerceIn(0f, 1f)
            } else {
                val grid = latestGrid
                val sectionEnergy = computeSectionEnergy(latestLines, livePosMs)
                val period = grid.beatPeriodMs.coerceAtLeast(350f)
                val rawBeats = (livePosMs - grid.offsetMs).toDouble() / period.toDouble()
                val beatIndex = kotlin.math.floor(rawBeats).toLong()
                val beatPhase = (rawBeats - beatIndex.toDouble()).toFloat().coerceIn(0f, 1f)

                if (beatIndex != lastBeatIndex) {
                    val cooldownReady = ((frameNanos - lastGridTriggerNanos) / 1_000_000L) >= 180L
                    if (cooldownReady) {
                        lastGridTriggerNanos = frameNanos
                        beatHoldUntilNanos = frameNanos + 120_000_000L
                        val modBeat = ((beatIndex % 4L) + 4L) % 4L
                        val barAccent = when (modBeat) {
                            0L -> 1.0f
                            2L -> 0.90f
                            else -> 0.72f
                        }
                        heldBeatStrength = (barAccent * (0.34f + sectionEnergy * 0.72f)).coerceIn(0.42f, 1f)
                    }
                    lastBeatIndex = beatIndex
                }

                targetBeat = if (frameNanos <= beatHoldUntilNanos) heldBeatStrength else 0f
                val pulseWave = ((cos(beatPhase * 2.0 * PI) + 1.0) * 0.5).toFloat()
                targetBass = (sectionEnergy * (0.32f + pulseWave * 0.62f) + targetBeat * 0.36f).coerceIn(0f, 1f)
            }

            // Asymmetric smoothing: attack = 70ms, release = 260ms
            val beatAlpha = if (targetBeat > currBeat) 1f - exp(-dtMs / 70f) else 1f - exp(-dtMs / 260f)
            val bassAlpha = if (targetBass > currBass) 1f - exp(-dtMs / 70f) else 1f - exp(-dtMs / 260f)
            currBeat += (targetBeat - currBeat) * beatAlpha
            currBass += (targetBass - currBass) * bassAlpha

            val clampedBeat = currBeat.coerceIn(0f, 1f)
            smoothBeatState.floatValue = clampedBeat
            smoothBassState.floatValue = currBass.coerceIn(0f, 1f)
            if (latestBeatCallback != null &&
                ((frameNanos - lastReportNanos) >= 110_000_000L || kotlin.math.abs(clampedBeat - lastReportedBeat) >= 0.08f)
            ) {
                lastReportedBeat = clampedBeat
                lastReportNanos = frameNanos
                latestBeatCallback?.invoke(clampedBeat)
            }
        }
    }

    // Calm frosted-matte color filter (no harsh neon saturation, no dark-brown/black scrim)
    val quantizedSatBri by remember(intensity, backgroundStyle) {
        derivedStateOf {
            when (backgroundStyle) {
                StageBackgroundStyle.COVER_BLUR -> Pair(0.76f, 0.90f)
                StageBackgroundStyle.APPLE_MUSIC -> {
                    val effBeat = if (latestTransitioning) 0f else (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                    val rawSat = 0.78f + effBeat * 0.08f
                    val rawBri = 0.88f + effBeat * 0.05f
                    Pair(((rawSat * 10f).toInt() / 10f).coerceIn(0.76f, 0.88f), ((rawBri * 10f).toInt() / 10f).coerceIn(0.86f, 0.95f))
                }
                StageBackgroundStyle.RHYTHM_PULSE -> {
                    if (latestTransitioning) {
                        Pair(0.84f, 0.90f)
                    } else {
                        val effBeat = (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                        val effBass = (smoothBassState.floatValue * intensity).coerceIn(0f, 1f)
                        val rawSat = 0.82f + (effBass * 0.45f + effBeat * 0.55f).coerceIn(0f, 1f) * 0.24f
                        val rawBri = 0.88f + (effBeat * 0.78f + effBass * 0.22f).coerceIn(0f, 1f) * 0.14f
                        val qSat = ((rawSat * 10f).toInt() / 10f).coerceIn(0.80f, 1.08f)
                        val qBri = ((rawBri * 10f).toInt() / 10f).coerceIn(0.86f, 1.04f)
                        Pair(qSat, qBri)
                    }
                }
            }
        }
    }
    val reactiveFilter = remember(quantizedSatBri) {
        buildReactiveColorFilter(
            saturation = quantizedSatBri.first,
            brightness = quantizedSatBri.second,
            contrast = 0.96f
        )
    }

    val fadeIn = crossfade.value.coerceIn(0f, 1f)
    val fadeOut = 1f - fadeIn
    val coverBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val radius = when (backgroundStyle) {
            StageBackgroundStyle.COVER_BLUR -> when {
                isCompactPip -> 28.dp
                isLowEndDevice -> 38.dp
                else -> 58.dp
            }
            else -> when {
                isCompactPip -> 38.dp
                isLowEndDevice -> 50.dp
                else -> 82.dp
            }
        }
        Modifier.blur(radius)
    } else {
        Modifier
    }
    val blobBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val radius = when {
            isCompactPip -> 34.dp
            isLowEndDevice -> 48.dp
            else -> 76.dp
        }
        Modifier.blur(radius)
    } else {
        Modifier
    }

    val coverLayerMaxAlpha = when (backgroundStyle) {
        StageBackgroundStyle.COVER_BLUR -> 0.82f
        StageBackgroundStyle.APPLE_MUSIC -> 0.30f
        StageBackgroundStyle.RHYTHM_PULSE -> 0.36f
    }
    val hasCover = currentCoverImage != null || prevCoverImage != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
    ) {
        // Layer 1: Gaussian-blurred album cover base (strongest in COVER_BLUR, subtle anchor in APPLE_MUSIC / RHYTHM_PULSE)
        prevCoverImage?.takeIf { fadeOut > 0.01f }?.let { oldBmp ->
            Image(
                bitmap = oldBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = reactiveFilter,
                alpha = (fadeOut * coverLayerMaxAlpha).coerceAtMost(coverLayerMaxAlpha),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val effBeat = if (backgroundStyle == StageBackgroundStyle.RHYTHM_PULSE) {
                            (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val s = 1.10f + effBeat * 0.08f
                        scaleX = s
                        scaleY = s
                    }
                    .then(coverBlurMod)
            )
        }
        currentCoverImage?.takeIf { fadeIn > 0.01f }?.let { newBmp ->
            Image(
                bitmap = newBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = reactiveFilter,
                alpha = (fadeIn * coverLayerMaxAlpha).coerceAtMost(coverLayerMaxAlpha),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val effBeat = if (backgroundStyle == StageBackgroundStyle.RHYTHM_PULSE) {
                            (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val s = 1.10f + effBeat * 0.08f
                        scaleX = s
                        scaleY = s
                    }
                    .then(coverBlurMod)
            )
        }

        // Layer 2: Mode-specific color rendering
        when (backgroundStyle) {
            StageBackgroundStyle.COVER_BLUR -> {
                // Soft frosted-matte gradient veil over the blurred album cover (no harsh blobs, no black scrim)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                blobColor1.copy(alpha = if (hasCover) 0.34f else 0.48f),
                                baseColor.copy(alpha = if (hasCover) 0.24f else 0.42f),
                                shadowColor.copy(alpha = if (hasCover) 0.36f else 0.56f)
                            )
                        )
                    )
                    // Subtle frosted mist top-left highlight matching calm gray-blue-green frosted aesthetic
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobColor2.copy(alpha = if (hasCover) 0.22f else 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.28f, h * 0.22f),
                            radius = maxOf(w, h) * 0.68f
                        ),
                        center = Offset(w * 0.28f, h * 0.22f),
                        radius = maxOf(w, h) * 0.68f,
                        blendMode = BlendMode.Softlight
                    )
                }
            }

            StageBackgroundStyle.APPLE_MUSIC,
            StageBackgroundStyle.RHYTHM_PULSE -> {
                val isRhythmMode = backgroundStyle == StageBackgroundStyle.RHYTHM_PULSE
                // 4 LARGE soft frosted-matte flowing radial color blobs on Lissajous paths
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val effBeat = (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                            val effBass = (smoothBassState.floatValue * intensity).coerceIn(0f, 1f)
                            val meshScale = if (isRhythmMode) {
                                1f + effBeat * 0.14f + effBass * 0.06f
                            } else {
                                1f + effBeat * 0.025f
                            }
                            scaleX = meshScale
                            scaleY = meshScale
                        }
                        .then(blobBlurMod)
                ) {
                    val w = size.width
                    val h = size.height
                    val t = flowTimeSecState.floatValue
                    val effBeat = (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)
                    val effBass = (smoothBassState.floatValue * intensity).coerceIn(0f, 1f)
                    val beatScale = if (isRhythmMode) {
                        1f + effBeat * 0.38f + effBass * 0.16f
                    } else {
                        1f + effBeat * 0.05f
                    }
                    val alphaBoost = if (isRhythmMode) {
                        (effBeat * 0.34f + effBass * 0.16f).coerceAtMost(0.42f)
                    } else {
                        (effBeat * 0.06f).coerceAtMost(0.08f)
                    }

                    val twoPi = (2.0 * PI).toFloat()
                    val omega1 = twoPi / 9f
                    val omega2 = twoPi / 13f
                    val omega3 = twoPi / 17f
                    val omega4 = twoPi / 23f

                    // Blob 1 (dominant frosted tone)
                    val b1x = w * (0.30f + 0.28f * sin(t * omega1))
                    val b1y = h * (0.28f + 0.24f * cos(t * omega1 * 1.15f + 0.6f))
                    val b1r = w * (0.62f + 0.12f * sin(t * omega2 * 0.8f)).coerceIn(0.48f, 0.78f) * beatScale
                    val b1a = (0.50f + 0.14f * cos(t * omega1) + alphaBoost).coerceIn(0.28f, 0.82f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobColor1.copy(alpha = b1a),
                                blobColor1.copy(alpha = b1a * 0.48f),
                                Color.Transparent
                            ),
                            center = Offset(b1x, b1y),
                            radius = b1r
                        ),
                        center = Offset(b1x, b1y),
                        radius = b1r,
                        blendMode = BlendMode.Screen
                    )

                    // Blob 2 (soft accent tone)
                    val b2x = w * (0.72f + 0.26f * cos(t * omega2 + 1.2f))
                    val b2y = h * (0.36f + 0.28f * sin(t * omega2 * 0.9f + 2.1f))
                    val b2r = w * (0.58f + 0.14f * cos(t * omega3 + 0.5f)).coerceIn(0.46f, 0.76f) * beatScale
                    val b2a = (0.46f + 0.14f * sin(t * omega2 + 0.9f) + alphaBoost).coerceIn(0.24f, 0.80f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobColor2.copy(alpha = b2a),
                                blobColor2.copy(alpha = b2a * 0.44f),
                                Color.Transparent
                            ),
                            center = Offset(b2x, b2y),
                            radius = b2r
                        ),
                        center = Offset(b2x, b2y),
                        radius = b2r,
                        blendMode = BlendMode.Softlight
                    )

                    // Blob 3 (complementary muted tone)
                    val b3x = w * (0.62f - 0.30f * sin(t * omega3 + 2.7f))
                    val b3y = h * (0.74f + 0.22f * cos(t * omega3 * 1.25f + 0.4f))
                    val b3r = w * (0.64f + 0.11f * sin(t * omega4 + 1.7f)).coerceIn(0.48f, 0.78f) * beatScale
                    val b3a = (0.46f + 0.14f * cos(t * omega3 + 1.5f) + alphaBoost * 0.9f).coerceIn(0.24f, 0.78f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobColor3.copy(alpha = b3a),
                                blobColor3.copy(alpha = b3a * 0.42f),
                                Color.Transparent
                            ),
                            center = Offset(b3x, b3y),
                            radius = b3r
                        ),
                        center = Offset(b3x, b3y),
                        radius = b3r,
                        blendMode = BlendMode.Screen
                    )

                    // Blob 4 (secondary frosted mist)
                    val b4x = w * (0.24f + 0.28f * cos(t * omega4 + 3.4f))
                    val b4y = h * (0.78f - 0.26f * sin(t * omega4 * 1.1f + 1.1f))
                    val b4r = w * (0.58f + 0.15f * cos(t * omega1 * 0.7f + 2.0f)).coerceIn(0.46f, 0.76f) * beatScale
                    val b4a = (0.44f + 0.14f * sin(t * omega4 + 0.3f) + alphaBoost * 0.85f).coerceIn(0.22f, 0.76f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobColor4.copy(alpha = b4a),
                                shadowColor.copy(alpha = b4a * 0.40f),
                                Color.Transparent
                            ),
                            center = Offset(b4x, b4y),
                            radius = b4r
                        ),
                        center = Offset(b4x, b4y),
                        radius = b4r,
                        blendMode = BlendMode.Softlight
                    )
                }

                // Layer 3: Frosted matte diffusion veil + beat-driven glow (stronger in RHYTHM_PULSE)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val maxDim = maxOf(w, h)
                    val effectiveBeat = (smoothBeatState.floatValue * intensity).coerceIn(0f, 1f)

                    if (isRhythmMode) {
                        val glowAlpha = (0.14f + effectiveBeat * 0.38f).coerceIn(0.14f, 0.52f)
                        val glowCenter = Offset(w * 0.38f, h * 0.30f)
                        val glowRadius = maxDim * (0.46f + effectiveBeat * 0.34f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    blobColor2.copy(alpha = glowAlpha),
                                    blobColor1.copy(alpha = glowAlpha * 0.48f),
                                    Color.Transparent
                                ),
                                center = glowCenter,
                                radius = glowRadius
                            ),
                            center = glowCenter,
                            radius = glowRadius,
                            blendMode = BlendMode.Screen
                        )
                        // Secondary counter-pulse at lower-right for noticeable rhythm breathing
                        val lowerAlpha = (0.08f + effectiveBeat * 0.28f).coerceIn(0.08f, 0.36f)
                        val lowerCenter = Offset(w * 0.74f, h * 0.76f)
                        val lowerRadius = maxDim * (0.38f + effectiveBeat * 0.26f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    blobColor3.copy(alpha = lowerAlpha),
                                    Color.Transparent
                                ),
                                center = lowerCenter,
                                radius = lowerRadius
                            ),
                            center = lowerCenter,
                            radius = lowerRadius,
                            blendMode = BlendMode.Screen
                        )
                    } else {
                        // Gentle frosted mist sheen for Apple Music style (keeps white lyrics ultra-legible, zero dark scrim)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    blobColor1.copy(alpha = 0.14f),
                                    Color.Transparent,
                                    shadowColor.copy(alpha = 0.18f)
                                )
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * Public cover-palette helper returning [baseDeep, dominant, vibrant, complementary, accent]
 * for WYSIWYG Home & Detail preview cards so they always reflect real album colors.
 */
fun extractCoverAccentColors(bitmap: Bitmap?): List<Color> {
    val p = extractAlbumFiveColorPalette(bitmap)
    return listOf(p.baseDeep, p.color1, p.color2, p.color3, p.color4)
}

/**
 * Extracts 4–5 rich, vivid non-gray colors from the album artwork for flowing radial blobs.
 */
private fun extractAlbumFiveColorPalette(bitmap: Bitmap?): FlowingAlbumPalette {
    val defaultPalette = FlowingAlbumPalette(
        baseDeep = Color(0xFF181A20),
        color1 = Color(0xFF23262E),
        color2 = Color(0xFF2E323C),
        color3 = Color(0xFF20232B),
        color4 = Color(0xFF353A46),
        shadowAnchor = Color(0xFF1B1E24)
    )
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
        return defaultPalette
    }

    return runCatching {
        val sample = Bitmap.createScaledBitmap(bitmap, 28, 28, true)
        val hsv = FloatArray(3)
        val binWeight = FloatArray(12)
        val binR = FloatArray(12)
        val binG = FloatArray(12)
        val binB = FloatArray(12)
        val binCount = IntArray(12)

        var bestVibrantScore = -1f
        var bestVibrantColor = AndroidColor.rgb(220, 68, 108)

        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        var totalCount = 0L

        for (y in 0 until sample.height) {
            for (x in 0 until sample.width) {
                val pixel = sample.getPixel(x, y)
                if (AndroidColor.alpha(pixel) < 120) continue
                val r = AndroidColor.red(pixel)
                val g = AndroidColor.green(pixel)
                val b = AndroidColor.blue(pixel)
                totalR += r
                totalG += g
                totalB += b
                totalCount++

                AndroidColor.colorToHSV(pixel, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                if (valB < 0.14f || (sat < 0.10f && valB > 0.90f)) continue

                val bin = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                val weight = 0.25f + sat * 1.45f + (1f - abs(valB - 0.56f)) * 0.5f
                binWeight[bin] += weight
                binR[bin] += r * weight
                binG[bin] += g * weight
                binB[bin] += b * weight
                binCount[bin]++

                val vibScore = sat * 2.2f - abs(valB - 0.62f) * 1.1f
                if (vibScore > bestVibrantScore) {
                    bestVibrantScore = vibScore
                    bestVibrantColor = pixel
                }
            }
        }

        val sortedBins = (0 until 12)
            .filter { binCount[it] > 0 }
            .sortedByDescending { binWeight[it] }

        fun avgOfBin(idx: Int): Int {
            val w = binWeight[idx].coerceAtLeast(1e-3f)
            return AndroidColor.rgb(
                (binR[idx] / w).toInt().coerceIn(0, 255),
                (binG[idx] / w).toInt().coerceIn(0, 255),
                (binB[idx] / w).toInt().coerceIn(0, 255)
            )
        }

        val fallbackAvg = if (totalCount > 0L) {
            AndroidColor.rgb((totalR / totalCount).toInt(), (totalG / totalCount).toInt(), (totalB / totalCount).toInt())
        } else {
            AndroidColor.rgb(120, 62, 168)
        }

        val rawDom = sortedBins.firstOrNull()?.let(::avgOfBin) ?: fallbackAvg
        val domBin = sortedBins.firstOrNull() ?: 0
        val rawThird = sortedBins.firstOrNull { bin ->
            minOf(abs(bin - domBin), 12 - abs(bin - domBin)) >= 2
        }?.let(::avgOfBin) ?: shiftHue(rawDom, 48f)
        val rawFourth = sortedBins.firstOrNull { bin ->
            minOf(abs(bin - domBin), 12 - abs(bin - domBin)) >= 4
        }?.let(::avgOfBin) ?: shiftHue(rawDom, -55f)

        // Soft frosted-matte palette: desaturated & gently diffused (like shallow gray-blue-green mist),
        // keeping album hue identity without harsh neon garishness or dark-brown/black mud.
        FlowingAlbumPalette(
            baseDeep = tuneColorFrosted(rawDom, satScale = 0.52f, minSat = 0.14f, maxSat = 0.38f, minVal = 0.30f, maxVal = 0.48f),
            color1 = tuneColorFrosted(rawDom, satScale = 0.58f, minSat = 0.16f, maxSat = 0.44f, minVal = 0.44f, maxVal = 0.64f),
            color2 = tuneColorFrosted(bestVibrantColor, satScale = 0.62f, minSat = 0.18f, maxSat = 0.48f, minVal = 0.48f, maxVal = 0.68f),
            color3 = tuneColorFrosted(rawThird, satScale = 0.54f, minSat = 0.14f, maxSat = 0.42f, minVal = 0.40f, maxVal = 0.60f),
            color4 = tuneColorFrosted(rawFourth, satScale = 0.50f, minSat = 0.14f, maxSat = 0.40f, minVal = 0.38f, maxVal = 0.58f),
            shadowAnchor = tuneColorFrosted(rawThird, satScale = 0.46f, minSat = 0.12f, maxSat = 0.34f, minVal = 0.26f, maxVal = 0.42f)
        )
    }.getOrDefault(defaultPalette)
}

private fun shiftHue(argb: Int, deltaDeg: Float): Int {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(argb, hsv)
    hsv[0] = (hsv[0] + deltaDeg + 360f) % 360f
    return AndroidColor.HSVToColor(hsv)
}

private fun tuneColorFrosted(
    argb: Int,
    satScale: Float,
    minSat: Float,
    maxSat: Float,
    minVal: Float,
    maxVal: Float
): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(argb, hsv)
    hsv[1] = (hsv[1] * satScale).coerceIn(minSat, maxSat)
    hsv[2] = hsv[2].coerceIn(minVal, maxVal)
    val base = AndroidColor.HSVToColor(hsv)
    // Gentle frosted mist blend (14% neutral soft fog) to avoid garish edges
    val fogR = 166
    val fogG = 178
    val fogB = 186
    val r = (AndroidColor.red(base) * 0.86f + fogR * 0.14f).toInt().coerceIn(0, 255)
    val g = (AndroidColor.green(base) * 0.86f + fogG * 0.14f).toInt().coerceIn(0, 255)
    val b = (AndroidColor.blue(base) * 0.86f + fogB * 0.14f).toInt().coerceIn(0, 255)
    return Color(AndroidColor.rgb(r, g, b))
}
