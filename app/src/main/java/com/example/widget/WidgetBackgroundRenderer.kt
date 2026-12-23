package com.example.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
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

    @Volatile
    private var lastCacheKey: String? = null

    @Volatile
    private var lastCachedBitmap: Bitmap? = null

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
        // Render at modest pixel budget (~220–380px) to stay lightweight over RemoteViews IPC
        val scale = (360f / max(safeW, safeH).toFloat()).coerceIn(0.65f, 1.35f)
        val pxW = (safeW * scale).roundToInt().coerceIn(120, 420)
        val pxH = (safeH * scale).roundToInt().coerceIn(48, 420)
        val radiusPx = (cornerRadiusDp.coerceIn(0f, 36f) * scale).coerceAtMost(minOf(pxW, pxH) / 2f)
        val alphaInt = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val opacityBucket = (opacity * 40f).roundToInt()
        val validCover = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        val coverKey = if (validCover != null) coverVersion else 0
        val cacheKey = "${theme.name}|$opacityBucket|${cornerRadiusDp.roundToInt()}|${pxW}x${pxH}|$coverKey"

        val existing = lastCachedBitmap
        if (cacheKey == lastCacheKey && existing != null && !existing.isRecycled) {
            return existing
        }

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

        lastCacheKey = cacheKey
        lastCachedBitmap = out
        return out
    }

    /**
     * Renders either a rounded-corner album cover thumbnail or a rotating classic vinyl disc with
     * grooves, rotated real cover art label, and optional metallic tonearm for RemoteViews widgets.
     */
    fun renderCoverOrVinylThumb(
        coverBitmap: Bitmap?,
        isVinyl: Boolean,
        sizePx: Int = 144,
        rotationDeg: Float = 0f,
        drawTonearm: Boolean = false
    ): Bitmap {
        val sz = sizePx.coerceIn(72, 240)
        val out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val validCover = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

        if (!isVinyl) {
            val rect = RectF(0f, 0f, sz.toFloat(), sz.toFloat())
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
            return out
        }

        // Rotating vinyl disc aesthetic
        val cx = sz / 2f
        val cy = sz / 2f
        val r = sz / 2f - 4f

        canvas.save()
        canvas.rotate(rotationDeg % 360f, cx, cy)

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(Color.parseColor("#2A2A32"), Color.parseColor("#0B0B0F"), Color.parseColor("#1F1F26")),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r, discPaint)

        // Subtle specular sheen + vinyl grooves
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(Color.argb(38, 255, 255, 255), Color.TRANSPARENT, Color.argb(28, 255, 255, 255)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r, sheenPaint)

        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, sz * 0.01f)
            color = Color.argb(36, 255, 255, 255)
        }
        listOf(0.90f, 0.80f, 0.70f, 0.60f).forEach { f ->
            canvas.drawCircle(cx, cy, r * f, groovePaint)
        }

        // Center real album cover circle
        val labelRadius = r * 0.50f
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
                color = Color.parseColor("#5B4B8A")
            }
            canvas.drawCircle(cx, cy, labelRadius, labelPaint)
        }

        // Spindle rim & hole
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, sz * 0.015f)
            color = Color.argb(140, 255, 255, 255)
        }
        canvas.drawCircle(cx, cy, labelRadius, rimPaint)

        val spindlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B0B0F")
        }
        canvas.drawCircle(cx, cy, r * 0.11f, spindlePaint)
        canvas.restore()

        // Optional metallic tonearm anchored top-right
        if (drawTonearm) {
            val pivotX = sz * 0.86f
            val pivotY = sz * 0.15f
            val elbowX = sz * 0.82f
            val elbowY = sz * 0.44f
            val tipX = sz * 0.70f
            val tipY = sz * 0.58f

            val armShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(3f, sz * 0.032f)
                color = Color.argb(90, 0, 0, 0)
            }
            canvas.drawLine(pivotX + 1.5f, pivotY + 2f, elbowX + 1.5f, elbowY + 2f, armShadow)
            canvas.drawLine(elbowX + 1.5f, elbowY + 2f, tipX + 1.5f, tipY + 2f, armShadow)

            val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = max(2.5f, sz * 0.025f)
                color = Color.parseColor("#E8EAF0")
            }
            canvas.drawLine(pivotX, pivotY, elbowX, elbowY, armPaint)
            canvas.drawLine(elbowX, elbowY, tipX, tipY, armPaint)

            val pivotBase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D4D8E2")
            }
            canvas.drawCircle(pivotX, pivotY, sz * 0.065f, pivotBase)
            val pivotCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2A2E38")
            }
            canvas.drawCircle(pivotX, pivotY, sz * 0.028f, pivotCenter)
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
        scrimFactor: Float = 0.14f
    ) {
        val src = coverBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (src == null) {
            drawGradientCard(
                canvas, rect, radius, alphaInt,
                intArrayOf(Color.parseColor("#1A2242"), Color.parseColor("#2F2250"), Color.parseColor("#1D3354"))
            )
            return
        }

        // Fast smooth downscale + multi-pass box blur for lush Apple Music frosted-cover glow
        val tiny = Bitmap.createScaledBitmap(src, 36, 36, true)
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

        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
            alpha = alphaInt
        }
        canvas.drawRoundRect(rect, radius, radius, imagePaint)

        // Ultra-light readability scrim over blurred cover art (preserves vivid album colors)
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alphaInt * scrimFactor).roundToInt().coerceIn(0, 255), 10, 12, 20)
        }
        canvas.drawRoundRect(rect, radius, radius, scrimPaint)

        blurred.recycle()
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
