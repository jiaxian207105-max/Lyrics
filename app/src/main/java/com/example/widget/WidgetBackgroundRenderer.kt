package com.example.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.WidgetThemeStyle
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Renders crisp, borderless, rounded-corner Bitmap backgrounds for the Home Screen App Widget.
 * Using a real Bitmap via RemoteViews.setImageViewBitmap() ensures 100% reliable opacity,
 * gradients, rounded corners, and blurred album-art backgrounds across Samsung One UI and
 * all Android launchers (unlike setImageAlpha on XML GradientDrawables).
 */
object WidgetBackgroundRenderer {

    private val bgCacheLock = Any()
    private val bgLruCache = object : LinkedHashMap<String, Bitmap>(10, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 8
    }

    private fun getCachedBg(key: String): Bitmap? = synchronized(bgCacheLock) {
        bgLruCache[key]?.takeIf { !it.isRecycled }
    }

    private fun putCachedBg(key: String, bmp: Bitmap) = synchronized(bgCacheLock) {
        bgLruCache[key] = bmp
    }

    /**
     * Renders a per-instance widget background for one of the 4 instance theme colors:
     * COVER (blurred album art), DARK (deep tinted obsidian), PINK_YELLOW (vibrant coral-pink to gold),
     * or LIGHT (warm ivory card).
     */
    fun renderInstanceBackground(
        themeColor: WidgetInstanceThemeColor,
        cornerRadiusDp: Float,
        widthDp: Int,
        heightDp: Int,
        coverBitmap: Bitmap?,
        coverVersion: Int,
        bgDimOpacity: Float = 0.08f
    ): Bitmap {
        val safeW = widthDp.coerceIn(110, 480)
        val safeH = heightDp.coerceIn(44, 480)
        val scale = (360f / max(safeW, safeH).toFloat()).coerceIn(0.65f, 1.35f)
        val pxW = (safeW * scale).roundToInt().coerceIn(120, 420)
        val pxH = (safeH * scale).roundToInt().coerceIn(48, 420)
        val radiusPx = (cornerRadiusDp.coerceIn(0f, 36f) * scale).coerceAtMost(minOf(pxW, pxH) / 2f)
        val dimClamped = bgDimOpacity.coerceIn(0f, 0.72f)
        val validCover = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        val coverKey = if (validCover != null && themeColor == WidgetInstanceThemeColor.COVER) coverVersion else 0
        val cacheKey = "inst|${themeColor.name}|${cornerRadiusDp.roundToInt()}|${(dimClamped * 100).roundToInt()}|${pxW}x${pxH}|$coverKey"

        getCachedBg(cacheKey)?.let { return it }

        val out = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, pxW.toFloat(), pxH.toFloat())

