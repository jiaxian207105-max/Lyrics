package com.example.data.remote

import com.example.data.model.LyricsProviderFilter
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Musixmatch lyrics provider following Lyricify.Lyrics.Helper:
 * - Auto-fetches and caches an anonymous User Token via `token.get` (or uses user's custom token)
 * - Uses an in-memory CookieJar to preserve Musixmatch's AWS/session redirect cookies
 * - Supports RichSync (word-by-word converted to Enhanced LRC), Subtitles (synced LRC), and plain lyrics
 */
object MusixmatchLyricsProvider {

    private const val DESKTOP_BASE = "https://apic-desktop.musixmatch.com/ws/1.1"
    private const val MOBILE_BASE = "https://apic.musixmatch.com/ws/1.1"
    private const val DESKTOP_APP_ID = "web-desktop-app-v1.0"
    private const val MOBILE_APP_ID = "android-player-v1.0"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private class MemoryCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val list = store.getOrPut(url.host) { mutableListOf() }
            synchronized(list) {
                for (cookie in cookies) {
                    list.removeAll { it.name == cookie.name }
                    list.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val hostCookies = store[url.host].orEmpty()
            val merged = mutableListOf<Cookie>()
            synchronized(hostCookies) {
                merged.addAll(hostCookies)
            }
            if (merged.none { it.name == "x-mxm-token-guid" }) {
                Cookie.Builder()
                    .name("x-mxm-token-guid")
                    .value("")
                    .domain(url.host)
                    .path("/")
                    .build()
                    .let(merged::add)
            }
            return merged
        }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(MemoryCookieJar())
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedAutoToken: String? = null

    @Volatile
    private var cachedAutoTokenAtMs: Long = 0L

    private const val TOKEN_TTL_MS = 30L * 60L * 1000L

    fun search(query: String, customUserToken: String = ""): List<OnlineLyricCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val token = resolveUserToken(customUserToken) ?: return emptyList()

        val json = executeWithRetry(customUserToken, token) { activeToken ->
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            "$DESKTOP_BASE/track.search?app_id=$DESKTOP_APP_ID&format=json&q=$encoded&page_size=8&page=1&s_track_rating=desc&usertoken=${URLEncoder.encode(activeToken, "UTF-8")}"
        } ?: return emptyList()

        val trackList = json.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONArray("track_list")
            ?: return emptyList()

        return buildList {
            for (i in 0 until trackList.length()) {
                val track = trackList.optJSONObject(i)?.optJSONObject("track") ?: continue
                val trackId = track.optLong("track_id", 0L)
                val commonId = track.optLong("commontrack_id", 0L)
                if (trackId == 0L && commonId == 0L) continue

                val hasRichSync = track.optInt("has_richsync", 0) == 1
                val hasSubtitles = track.optInt("has_subtitles", 0) == 1
                val hasLyrics = track.optInt("has_lyrics", 0) == 1
                if (!hasRichSync && !hasSubtitles && !hasLyrics) continue

                val title = track.optString("track_name")
                val artist = track.optString("artist_name")
                val album = track.optString("album_name")
                val durationMs = track.optLong("track_length", 0L) * 1000L
                val cover = listOf(
                    track.optString("album_coverart_800x800"),
                    track.optString("album_coverart_500x500"),
                    track.optString("album_coverart_350x350"),
                    track.optString("album_coverart_100x100")
                ).firstOrNull { it.startsWith("http") }

                val badge = when {
                    hasRichSync -> "Musixmatch · 逐字"
                    hasSubtitles -> "Musixmatch · 同步"
                    else -> "Musixmatch · 純文字"
                }

                add(
                    OnlineLyricCandidate(
                        uid = "mxm_${trackId}_$commonId",
                        provider = LyricsProviderFilter.MUSIXMATCH,
                        providerBadge = badge,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        coverUrl = cover,
                        hasWordTiming = hasRichSync,
                        isSynced = hasRichSync || hasSubtitles,
                        providerSongId = trackId.toString(),
                        extraHash = commonId.toString()
                    )
                )
            }
        }
    }

    fun fetchLyrics(candidate: OnlineLyricCandidate, customUserToken: String = ""): ResolvedOnlineLyrics? {
        val token = resolveUserToken(customUserToken) ?: return null
        val trackId = candidate.providerSongId
        val commonId = candidate.extraHash

        // Priority 1: RichSync (Word-by-Word)
        if (candidate.hasWordTiming) {
            val richJson = executeWithRetry(customUserToken, token) { activeToken ->
                "$DESKTOP_BASE/track.richsync.get?app_id=$DESKTOP_APP_ID&format=json&track_id=$trackId&commontrack_id=$commonId&usertoken=${URLEncoder.encode(activeToken, "UTF-8")}"
            }
            val richBody = richJson?.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONObject("richsync")
                ?.optString("richsync_body")
                ?.takeIf { it.isNotBlank() }

            if (richBody != null) {
                val enhancedLrc = convertRichSyncToEnhancedLrc(richBody)
                if (!enhancedLrc.isNullOrBlank()) {
                    return ResolvedOnlineLyrics(
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album,
                        durationMs = candidate.durationMs,
                        rawLyrics = enhancedLrc,
                        translationLrc = null,
                        sourceLabel = "Musixmatch · 逐字",
                        coverUrl = candidate.coverUrl,
                        hasWordTiming = true
                    )
                }
            }
        }

        // Priority 2: Subtitles (Synced LRC) - try desktop subtitle.get, then macro subtitles.get fallback
        val subJson = executeWithRetry(customUserToken, token) { activeToken ->
            "$DESKTOP_BASE/track.subtitle.get?app_id=$DESKTOP_APP_ID&format=json&subtitle_format=lrc&track_id=$trackId&commontrack_id=$commonId&usertoken=${URLEncoder.encode(activeToken, "UTF-8")}"
        }
        val subBody = subJson?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("subtitle")
            ?.optString("subtitle_body")
            ?.takeIf { it.isNotBlank() }
            ?: run {
                val mobileSub = callJson(
                    "$MOBILE_BASE/track.subtitles.get?app_id=$MOBILE_APP_ID&format=json&subtitle_format=lrc&track_id=$trackId&commontrack_id=$commonId&usertoken=${URLEncoder.encode(token, "UTF-8")}"
                )
                mobileSub?.optJSONObject("message")
                    ?.optJSONObject("body")
                    ?.optJSONArray("subtitle_list")
                    ?.optJSONObject(0)
                    ?.optJSONObject("subtitle")
                    ?.optString("subtitle_body")
                    ?.takeIf { it.isNotBlank() }
            }

        if (subBody != null) {
            return ResolvedOnlineLyrics(
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationMs = candidate.durationMs,
                rawLyrics = subBody,
                translationLrc = null,
                sourceLabel = "Musixmatch · 同步",
                coverUrl = candidate.coverUrl,
                hasWordTiming = false
            )
        }

        // Priority 3: Plain Lyrics fallback
        val plainJson = executeWithRetry(customUserToken, token) { activeToken ->
            "$DESKTOP_BASE/track.lyrics.get?app_id=$DESKTOP_APP_ID&format=json&track_id=$trackId&commontrack_id=$commonId&usertoken=${URLEncoder.encode(activeToken, "UTF-8")}"
        }
        val plainBody = plainJson?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("lyrics")
            ?.optString("lyrics_body")
            ?.substringBefore("*******")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return null

        return ResolvedOnlineLyrics(
            title = candidate.title,
            artist = candidate.artist,
            album = candidate.album,
            durationMs = candidate.durationMs,
            rawLyrics = plainBody,
            translationLrc = null,
            sourceLabel = "Musixmatch · 純文字",
            coverUrl = candidate.coverUrl,
            hasWordTiming = false
        )
    }

    private fun executeWithRetry(
        customUserToken: String,
        initialToken: String,
        urlBuilder: (String) -> String
    ): JSONObject? {
        val first = callJson(urlBuilder(initialToken))
        val statusCode = first?.optJSONObject("message")
            ?.optJSONObject("header")
            ?.optInt("status_code", 0) ?: 0

        if (statusCode == 200) return first

        // Refresh anonymous token once if expired/captcha
        if (customUserToken.isBlank() && (statusCode == 401 || statusCode == 402)) {
            cachedAutoToken = null
            cachedAutoTokenAtMs = 0L
            val refreshed = fetchFreshAnonymousToken() ?: return null
            val second = callJson(urlBuilder(refreshed))
            val secondCode = second?.optJSONObject("message")
                ?.optJSONObject("header")
                ?.optInt("status_code", 0) ?: 0
            if (secondCode == 200) return second
        }
        return null
    }

    private fun callJson(url: String): JSONObject? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Origin", "https://www.musixmatch.com")
                .header("Referer", "https://www.musixmatch.com/")
                .header("User-Agent", USER_AGENT)
                .header("Authority", "apic-desktop.musixmatch.com")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string()
            } ?: return@runCatching null
            JSONObject(body)
        }.getOrNull()
    }

    private fun resolveUserToken(customUserToken: String): String? {
        val custom = customUserToken.trim()
        if (custom.isNotEmpty()) return custom

        val now = System.currentTimeMillis()
        val cached = cachedAutoToken
        if (!cached.isNullOrBlank() && now - cachedAutoTokenAtMs < TOKEN_TTL_MS) {
            return cached
        }
        return fetchFreshAnonymousToken()
    }

    private fun fetchFreshAnonymousToken(): String? {
        val ts = System.currentTimeMillis()
        val endpoints = listOf(
            "$DESKTOP_BASE/token.get?app_id=$DESKTOP_APP_ID&t=$ts",
            "$MOBILE_BASE/token.get?app_id=$MOBILE_APP_ID&t=$ts"
        )
        for (url in endpoints) {
            val json = callJson(url) ?: continue
            val token = json.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optString("user_token")
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.contains("UpgradeOnly", ignoreCase = true) }
            if (token != null) {
                cachedAutoToken = token
                cachedAutoTokenAtMs = System.currentTimeMillis()
                return token
            }
        }
        return null
    }

    /**
     * Converts Musixmatch RichSync JSON array into Enhanced LRC (`[mm:ss.xx]<mm:ss.xx>word`)
     * so LyricsParser preserves full per-word timing and karaoke glow.
     */
    private fun convertRichSyncToEnhancedLrc(richSyncJson: String): String? {
        return runCatching {
            val arr = JSONArray(richSyncJson)
            if (arr.length() == 0) return@runCatching null
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val lineObj = arr.optJSONObject(i) ?: continue
                val lineStartSec = lineObj.optDouble("ts", -1.0)
                if (lineStartSec < 0.0) continue
                val words = lineObj.optJSONArray("l")
                val lineStartMs = (lineStartSec * 1000.0).toLong()
                sb.append('[').append(formatLrcTag(lineStartMs)).append(']')
                if (words != null && words.length() > 0) {
                    for (w in 0 until words.length()) {
                        val wObj = words.optJSONObject(w) ?: continue
                        val ch = wObj.optString("c")
                        val offsetSec = wObj.optDouble("o", 0.0)
                        val wordMs = lineStartMs + (offsetSec * 1000.0).toLong()
                        sb.append('<').append(formatLrcTag(wordMs)).append('>').append(ch)
                    }
                } else {
                    sb.append(lineObj.optString("x"))
                }
                sb.append('\n')
            }
            sb.toString().trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun formatLrcTag(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val mins = safe / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val centis = (safe % 1000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, centis)
    }
}
