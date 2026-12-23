package com.example.data.remote

import com.example.data.model.LyricsProviderFilter
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * AMLL TTML Database HTTP API provider (`https://amll.dev/en/reference/http-api/overview.html`).
 *
 * Zero-config, no token required. Supports:
 * - Official AMLL TTML HTTP API native endpoints (`https://amll.dev/api/ttml/...` & `https://api.amll.dev/v1/lyrics/...`)
 * - LRCLIB-compatible endpoints exposed by `amll-ttml-api` (`/api/search`, `/api/get`)
 * Returns native syllable-level TTML (and LRC fallback if provided).
 */
object AmllLyricsProvider {

    private const val AMLL_TTML_BASE = "https://amll.dev/api/ttml"
    private const val AMLL_API_V1_BASE = "https://api.amll.dev/v1/lyrics"
    private const val USER_AGENT = "LyricFlowAndroid/1.0 (https://amll.dev)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun search(query: String): List<OnlineLyricCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = encode(trimmed)

        val candidateEndpoints = listOf(
            "$AMLL_TTML_BASE/api/search?q=$encoded",
            "$AMLL_TTML_BASE/search?q=$encoded",
            "$AMLL_TTML_BASE/search?keyword=$encoded",
            "$AMLL_API_V1_BASE/search?q=$encoded"
        )

