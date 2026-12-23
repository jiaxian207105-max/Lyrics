package com.example.data.remote

import com.example.data.model.LyricsProviderFilter
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Official lrc.red lyrics & artwork provider.
 *
 * Uses:
 * - `https://lrc.red/s/{ISRC}.ttml` (word-by-word TTML lyrics)
 * - `https://lrc.red/s/{ISRC}.lrc` (line-synced LRC lyrics)
 * - `https://lrc.red/s/{ISRC}.webp?size=300` (album cover artwork)
 * - `https://lrc.red/api` (metadata & ISRC query endpoint)
 *
 * Resolves ISRC via Deezer's public catalog API when searching by song title/artist,
 * with fallback queries to `lrc.red/api`, `lyrics-api.binimum.org`, and `lyrics-api.boidu.dev`.
 */
object LrcRedLyricsProvider {

    private const val LRC_RED_BASE = "https://lrc.red"
    private const val LRC_RED_API = "$LRC_RED_BASE/api"
    private const val USER_AGENT = "LyricFlowAndroid/1.0 ($LRC_RED_BASE)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun coverUrlForIsrc(isrc: String, size: Int = 300): String {
        val clean = isrc.trim().uppercase()
        return "$LRC_RED_BASE/s/$clean.webp?size=$size"
    }

    fun search(query: String): List<OnlineLyricCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. Search Deezer public catalog to get accurate metadata, duration, cover art, and track ID for ISRC lookup
        val deezerResults = searchDeezerCatalog(trimmed)
        if (deezerResults.isNotEmpty()) {
            return deezerResults
        }

        // 2. Fallback: query lrc.red/api directly by metadata text
        return searchDirectByApi(trimmed)
    }

    fun fetchLyrics(
        candidate: OnlineLyricCandidate,
        preferWordByWord: Boolean = true,
        requireWordTiming: Boolean = false
    ): ResolvedOnlineLyrics? {
        val isrc = candidate.extraHash.trim().uppercase().takeIf { it.isNotBlank() }
            ?: candidate.providerSongId
                .removePrefix("dz_")
                .takeIf { candidate.providerSongId.startsWith("dz_") && it.isNotBlank() }
                ?.let { fetchDeezerTrackIsrc(it) }
                ?.trim()
                ?.uppercase()

        val lrcRedCover = isrc?.let { coverUrlForIsrc(it, size = 300) }
        val resolvedCover = candidate.coverUrl ?: lrcRedCover

        // Helper to enforce word-only gating during Phase 1 auto-fetch
        fun accept(raw: String, isWordTimed: Boolean): ResolvedOnlineLyrics? {
            if (requireWordTiming && !isWordTimed) return null
            val label = if (isWordTimed) "lrc.red・逐字" else "lrc.red・逐行"
            return buildResolved(candidate, raw, isWordTimed, label, resolvedCover)
        }

        // 1. Direct lrc.red ISRC endpoints (.ttml / .lrc) + /api?isrc=
        if (!isrc.isNullOrBlank()) {
            if (preferWordByWord || requireWordTiming) {
                extractLyricsPayload(httpGetText("$LRC_RED_BASE/s/$isrc.ttml"))?.let { (raw, isWordTimed) ->
                    accept(raw, isWordTimed)?.let { return it }
                }
                if (!requireWordTiming) {
                    extractLyricsPayload(httpGetText("$LRC_RED_BASE/s/$isrc.lrc"))?.let { (raw, isWordTimed) ->
                        accept(raw, isWordTimed)?.let { return it }
                    }
                }
            } else {
                extractLyricsPayload(httpGetText("$LRC_RED_BASE/s/$isrc.lrc"))?.let { (raw, _) ->
                    accept(raw, false)?.let { return it }
                }
                extractLyricsPayload(httpGetText("$LRC_RED_BASE/s/$isrc.ttml"))?.let { (raw, isWordTimed) ->
                    accept(raw, isWordTimed)?.let { return it }
                }
            }

            extractLyricsPayload(httpGetText("$LRC_RED_API?isrc=${encode(isrc)}"))?.let { (raw, isWordTimed) ->
                accept(raw, isWordTimed)?.let { return it }
            }

            extractLyricsPayload(httpGetText("https://lyrics-api.binimum.org/?isrc=${encode(isrc)}"))?.let { (raw, isWordTimed) ->
                accept(raw, isWordTimed)?.let { return it }
            }
        }

        // 2. Metadata-based query on https://lrc.red/api
        val cleanedTitle = cleanMetadataTitle(candidate.title)
        val cleanedArtist = candidate.artist.trim()
        val durationSec = (candidate.durationMs / 1000L).takeIf { it > 0L }

        val lrcRedApiQuery = buildString {
            append("$LRC_RED_API?title=").append(encode(cleanedTitle))
            if (cleanedArtist.isNotEmpty()) append("&artist=").append(encode(cleanedArtist))
            if (durationSec != null) append("&duration=").append(durationSec)
        }
        extractLyricsPayload(httpGetText(lrcRedApiQuery))?.let { (raw, isWordTimed) ->
            accept(raw, isWordTimed)?.let { return it }
        }

        // 3. Fallback to binimum metadata query
        val binimumQuery = buildString {
            append("https://lyrics-api.binimum.org/?title=").append(encode(cleanedTitle))
            if (cleanedArtist.isNotEmpty()) append("&artist=").append(encode(cleanedArtist))
            if (durationSec != null) append("&duration=").append(durationSec)
        }
        extractLyricsPayload(httpGetText(binimumQuery))?.let { (raw, isWordTimed) ->
            accept(raw, isWordTimed)?.let { return it }
        }

        // 4. Fallback to companion TTML mirror
        val boiduUrl = buildString {
            append("https://lyrics-api.boidu.dev/getLyrics?s=").append(encode(cleanedTitle))
            if (cleanedArtist.isNotEmpty()) append("&a=").append(encode(cleanedArtist))
            if (durationSec != null) append("&d=").append(durationSec)
        }
        extractLyricsPayload(httpGetText(boiduUrl))?.let { (raw, isWordTimed) ->
            accept(raw, isWordTimed)?.let { return it }
        }

        return null
    }

    private fun searchDeezerCatalog(query: String): List<OnlineLyricCandidate> {
        val url = "https://api.deezer.com/search?q=${encode(query)}&limit=8"
        val body = httpGetText(url) ?: return emptyList()
        return runCatching {
            val data = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optLong("id", 0L)
                    if (id <= 0L) continue
                    val title = item.optString("title").trim()
                    if (title.isEmpty()) continue
                    val artist = item.optJSONObject("artist")?.optString("name").orEmpty().trim()
                    val albumObj = item.optJSONObject("album")
                    val album = albumObj?.optString("title").orEmpty().trim()
                    val isrc = item.optString("isrc").trim().uppercase()
                    val coverUrl = albumObj?.optString("cover_big")
                        ?.takeIf { it.startsWith("https://") }
                        ?: albumObj?.optString("cover_medium")?.takeIf { it.startsWith("https://") }
                        ?: isrc.takeIf { it.isNotEmpty() }?.let { coverUrlForIsrc(it, size = 300) }
                    val durationMs = item.optLong("duration", 0L) * 1000L

                    add(
                        OnlineLyricCandidate(
                            uid = "lrcred_dz_$id",
                            provider = LyricsProviderFilter.LRC_RED,
                            providerBadge = "lrc.red · TTML / LRC",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            coverUrl = coverUrl,
                            hasWordTiming = true,
                            isSynced = true,
                            providerSongId = "dz_$id",
                            extraHash = isrc
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchDeezerTrackIsrc(trackId: String): String? {
        val body = httpGetText("https://api.deezer.com/track/${encode(trackId)}") ?: return null
        return runCatching {
            JSONObject(body).optString("isrc").trim().uppercase().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun searchDirectByApi(query: String): List<OnlineLyricCandidate> {
        val body = httpGetText("$LRC_RED_API?q=${encode(query)}")
            ?: httpGetText("$LRC_RED_API/search?q=${encode(query)}")
            ?: return emptyList()
        return runCatching {
            val trimmed = body.trim()
            val array = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("results")
                        ?: obj.optJSONArray("data")
                        ?: JSONArray().apply { put(obj) }
                }
                else -> return@runCatching emptyList()
            }
            buildList {
                for (i in 0 until array.length().coerceAtMost(8)) {
                    val item = array.optJSONObject(i) ?: continue
                    val title = item.optString("title").ifBlank { item.optString("name") }.trim()
                    val isrc = item.optString("isrc").trim().uppercase()
                    if (title.isEmpty() && isrc.isEmpty()) continue
                    val artist = item.optString("artist").ifBlank { item.optString("artistName") }.trim()
                    val durationMs = item.optLong("durationMs", item.optLong("duration", 0L).let {
                        if (it in 1..3000) it * 1000L else it
                    })
                    val inlineLyrics = item.optString("ttml")
                        .ifBlank { item.optString("lrc") }
                        .ifBlank { item.optString("lyrics") }
                        .takeIf { it.isNotBlank() }
                    val wordTimed = inlineLyrics?.contains("<span", ignoreCase = true) ?: true
                    val coverUrl = item.optString("coverUrl")
                        .ifBlank { item.optString("artwork") }
                        .takeIf { it.startsWith("https://") }
                        ?: isrc.takeIf { it.isNotEmpty() }?.let { coverUrlForIsrc(it, size = 300) }

                    add(
                        OnlineLyricCandidate(
                            uid = "lrcred_${isrc.ifBlank { "$title|$artist|$i" }}",
                            provider = LyricsProviderFilter.LRC_RED,
                            providerBadge = if (wordTimed) "lrc.red · TTML 逐字" else "lrc.red · LRC",
                            title = title.ifBlank { isrc },
                            artist = artist,
                            album = item.optString("album").trim(),
                            durationMs = durationMs,
                            coverUrl = coverUrl,
                            rawLyrics = inlineLyrics,
                            hasWordTiming = wordTimed,
                            isSynced = true,
                            extraHash = isrc
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Parses raw TTML, raw LRC, or JSON wrappers returned by `lrc.red/api` and companion mirrors.
     * Supports `ttml`, `lrc`, `lyrics`, `syncedLyrics`, `url`, `ttmlUrl`, and `lrcUrl`.
     */
    private fun extractLyricsPayload(responseText: String?): Pair<String, Boolean>? {
        val text = responseText?.trim().orEmpty()
        if (text.isEmpty()) return null

        // Direct TTML XML response
        if (text.contains("<tt", ignoreCase = true) && text.contains("<p", ignoreCase = true)) {
            val hasWord = text.contains("<span", ignoreCase = true) && text.contains("begin=", ignoreCase = true)
            return text to hasWord
        }

        // JSON wrapper response
        if (text.startsWith("{")) {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val inlineTtml = json.optString("ttml").trim()
            if (inlineTtml.contains("<tt", ignoreCase = true) && inlineTtml.contains("<p", ignoreCase = true)) {
                val hasWord = inlineTtml.contains("<span", ignoreCase = true) && inlineTtml.contains("begin=", ignoreCase = true)
                return inlineTtml to hasWord
            }
            val inlineLrc = json.optString("lrc")
                .ifBlank { json.optString("lyrics") }
                .ifBlank { json.optString("syncedLyrics") }
                .trim()
            if (inlineLrc.isNotEmpty()) {
                val isTtml = inlineLrc.contains("<tt", ignoreCase = true) && inlineLrc.contains("<p", ignoreCase = true)
                val hasWord = if (isTtml) {
                    inlineLrc.contains("<span", ignoreCase = true) && inlineLrc.contains("begin=", ignoreCase = true)
                } else {
                    inlineLrc.contains(Regex("""<\d{1,3}:\d{2}"""))
                }
                return inlineLrc to hasWord
            }
            // Follow HTTPS lyric asset URL if returned (handles relative /s/... paths too)
            val rawAssetUrl = json.optString("ttmlUrl")
                .ifBlank { json.optString("lrcUrl") }
                .ifBlank { json.optString("url") }
                .trim()
            val assetUrl = when {
                rawAssetUrl.startsWith("https://") -> rawAssetUrl
                rawAssetUrl.startsWith("/") -> "$LRC_RED_BASE$rawAssetUrl"
                else -> ""
            }
            if (assetUrl.startsWith("https://")) {
                return extractLyricsPayload(httpGetText(assetUrl))
            }
            return null
        }

        // Direct LRC response
        if (Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(text)) {
            val hasWord = text.contains(Regex("""<\d{1,3}:\d{2}"""))
            return text to hasWord
        }

        return null
    }

    private fun buildResolved(
        candidate: OnlineLyricCandidate,
        rawLyrics: String,
        hasWordTiming: Boolean,
        sourceLabel: String,
        coverUrl: String?
    ): ResolvedOnlineLyrics = ResolvedOnlineLyrics(
        title = candidate.title,
        artist = candidate.artist,
        album = candidate.album,
        durationMs = candidate.durationMs,
        rawLyrics = rawLyrics,
        translationLrc = candidate.translationLrc,
        sourceLabel = sourceLabel,
        coverUrl = coverUrl,
        hasWordTiming = hasWordTiming
    )

    private fun cleanMetadataTitle(title: String): String {
        return title
            .replace(Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?|remaster(?:ed)?|official\s+video|lyrics?|audio)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifEmpty { title.trim() }
    }

    private fun httpGetText(url: String): String? {
        if (!url.startsWith("https://")) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, application/ttml+xml, text/plain, */*")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) null else res.body?.string()
            }
        }.getOrNull()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
