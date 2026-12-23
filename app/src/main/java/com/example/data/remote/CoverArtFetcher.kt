package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Album cover loader strictly sourced from:
 * 1. Direct MediaSession / Playback Notification artwork bitmap or URI (content://, file://)
 * 2. Spotify Web API track album.images HTTPS URI
 * Online cover search (iTunes / Deezer / NetEase) is intentionally disabled so mismatched
 * variety-show or compilation covers are never fetched. Returns null when unavailable.
 */
object CoverArtFetcher {

    private const val MAX_COVER_SIZE = 512

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val memoryCache = LruCache<String, Bitmap>(32)
    private val recentTrackSignatures = object : LinkedHashMap<String, IntArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IntArray>?): Boolean = size > 18
    }

    fun getCached(title: String, artist: String): Bitmap? {
        return memoryCache.get(cacheKey(title, artist))?.takeIf { !it.isRecycled }
    }

    fun putCached(title: String, artist: String, bitmap: Bitmap) {
        if (isLikelyPlaceholderArtwork(bitmap)) return
        val key = cacheKey(title, artist)
        if (isSignatureMatchingOtherTrack(key, bitmap)) return
        val scaled = scaleDownIfNeeded(bitmap)
        memoryCache.put(key, scaled)
        rememberTrackSignature(key, scaled)
    }

    /**
     * Computes an 8x8 RGB perceptual signature resistant to minor resizing and JPEG recompression
     * so stale notification large icons copied from an adjacent song are reliably rejected.
     */
    fun computePerceptualSignature(bitmap: Bitmap?): IntArray? {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        return runCatching {
            val grid = 8
            val sig = IntArray(grid * grid * 3)
            val w = bitmap.width
            val h = bitmap.height
            var idx = 0
            for (yi in 0 until grid) {
                val y = ((h * (yi + 0.5f)) / grid).toInt().coerceIn(0, h - 1)
                for (xi in 0 until grid) {
                    val x = ((w * (xi + 0.5f)) / grid).toInt().coerceIn(0, w - 1)
                    val px = bitmap.getPixel(x, y)
                    sig[idx++] = Color.red(px)
                    sig[idx++] = Color.green(px)
                    sig[idx++] = Color.blue(px)
                }
            }
            sig
        }.getOrNull()
    }

    fun areSignaturesSimilar(a: IntArray?, b: IntArray?): Boolean {
        if (a == null || b == null || a.size != b.size || a.isEmpty()) return false
        var totalDiff = 0L
        for (i in a.indices) {
            totalDiff += abs(a[i] - b[i])
        }
        val avgDiff = totalDiff.toFloat() / a.size.toFloat()
        return avgDiff < 12f
    }

    fun rememberTrackSignature(trackKey: String, bitmap: Bitmap?) {
        val sig = computePerceptualSignature(bitmap) ?: return
        synchronized(recentTrackSignatures) {
            recentTrackSignatures[trackKey] = sig
        }
    }

    fun isSignatureMatchingOtherTrack(currentTrackKey: String, bitmap: Bitmap?): Boolean {
        val sig = computePerceptualSignature(bitmap) ?: return false
        synchronized(recentTrackSignatures) {
            val currentSig = recentTrackSignatures[currentTrackKey]
            if (currentSig != null && areSignaturesSimilar(currentSig, sig)) {
                return false
            }
            for ((otherKey, otherSig) in recentTrackSignatures) {
                if (otherKey != currentTrackKey && areSignaturesSimilar(otherSig, sig)) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Detects flat monochrome/grayscale generic placeholder icons (such as Spotify's black vinyl
     * disc notification icon) while preserving genuine black-and-white album photography.
     */
    fun isLikelyPlaceholderArtwork(bitmap: Bitmap?): Boolean {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return true
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            // Tiny icons (< 48px) are almost always app glyphs rather than album covers
            if (w < 48 || h < 48) return@runCatching true

            val steps = 16
            val hsv = FloatArray(3)
            var opaqueCount = 0
            var lowSatCount = 0
            var colorBuckets = HashMap<Int, Int>()
            var satSum = 0f

            for (yi in 0 until steps) {
                val y = ((h * (yi + 0.5f)) / steps).toInt().coerceIn(0, h - 1)
                for (xi in 0 until steps) {
                    val x = ((w * (xi + 0.5f)) / steps).toInt().coerceIn(0, w - 1)
                    val pixel = bitmap.getPixel(x, y)
                    val alpha = Color.alpha(pixel)
                    if (alpha < 40) continue
                    opaqueCount++
                    Color.colorToHSV(pixel, hsv)
                    satSum += hsv[1]
                    if (hsv[1] < 0.14f) lowSatCount++
                    // Quantize RGB coarsely (3-bit per channel) to distinguish flat vector icons from rich B&W photos
                    val bucket = ((Color.red(pixel) ushr 5) shl 6) or
                        ((Color.green(pixel) ushr 5) shl 3) or
                        (Color.blue(pixel) ushr 5)
                    colorBuckets[bucket] = (colorBuckets[bucket] ?: 0) + 1
                }
            }

            if (opaqueCount == 0) return@runCatching true
            val avgSat = satSum / opaqueCount.toFloat()
            val lowSatRatio = lowSatCount.toFloat() / opaqueCount.toFloat()

            val sortedCounts = colorBuckets.values.sortedDescending()
            val top3Ratio = sortedCounts.take(3).sum().toFloat() / opaqueCount.toFloat()
            val top4Ratio = sortedCounts.take(4).sum().toFloat() / opaqueCount.toFloat()

            // Almost-transparent icon badge or flat solid-color graphic
            if (opaqueCount < 80 && top3Ratio > 0.85f) return@runCatching true
            // Spotify's monochrome vinyl disc: near-zero saturation + dominated by 2-3 flat gray/black tones
            if (lowSatRatio >= 0.92f && avgSat < 0.08f && top3Ratio >= 0.82f) return@runCatching true
            // Very flat monochrome vector placeholder with up to 4 grayscale tones
            if (lowSatRatio >= 0.96f && avgSat < 0.04f && top4Ratio >= 0.90f) return@runCatching true

            false
        }.getOrDefault(false)
    }

    /**
     * Computes a fast 3x3 pixel grid fingerprint used to reject stale album covers
     * that Android music players sometimes keep attached briefly after changing tracks.
     */
    fun computeVisualFingerprint(bitmap: Bitmap?): Long {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return 0L
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            var hash = 1125899906842597L
            for (yi in 1..3) {
                val y = ((h * yi) / 4).coerceIn(0, h - 1)
                for (xi in 1..3) {
                    val x = ((w * xi) / 4).coerceIn(0, w - 1)
                    hash = hash * 31L + bitmap.getPixel(x, y).toLong()
                }
            }
            hash = hash * 31L + w.toLong()
            hash = hash * 31L + h.toLong()
            hash
        }.getOrDefault(0L)
    }

    fun cacheKeyOf(title: String, artist: String): String = cacheKey(title, artist)

    fun loadCoverArtBlocking(
        context: Context,
        title: String,
        artist: String,
        embeddedBitmap: Bitmap? = null,
        artUriString: String? = null,
        fallbackOriginalBitmap: Bitmap? = null,
        fallbackOriginalUri: String? = null
    ): Bitmap? {
        val key = cacheKey(title, artist)

        // 1. Embedded bitmap from active MediaSession / Notification (skip placeholder icons & adjacent-track stale covers)
        if (embeddedBitmap != null && !embeddedBitmap.isRecycled &&
            !isLikelyPlaceholderArtwork(embeddedBitmap) &&
            !isSignatureMatchingOtherTrack(key, embeddedBitmap)
        ) {
            val scaled = scaleDownIfNeeded(embeddedBitmap)
            memoryCache.put(key, scaled)
            rememberTrackSignature(key, scaled)
            return scaled
        }

        // 2. Cached REAL artwork from a previous successful load
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        // 3. Direct URI provided by MediaMetadata or Spotify Web API (content://, file://, or https://)
        if (!artUriString.isNullOrBlank()) {
            loadFromUri(context, artUriString)?.takeIf {
                !isLikelyPlaceholderArtwork(it) && !isSignatureMatchingOtherTrack(key, it)
            }?.let { bmp ->
                val scaled = scaleDownIfNeeded(bmp)
                memoryCache.put(key, scaled)
                rememberTrackSignature(key, scaled)
                return scaled
            }
        }

        // 4. Fallback directly to the player's original cover bitmap or URI when fresh lookup
        // skipped a shared-album cover (e.g., adjacent tracks from the same album).
        // Intentionally NOT stored in memoryCache or recentTrackSignatures so future fetches retry cleanly.
        if (fallbackOriginalBitmap != null && !fallbackOriginalBitmap.isRecycled &&
            !isLikelyPlaceholderArtwork(fallbackOriginalBitmap)
        ) {
            return scaleDownIfNeeded(fallbackOriginalBitmap)
        }
        if (!fallbackOriginalUri.isNullOrBlank()) {
            loadFromUri(context, fallbackOriginalUri)?.takeIf {
                !isLikelyPlaceholderArtwork(it)
            }?.let { bmp ->
                return scaleDownIfNeeded(bmp)
            }
        }

        // 5. No notification/MediaSession or Spotify album artwork present — return null so UI
        // displays a clean placeholder without querying online cover search engines.
        return null
    }

    private fun loadFromUri(context: Context, uriString: String): Bitmap? {
        return runCatching {
            if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
                downloadBitmap(uriString.replaceFirst("http://", "https://"))
            } else {
                val uri = Uri.parse(uriString)
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        }.getOrNull()
    }



    private fun downloadBitmap(url: String): Bitmap? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) LyricFlow/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(source: Bitmap): Bitmap {
        val maxDim = maxOf(source.width, source.height)
        if (maxDim <= MAX_COVER_SIZE) return source
        val scale = MAX_COVER_SIZE.toFloat() / maxDim.toFloat()
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun generateVinylArtwork(title: String, artist: String): Bitmap {
        val size = 384
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palettes = listOf(
            intArrayOf(0xFF1F133A.toInt(), 0xFF8C2D52.toInt(), 0xFFFF6B4A.toInt(), 0xFF3E5CE6.toInt()),
            intArrayOf(0xFF0E2338.toInt(), 0xFF1B5E7A.toInt(), 0xFF34D399.toInt(), 0xFF6366F1.toInt()),
            intArrayOf(0xFF2B1226.toInt(), 0xFF6E2448.toInt(), 0xFFF59E0B.toInt(), 0xFFEC4899.toInt()),
            intArrayOf(0xFF141E3B.toInt(), 0xFF3A3080.toInt(), 0xFF7C9BFF.toInt(), 0xFFE879F9.toInt()),
            intArrayOf(0xFF28160F.toInt(), 0xFF7A301F.toInt(), 0xFFFF8A65.toInt(), 0xFFFBBF24.toInt())
        )
        val idx = abs((title + "|" + artist).hashCode()) % palettes.size
        val p = palettes[idx]

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(p[0], p[1], p[3]),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        // Glowing atmospheric orbs
        val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size * 0.25f, size * 0.28f, size * 0.65f,
                intArrayOf(p[2], Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(size * 0.25f, size * 0.28f, size * 0.65f, orb1)

        val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size * 0.8f, size * 0.78f, size * 0.58f,
                intArrayOf(p[3], Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(size * 0.8f, size * 0.78f, size * 0.58f, orb2)

        // Stylized minimalist vinyl disc emblem
        val cx = size * 0.5f
        val cy = size * 0.5f
        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(68, 12, 14, 24)
        }
        canvas.drawCircle(cx, cy, size * 0.34f, discPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(85, 255, 255, 255)
        }
        canvas.drawCircle(cx, cy, size * 0.31f, ringPaint)
        canvas.drawCircle(cx, cy, size * 0.24f, ringPaint)
        canvas.drawCircle(cx, cy, size * 0.14f, ringPaint)

        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.22f
            textAlign = Paint.Align.CENTER
        }
        val fontMetrics = notePaint.fontMetrics
        val baseline = cy - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText("♪", cx, baseline, notePaint)

        // Subtle rounded border sheen
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(55, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(6f, 6f, size - 6f, size - 6f), 28f, 28f, framePaint)

        return bitmap
    }

    private fun cacheKey(title: String, artist: String): String {
        return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
    }
}
