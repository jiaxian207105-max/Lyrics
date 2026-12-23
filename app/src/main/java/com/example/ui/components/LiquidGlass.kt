package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dual-layer specular Liquid Glass styling inspired by Sonify / iOS glassmorphism:
 * - Soft translucent frosted surface wash
 * - Outer diagonal specular glass stroke (bright top-left catchlight -> subtle bottom-right reflection)
 * - Inner delicate bevel rim for physical 3D glass thickness
 */
@Composable
fun Modifier.liquidGlassCard(
    shape: Shape,
    strength: Float = 0.65f,
    baseColor: Color = Color(0xFF0E101A),
    accentTint: Color = Color.White,
    cornerRadiusDp: Dp = 24.dp
): Modifier {
    val s = strength.coerceIn(0f, 1f)
    val bgAlpha = 0.24f + (1f - s) * 0.24f
    val topWhiteAlpha = 0.06f + s * 0.10f
    val outerTopLeft = 0.14f + s * 0.30f
    val outerMid = 0.05f + s * 0.10f
    val outerBottomRight = 0.08f + s * 0.16f
    val innerRimAlpha = 0.04f + s * 0.10f

    return this
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentTint.copy(alpha = topWhiteAlpha),
                    baseColor.copy(alpha = bgAlpha),
                    baseColor.copy(alpha = (bgAlpha + 0.08f).coerceAtMost(0.72f))
                )
            ),
            shape = shape
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = outerTopLeft),
                    accentTint.copy(alpha = outerMid),
                    Color.White.copy(alpha = outerBottomRight)
                )
            ),
            shape = shape
        )
        .drawWithContent {
            drawContent()
            if (s > 0.05f) {
                val inset = 1.25.dp.toPx()
                val radiusPx = (cornerRadiusDp.toPx() - inset).coerceAtLeast(0f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = innerRimAlpha),
                            Color.Transparent,
                            Color.White.copy(alpha = innerRimAlpha * 0.35f)
                        )
                    ),
                    topLeft = Offset(inset, inset),
                    size = Size(
                        (size.width - inset * 2f).coerceAtLeast(0f),
                        (size.height - inset * 2f).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }
        }
}

/**
 * Dual-layer top specular hairline & frosted wash for NavigationBar / NavigationRail.
 */
@Composable
fun Modifier.liquidGlassChrome(
    strength: Float = 0.65f,
    isVerticalRail: Boolean = false
): Modifier {
    val s = strength.coerceIn(0f, 1f)
    val baseAlpha = 0.18f + (1f - s) * 0.20f
    val sheenAlpha = 0.05f + s * 0.10f
    val rimAlpha = 0.12f + s * 0.24f

    return this
        .background(
            brush = if (isVerticalRail) {
                Brush.horizontalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = baseAlpha + 0.06f),
                        Color.White.copy(alpha = sheenAlpha)
                    )
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = sheenAlpha),
                        Color.Black.copy(alpha = baseAlpha + 0.08f)
                    )
                )
            }
        )
        .drawWithContent {
            drawContent()
            if (isVerticalRail) {
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = rimAlpha),
                            Color.White.copy(alpha = rimAlpha * 0.5f)
                        )
                    ),
                    start = Offset(size.width - 0.5.dp.toPx(), 0f),
                    end = Offset(size.width - 0.5.dp.toPx(), size.height),
                    strokeWidth = 1.dp.toPx()
                )
            } else {
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = rimAlpha * 0.4f),
                            Color.White.copy(alpha = rimAlpha),
                            Color.White.copy(alpha = rimAlpha * 0.4f)
                        )
                    ),
                    start = Offset(0f, 0.5.dp.toPx()),
                    end = Offset(size.width, 0.5.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }
}