        when (themeColor) {
            WidgetInstanceThemeColor.COVER -> {
                drawAlbumBlur(canvas, rect, radiusPx, 255, validCover, scrimFactor = dimClamped)
            }
            WidgetInstanceThemeColor.DARK -> {
                drawGradientCard(
                    canvas, rect, radiusPx, 248,
                    intArrayOf(
                        Color.parseColor("#131520"),
                        Color.parseColor("#1C1F2E"),
                        Color.parseColor("#11131B")
                    )
                )
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.85f, pxH * 0.18f, max(pxW, pxH) * 0.55f, Color.parseColor("#5C6BC0"), 42)
                if (dimClamped > 0.01f) {
                    val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((dimClamped * 165f).roundToInt().coerceIn(0, 180), 6, 8, 12)
                    }
                    canvas.drawRoundRect(rect, radiusPx, radiusPx, dimPaint)
                }
            }
            WidgetInstanceThemeColor.PINK_YELLOW -> {
                drawGradientCard(
                    canvas, rect, radiusPx, 255,
                    intArrayOf(
                        Color.parseColor("#E94E89"),
                        Color.parseColor("#F78E69"),
                        Color.parseColor("#F5C451")
                    )
                )
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.16f, pxH * 0.22f, max(pxW, pxH) * 0.62f, Color.parseColor("#FF4F93"), 95)
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.86f, pxH * 0.84f, max(pxW, pxH) * 0.58f, Color.parseColor("#FFE066"), 85)
                if (dimClamped > 0.01f) {
                    val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((dimClamped * 190f).roundToInt().coerceIn(0, 180), 10, 8, 14)
                    }
                    canvas.drawRoundRect(rect, radiusPx, radiusPx, dimPaint)
                }
            }
            WidgetInstanceThemeColor.LIGHT -> {
                drawGradientCard(
                    canvas, rect, radiusPx, 252,
                    intArrayOf(
                        Color.parseColor("#FCF9F4"),
                        Color.parseColor("#F4EEE4"),
                        Color.parseColor("#EAE2D6")
                    )
                )
                if (dimClamped > 0.01f) {
                    val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((dimClamped * 120f).roundToInt().coerceIn(0, 140), 28, 26, 24)
                    }
                    canvas.drawRoundRect(rect, radiusPx, radiusPx, dimPaint)
                }
            }
        }

        // Subtle inner glass hairline border for polished widget framing
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, scale * 1.1f)
            color = if (themeColor == WidgetInstanceThemeColor.LIGHT) {
                Color.argb(28, 24, 24, 27)
            } else {
                Color.argb(42, 255, 255, 255)
            }
        }
        val inset = borderPaint.strokeWidth * 0.5f
        canvas.drawRoundRect(
            RectF(inset, inset, pxW - inset, pxH - inset),
            (radiusPx - inset).coerceAtLeast(0f),
            (radiusPx - inset).coerceAtLeast(0f),
            borderPaint
        )

        putCachedBg(cacheKey, out)
        return out
    }

    fun renderBackground(
        theme: WidgetThemeStyle,
        opacity: Float,
        cornerRadiusDp: Float,
        widthDp: Int,
        heightDp: Int,
        coverBitmap: Bitmap?,
        coverVersion: Int
    ): Bitmap? {
        if (theme == WidgetThemeStyle.TRANSPARENT || opacity <= 0.02f) return null

        val safeW = widthDp.coerceIn(110, 460)
        val safeH = heightDp.coerceIn(44, 460)
        val scale = (360f / max(safeW, safeH).toFloat()).coerceIn(0.65f, 1.35f)
        val pxW = (safeW * scale).roundToInt().coerceIn(120, 420)
        val pxH = (safeH * scale).roundToInt().coerceIn(48, 420)
        val radiusPx = (cornerRadiusDp.coerceIn(0f, 36f) * scale).coerceAtMost(minOf(pxW, pxH) / 2f)
        val alphaInt = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val opacityBucket = (opacity * 40f).roundToInt()
        val validCover = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        val coverKey = if (validCover != null) coverVersion else 0
        val cacheKey = "${theme.name}|$opacityBucket|${cornerRadiusDp.roundToInt()}|${pxW}x${pxH}|$coverKey"

        getCachedBg(cacheKey)?.let { return it }

        val out = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, pxW.toFloat(), pxH.toFloat())

        when (theme) {
            WidgetThemeStyle.ALBUM_BLUR -> drawAlbumBlur(canvas, rect, radiusPx, alphaInt, coverBitmap)
            WidgetThemeStyle.DARK_GLASS -> {
                if (validCover != null) {
                    drawAlbumBlur(canvas, rect, radiusPx, alphaInt, validCover, scrimFactor = 0.28f)
                } else {
                    drawGradientCard(
                        canvas, rect, radiusPx, alphaInt,
                        intArrayOf(Color.parseColor("#111422"), Color.parseColor("#1B2036"), Color.parseColor("#15192B"))
                    )
                }
            }
            WidgetThemeStyle.NEON_STAGE -> {
                if (validCover != null) {
                    drawAlbumBlur(canvas, rect, radiusPx, alphaInt, validCover, scrimFactor = 0.24f)
                } else {
                    drawGradientCard(
                        canvas, rect, radiusPx, alphaInt,
                        intArrayOf(Color.parseColor("#1C1538"), Color.parseColor("#351B3E"), Color.parseColor("#472034"))
                    )
                }
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.82f, pxH * 0.2f, max(pxW, pxH) * 0.65f, Color.parseColor("#FF7A59"), (alphaInt * 0.24f).toInt())
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.18f, pxH * 0.85f, max(pxW, pxH) * 0.6f, Color.parseColor("#6D8BFF"), (alphaInt * 0.22f).toInt())
            }
            WidgetThemeStyle.OCEAN_MIST -> {
                if (validCover != null) {
                    drawAlbumBlur(canvas, rect, radiusPx, alphaInt, validCover, scrimFactor = 0.24f)
                } else {
                    drawGradientCard(
                        canvas, rect, radiusPx, alphaInt,
                        intArrayOf(Color.parseColor("#0D1B2A"), Color.parseColor("#13314A"), Color.parseColor("#154858"))
                    )
                }
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.78f, pxH * 0.25f, max(pxW, pxH) * 0.6f, Color.parseColor("#38BDF8"), (alphaInt * 0.22f).toInt())
                drawSoftOrb(canvas, rect, radiusPx, pxW * 0.22f, pxH * 0.8f, max(pxW, pxH) * 0.55f, Color.parseColor("#2DD4BF"), (alphaInt * 0.18f).toInt())
            }
            WidgetThemeStyle.WARM_LIGHT -> drawGradientCard(
                canvas, rect, radiusPx, alphaInt,
                intArrayOf(Color.parseColor("#FCF9F4"), Color.parseColor("#F4EFE6"), Color.parseColor("#ECE5DA"))
            )
            WidgetThemeStyle.VINYL_CARD -> {
                if (validCover != null) {
                    drawAlbumBlur(canvas, rect, radiusPx, alphaInt, validCover, scrimFactor = 0.20f)
                } else {
                    drawGradientCard(
                        canvas, rect, radiusPx, alphaInt,
                        intArrayOf(Color.parseColor("#161C2E"), Color.parseColor("#232B45"), Color.parseColor("#141928"))
                    )
                }
            }
            WidgetThemeStyle.TRANSPARENT -> return null
        }

        putCachedBg(cacheKey, out)
        return out
    }

    /**
     * Renders either a rounded-corner album cover thumbnail or a studio-grade rotating vinyl disc
     * with 16 fine micro-grooves, anisotropic diagonal specular sheen, real circular album-art
     * center label with metallic spindle pin, and an optional multi-part metallic tonearm.
     */
    fun renderCoverOrVinylThumb(
        coverBitmap: Bitmap?,
        isVinyl: Boolean,
        sizePx: Int = 168,
        rotationDeg: Float = 0f,
        drawTonearm: Boolean = false
    ): Bitmap {
        val sz = sizePx.coerceIn(72, 260)
        val out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val validCover = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

        if (!isVinyl) {
            val pad = sz * 0.03f
            val rect = RectF(pad, pad, sz - pad, sz - pad)
            val corner = sz * 0.18f
            if (validCover != null) {
                val scaled = Bitmap.createScaledBitmap(validCover, sz, sz, true)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                canvas.drawRoundRect(rect, corner, corner, paint)
                if (scaled !== validCover) scaled.recycle()
            } else {
                val fallback = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, sz.toFloat(), sz.toFloat(),
                        Color.parseColor("#2D3561"),
                        Color.parseColor("#5B3A70"),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRoundRect(rect, corner, corner, fallback)
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1.2f, sz * 0.012f)
                color = Color.argb(65, 255, 255, 255)
            }
            canvas.drawRoundRect(rect, corner, corner, borderPaint)
            return out
        }

        // Studio-grade rotating vinyl disc
        val cx = sz * 0.48f
        val cy = sz * 0.51f
        val r = sz * 0.44f

        // Soft ambient drop shadow beneath record
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx + sz * 0.015f, cy + sz * 0.025f, r * 1.07f,
                intArrayOf(Color.argb(125, 0, 0, 0), Color.argb(55, 0, 0, 0), Color.TRANSPARENT),
                floatArrayOf(0.76f, 0.90f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx + sz * 0.015f, cy + sz * 0.025f, r * 1.07f, shadowPaint)

        // Base deep obsidian vinyl surface
        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    Color.parseColor("#1D1D23"),
                    Color.parseColor("#0B0B0E"),
                    Color.parseColor("#18181E"),
                    Color.parseColor("#09090C"),
                    Color.parseColor("#22222A")
                ),
                floatArrayOf(0f, 0.48f, 0.72f, 0.91f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r, discPaint)

        // 16 fine concentric micro-grooves
        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.75f, sz * 0.0045f)
        }
        for (i in 0 until 16) {
            val frac = 0.55f + (i / 15f) * 0.40f
            val alpha = when {
                i % 4 == 0 -> 38
                i % 2 == 0 -> 20
                else -> 12
            }
            groovePaint.color = Color.argb(alpha, 255, 255, 255)
            canvas.drawCircle(cx, cy, r * frac, groovePaint)
        }

        // Fixed studio anisotropic diagonal bowtie specular sheen (realistic vinyl light sweep!)
        val sheenRect = RectF(cx - r * 0.76f, cy - r * 0.76f, cx + r * 0.76f, cy + r * 0.76f)
        val sheenArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = r * 0.36f
            strokeCap = Paint.Cap.BUTT
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.argb(56, 255, 255, 255),
                    Color.argb(12, 255, 255, 255),
                    Color.argb(46, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawArc(sheenRect, -62f, 44f, false, sheenArcPaint)
        canvas.drawArc(sheenRect, 118f, 44f, false, sheenArcPaint)

        // Crisp beveled outer rim highlight
        val outerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, sz * 0.01f)
            color = Color.argb(85, 255, 255, 255)
        }
        canvas.drawCircle(cx, cy, r - outerBevelPaint.strokeWidth * 0.5f, outerBevelPaint)

        // Rotating center label & inner groove marks
        canvas.save()
        canvas.rotate(rotationDeg % 360f, cx, cy)

        // Subtle label drop ring
        val labelRadius = r * 0.47f
        val labelRingShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(2.2f, sz * 0.018f)
            color = Color.argb(140, 0, 0, 0)
        }
        canvas.drawCircle(cx, cy, labelRadius + labelRingShadow.strokeWidth * 0.4f, labelRingShadow)

        if (validCover != null) {
            val diam = (labelRadius * 2f).roundToInt().coerceAtLeast(16)
            val scaled = Bitmap.createScaledBitmap(validCover, diam, diam, true)
            val shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix().apply {
                postTranslate(cx - labelRadius, cy - labelRadius)
            }
            shader.setLocalMatrix(matrix)
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.shader = shader
            }
            canvas.drawCircle(cx, cy, labelRadius, labelPaint)
            if (scaled !== validCover) scaled.recycle()
        } else {
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, labelRadius,
                    intArrayOf(Color.parseColor("#E12D63"), Color.parseColor("#5B3A70")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, labelRadius, labelPaint)
        }

        // Embossed inner label border
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, sz * 0.011f)
            color = Color.argb(160, 255, 246, 236)
        }
        canvas.drawCircle(cx, cy, labelRadius, rimPaint)
        canvas.restore()

        // Brushed metallic center spindle hub & pin
        val spindleRecess = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D0D12")
        }
        canvas.drawCircle(cx, cy, r * 0.125f, spindleRecess)

        val spindleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, sz * 0.01f)
            color = Color.argb(185, 224, 228, 238)
        }
        canvas.drawCircle(cx, cy, r * 0.125f, spindleRing)

        val spindlePin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx - r * 0.02f, cy - r * 0.02f, r * 0.065f,
                intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#9DA3B2")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r * 0.055f, spindlePin)

        // Multi-part brushed metallic tonearm anchored top-right (gimbal + counterweight + curved arm + headshell + stylus)
        if (drawTonearm) {
            val pivotX = sz * 0.86f
            val pivotY = sz * 0.17f
            val counterX = sz * 0.89f
            val counterY = sz * 0.07f
            val elbowX = sz * 0.84f
            val elbowY = sz * 0.45f
            val headX = sz * 0.72f
            val headY = sz * 0.60f
            val tipX = sz * 0.67f
            val tipY = sz * 0.65f

            // Tonearm soft drop shadow
            val armShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(3.2f, sz * 0.03f)
                color = Color.argb(95, 0, 0, 0)
            }
            canvas.drawLine(pivotX + 2f, pivotY + 2.5f, elbowX + 2f, elbowY + 2.5f, armShadow)
            canvas.drawLine(elbowX + 2f, elbowY + 2.5f, headX + 2f, headY + 2.5f, armShadow)

            // Counterweight cylinder behind pivot
            val counterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(4.5f, sz * 0.044f)
                color = Color.parseColor("#7D8291")
            }
            canvas.drawLine(pivotX, pivotY, counterX, counterY, counterPaint)

            // Curved brushed-silver tonearm shaft
            val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(2.4f, sz * 0.024f)
                shader = LinearGradient(
                    pivotX, pivotY, headX, headY,
                    intArrayOf(Color.parseColor("#F5F7FA"), Color.parseColor("#B8BECB"), Color.parseColor("#E6EAF2")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawLine(pivotX, pivotY, elbowX, elbowY, armPaint)
            canvas.drawLine(elbowX, elbowY, headX, headY, armPaint)

            // Angled dark headshell cartridge + tiny silver stylus tip
            val headshellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(4.2f, sz * 0.042f)
                color = Color.parseColor("#2A2D38")
            }
            canvas.drawLine(headX, headY, tipX, tipY, headshellPaint)

            val stylusHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F4F6FA")
            }
            canvas.drawCircle(tipX, tipY, max(1.6f, sz * 0.013f), stylusHighlight)

            // Gimbal pivot base ring + metallic cap
            val gimbalOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    pivotX - sz * 0.015f, pivotY - sz * 0.015f, sz * 0.082f,
                    intArrayOf(Color.parseColor("#ECEFF5"), Color.parseColor("#8A909E"), Color.parseColor("#3E4352")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(pivotX, pivotY, sz * 0.078f, gimbalOuter)
            val gimbalInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#232732")
            }
            canvas.drawCircle(pivotX, pivotY, sz * 0.042f, gimbalInner)
            val gimbalPin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E8ECF4")
            }
            canvas.drawCircle(pivotX, pivotY, sz * 0.018f, gimbalPin)
        }
        return out
    }

    private fun drawGradientCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        alphaInt: Int,
        colors: IntArray
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, rect.width(), rect.height(),
                colors,
                null,
                Shader.TileMode.CLAMP
            )
            alpha = alphaInt
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
    }

    private fun drawSoftOrb(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        cx: Float,
        cy: Float,
        orbRadius: Float,
        color: Int,
        alphaInt: Int
    ) {
        if (alphaInt <= 0 || orbRadius <= 1f) return
        val inner = Color.argb(alphaInt.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
        val outer = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, orbRadius, inner, outer, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
    }

    private fun drawAlbumBlur(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        alphaInt: Int,
        coverBitmap: Bitmap?,
        scrimFactor: Float = 0.08f
    ) {
        val src = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (src == null) {
            drawGradientCard(
                canvas, rect, radius, alphaInt,
                intArrayOf(Color.parseColor("#1E2026"), Color.parseColor("#2A2D36"), Color.parseColor("#181A20"))
            )
            if (scrimFactor > 0.01f) {
                val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb((alphaInt * scrimFactor).roundToInt().coerceIn(0, 220), 10, 12, 16)
                }
                canvas.drawRoundRect(rect, radius, radius, scrimPaint)
            }
            return
        }

        // Fast smooth downscale + multi-pass box blur for lush Apple Music frosted-cover glow
        val tiny = Bitmap.createScaledBitmap(src, 36, 36, true)
        val (primaryOrb, accentOrb) = extractVividOrbColors(tiny)
        val blurred = fastBlur(tiny, passes = 3)
        if (tiny !== blurred) tiny.recycle()

        val shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val matrix = Matrix()
        val scale = max(rect.width() / blurred.width.toFloat(), rect.height() / blurred.height.toFloat())
        val dx = (rect.width() - blurred.width * scale) * 0.5f
        val dy = (rect.height() - blurred.height * scale) * 0.5f
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
        shader.setLocalMatrix(matrix)

        val satMatrix = ColorMatrix().apply { setSaturation(1.38f) }
        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
            colorFilter = ColorMatrixColorFilter(satMatrix)
            alpha = alphaInt
        }
        canvas.drawRoundRect(rect, radius, radius, imagePaint)

        // Cover-extracted luminous color orbs so the widget glows with the album's real palette
        val span = max(rect.width(), rect.height())
        drawSoftOrb(canvas, rect, radius, rect.width() * 0.22f, rect.height() * 0.28f, span * 0.65f, primaryOrb, (alphaInt * 0.34f).roundToInt())
        drawSoftOrb(canvas, rect, radius, rect.width() * 0.82f, rect.height() * 0.78f, span * 0.62f, accentOrb, (alphaInt * 0.30f).roundToInt())

        // Ultra-light readability scrim over blurred cover art (preserves vivid album colors)
        if (scrimFactor > 0.01f) {
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((alphaInt * scrimFactor).roundToInt().coerceIn(0, 255), 10, 12, 20)
            }
            canvas.drawRoundRect(rect, radius, radius, scrimPaint)
        }

        blurred.recycle()
    }

    private fun extractVividOrbColors(tiny: Bitmap): Pair<Int, Int> {
        val w = tiny.width
        val h = tiny.height
        val pixels = IntArray(w * h)
        tiny.getPixels(pixels, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)
        var bestPrimary = Color.parseColor("#3B82F6")
        var bestPrimaryScore = -1f
        var bestAccent = Color.parseColor("#EC4899")
        var bestAccentScore = -1f
        var primaryHue = 0f

        for (i in pixels.indices step 2) {
            val c = pixels[i]
            Color.colorToHSV(c, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (value < 0.14f) continue
            val score = sat * 1.4f + (1f - kotlin.math.abs(value - 0.65f))
            if (score > bestPrimaryScore) {
                bestPrimaryScore = score
                primaryHue = hsv[0]
                bestPrimary = Color.HSVToColor(floatArrayOf(hsv[0], sat.coerceIn(0.45f, 0.92f), value.coerceIn(0.48f, 0.90f)))
            }
        }
        for (i in pixels.indices step 2) {
            val c = pixels[i]
            Color.colorToHSV(c, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (value < 0.14f) continue
            val hueDiff = kotlin.math.abs(hsv[0] - primaryHue).let { if (it > 180f) 360f - it else it }
            val score = sat * 1.2f + (hueDiff / 180f) * 0.9f + (1f - kotlin.math.abs(value - 0.65f)) * 0.5f
            if (score > bestAccentScore) {
                bestAccentScore = score
                bestAccent = Color.HSVToColor(floatArrayOf(hsv[0], sat.coerceIn(0.45f, 0.92f), value.coerceIn(0.46f, 0.88f)))
            }
        }
        return bestPrimary to bestAccent
    }

    private fun fastBlur(source: Bitmap, passes: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        repeat(passes) {
            // Horizontal 5-tap blur
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    for (k in -2..2) {
                        val sx = (x + k).coerceIn(0, w - 1)
                        val p = pixels[row + sx]
                        r += (p shr 16) and 0xFF
                        g += (p shr 8) and 0xFF
                        b += p and 0xFF
                    }
                    temp[row + x] = (0xFF shl 24) or ((r / 5) shl 16) or ((g / 5) shl 8) or (b / 5)
                }
            }
            // Vertical 5-tap blur
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    for (k in -2..2) {
                        val sy = (y + k).coerceIn(0, h - 1)
                        val p = temp[sy * w + x]
                        r += (p shr 16) and 0xFF
                        g += (p shr 8) and 0xFF
                        b += p and 0xFF
                    }
                    pixels[y * w + x] = (0xFF shl 24) or ((r / 5) shl 16) or ((g / 5) shl 8) or (b / 5)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