        for (url in candidateEndpoints) {
            val body = httpGetText(url) ?: continue
            val parsed = parseSearchResponse(body, url)
            if (parsed.isNotEmpty()) {
                return parsed
            }
        }
        return emptyList()
    }

    fun findExactForMedia(
        title: String,
        artist: String,
        durationMs: Long
    ): OnlineLyricCandidate? {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isEmpty()) return null

        val durationSec = (durationMs / 1000L).takeIf { it > 0L }
        val url = buildString {
            append("$AMLL_TTML_BASE/api/get?track_name=").append(encode(cleanTitle))
            if (cleanArtist.isNotEmpty()) append("&artist_name=").append(encode(cleanArtist))
            if (durationSec != null) append("&duration=").append(durationSec)
        }
        val body = httpGetText(url) ?: return null
        val (raw, hasWord) = extractLyricsPayload(body) ?: return null
        val json = runCatching { JSONObject(body) }.getOrNull()
        val resolvedTitle = json?.optString("trackName")
            ?.ifBlank { json.optString("title") }
            ?.ifBlank { cleanTitle }
            ?: cleanTitle
        val resolvedArtist = json?.optString("artistName")
            ?.ifBlank { json.optString("artist") }
            ?.ifBlank { cleanArtist }
            ?: cleanArtist
        val resolvedAlbum = json?.optString("albumName")
            ?.ifBlank { json.optString("album") }
            .orEmpty()
        val resolvedDurationMs = json?.let { parseDurationMs(it) }?.takeIf { it > 0L } ?: durationMs
        val id = json?.optString("id")?.ifBlank { "exact" } ?: "exact"

        return OnlineLyricCandidate(
            uid = "amll_exact_$id",
            provider = LyricsProviderFilter.AMLL,
            providerBadge = if (hasWord) "AMLL TTML · 逐字" else "AMLL TTML · 同步",
            title = resolvedTitle,
            artist = resolvedArtist,
            album = resolvedAlbum,
            durationMs = resolvedDurationMs,
            rawLyrics = raw,
            hasWordTiming = hasWord,
            isSynced = raw.contains("<p", ignoreCase = true) || Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(raw),
            providerSongId = id
        )
    }

    fun fetchLyrics(candidate: OnlineLyricCandidate): ResolvedOnlineLyrics? {
        // 1. Direct asset URL attached during search (extraHash)
        val assetUrl = candidate.extraHash.trim()
        if (assetUrl.startsWith("https://")) {
            extractLyricsPayload(httpGetText(assetUrl))?.let { (raw, hasWord) ->
                return buildResolved(candidate, raw, hasWord)
            }
        }

        // 2. Lookup by song ID across AMLL native & LRCLIB-compatible endpoints
        val songId = candidate.providerSongId.trim()
        if (songId.isNotEmpty()) {
            val encId = encode(songId)
            val idEndpoints = listOf(
                "$AMLL_TTML_BASE/lyrics/$encId",
                "$AMLL_TTML_BASE/api/get/$encId",
                "$AMLL_TTML_BASE/raw/$encId",
                "$AMLL_API_V1_BASE/get?id=$encId"
            )
            for (url in idEndpoints) {
                extractLyricsPayload(httpGetText(url))?.let { (raw, hasWord) ->
                    return buildResolved(candidate, raw, hasWord)
                }
            }
        }

        // 3. Fallback: exact metadata lookup on /api/get
        findExactForMedia(candidate.title, candidate.artist, candidate.durationMs)?.let { exact ->
            val raw = exact.rawLyrics
            if (!raw.isNullOrBlank()) {
                return buildResolved(candidate.copy(durationMs = exact.durationMs), raw, exact.hasWordTiming)
            }
        }

        return null
    }

    private fun parseSearchResponse(body: String, sourceUrl: String): List<OnlineLyricCandidate> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val array = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("results")
                        ?: obj.optJSONArray("data")
                        ?: obj.optJSONArray("items")
                        ?: obj.optJSONArray("lyrics")
                        ?: return@runCatching emptyList()
                }
                else -> return@runCatching emptyList()
            }

            buildList {
                for (i in 0 until array.length().coerceAtMost(12)) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                        .ifBlank { item.optString("ttmlId") }
                        .ifBlank { item.optString("trackId") }
                        .trim()
                    val title = item.optString("trackName")
                        .ifBlank { item.optString("title") }
                        .ifBlank { item.optString("name") }
                        .trim()
                    if (title.isEmpty()) continue
                    val artist = extractArtist(item)
                    val album = item.optString("albumName")
                        .ifBlank { item.optString("album") }
                        .trim()
                    val durationMs = parseDurationMs(item)
                    val coverUrl = item.optString("coverUrl")
                        .ifBlank { item.optString("artworkUrl") }
                        .takeIf { it.startsWith("https://") }

                    val inlinePayload = extractInlineLyricsFromJson(item)
                    val inlineRaw = inlinePayload?.first
                    val hasWord = inlinePayload?.second ?: true
                    val isSynced = inlineRaw?.let {
                        it.contains("<p", ignoreCase = true) || Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(it)
                    } ?: true

                    val rawAssetUrl = item.optString("ttmlUrl")
                        .ifBlank { item.optString("rawUrl") }
                        .ifBlank { item.optString("url") }
                        .ifBlank { item.optString("file") }
                        .trim()
                    val assetUrl = resolveHttpsUrl(rawAssetUrl, sourceUrl)

                    add(
                        OnlineLyricCandidate(
                            uid = "amll_${id.ifBlank { "$title|$artist|$i" }}",
                            provider = LyricsProviderFilter.AMLL,
                            providerBadge = when {
                                inlineRaw == null -> "AMLL TTML · 逐字"
                                hasWord -> "AMLL TTML · 逐字"
                                isSynced -> "AMLL TTML · 同步"
                                else -> "AMLL · 純文字"
                            },
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            coverUrl = coverUrl,
                            rawLyrics = inlineRaw,
                            hasWordTiming = hasWord,
                            isSynced = isSynced,
                            providerSongId = id,
                            extraHash = assetUrl
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun extractArtist(item: JSONObject): String {
        val single = item.optString("artistName").ifBlank { item.optString("artist") }.trim()
        if (single.isNotEmpty()) return single
        val arr = item.optJSONArray("artists") ?: return ""
        return buildList {
            for (i in 0 until arr.length()) {
                val entry = arr.opt(i)
                val name = when (entry) {
                    is String -> entry
                    is JSONObject -> entry.optString("name")
                    else -> ""
                }.trim()
                if (name.isNotEmpty()) add(name)
            }
        }.joinToString(" / ")
    }

    private fun parseDurationMs(item: JSONObject): Long {
        val ms = item.optLong("durationMs", -1L)
        if (ms > 0L) return ms
        val durDouble = item.optDouble("duration", -1.0)
        if (durDouble > 0.0) {
            return if (durDouble > 3000.0) durDouble.toLong() else (durDouble * 1000.0).toLong()
        }
        return 0L
    }

    private fun extractInlineLyricsFromJson(json: JSONObject): Pair<String, Boolean>? {
        val ttml = json.optString("ttml")
            .ifBlank { json.optString("rawTtml") }
            .ifBlank { json.optString("content") }
            .trim()
        if (ttml.contains("<tt", ignoreCase = true) && ttml.contains("<p", ignoreCase = true)) {
            return ttml to hasTtmlWordTiming(ttml)
        }
        val synced = json.optString("syncedLyrics")
            .ifBlank { json.optString("lrc") }
            .ifBlank { json.optString("lyrics") }
            .trim()
        if (synced.isNotEmpty()) {
            val isTtml = synced.contains("<tt", ignoreCase = true) && synced.contains("<p", ignoreCase = true)
            val hasWord = if (isTtml) hasTtmlWordTiming(synced) else synced.contains(Regex("""<\d{1,3}:\d{2}"""))
            return synced to hasWord
        }
        val plain = json.optString("plainLyrics").trim()
        if (plain.isNotEmpty()) {
            return plain to false
        }
        return null
    }

    private fun extractLyricsPayload(responseText: String?): Pair<String, Boolean>? {
        val text = responseText?.trim().orEmpty()
        if (text.isEmpty()) return null

        if (text.contains("<tt", ignoreCase = true) && text.contains("<p", ignoreCase = true)) {
            return text to hasTtmlWordTiming(text)
        }

        if (text.startsWith("{")) {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            extractInlineLyricsFromJson(json)?.let { return it }
            val rawUrl = json.optString("ttmlUrl")
                .ifBlank { json.optString("rawUrl") }
                .ifBlank { json.optString("url") }
                .trim()
            val resolvedUrl = resolveHttpsUrl(rawUrl, AMLL_TTML_BASE)
            if (resolvedUrl.startsWith("https://")) {
                return extractLyricsPayload(httpGetText(resolvedUrl))
            }
            return null
        }

        if (Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(text)) {
            val hasWord = text.contains(Regex("""<\d{1,3}:\d{2}"""))
            return text to hasWord
        }

        return null
    }

    private fun hasTtmlWordTiming(ttml: String): Boolean {
        return ttml.contains("<span", ignoreCase = true) && ttml.contains("begin=", ignoreCase = true)
    }

    private fun resolveHttpsUrl(rawUrl: String, sourceUrl: String): String {
        return when {
            rawUrl.startsWith("https://") -> rawUrl
            rawUrl.startsWith("/") -> {
                val origin = if (sourceUrl.startsWith("https://api.amll.dev")) "https://api.amll.dev" else "https://amll.dev"
                "$origin$rawUrl"
            }
            else -> ""
        }
    }

    private fun buildResolved(
        candidate: OnlineLyricCandidate,
        rawLyrics: String,
        hasWordTiming: Boolean
    ): ResolvedOnlineLyrics = ResolvedOnlineLyrics(
        title = candidate.title,
        artist = candidate.artist,
        album = candidate.album,
        durationMs = candidate.durationMs,
        rawLyrics = rawLyrics,
        translationLrc = candidate.translationLrc,
        sourceLabel = if (hasWordTiming) "AMLL TTML · 逐字" else "AMLL TTML · 同步",
        coverUrl = candidate.coverUrl,
        hasWordTiming = hasWordTiming
    )

    private fun httpGetText(url: String): String? {
        if (!url.startsWith("https://")) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, application/ttml+xml, application/xml, text/plain, */*")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) null else res.body?.string()
            }
        }.getOrNull()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
