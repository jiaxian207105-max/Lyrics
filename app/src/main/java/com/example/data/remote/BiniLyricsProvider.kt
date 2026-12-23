package com.example.data.remote

import android.util.Log
import com.example.data.lyrics.LyricifyFormatDecoders
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.SourceFetchLog
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * BiniLyrics / lrc.red TTML word-by-word lyrics provider (PDF Source #1).
 *
 * Flow:
 * 1. GET https://lyrics-api.binimum.org/getLyrics?q={cleanedTitle} {artist}
 * 2. Reads `results[]` including `track_name`, `artist_name`, `album_name`, `duration`, `isrc`,
 *    `timing_type`, and `lyricsUrl`.
 * 3. Strictly accepts `timing_type == "word"` in word-first mode; matches artist original/alias,
 *    normalized title (or bracket-tail subset), prefers duration ±3s and matching album.
 * 4. Downloads TTML from `lyricsUrl` (or https://lrc.red/s/{ISRC}.ttml) with native OkHttp
 *    (`User-Agent` + `Accept: application/ttml+xml`), 9s timeout, retry once on failure.
 * 5. Validates via real XmlPullParser (`extractTtmlTimingAttribute` + `parseTtmlDocumentEntries`).
 */
object BiniLyricsProvider {

    private const val TAG = "BiniLyricsProvider"
    private const val BASE_URL = "https://lyrics-api.binimum.org"
    private const val LRC_RED_BASE = "https://lrc.red"
    private const val USER_AGENT = "LyricFlowAndroid/1.0 (BiniLyrics; OkHttp)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(9, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    data class HttpResult(
        val statusCode: Int,
        val body: String?,
        val errorMessage: String? = null
    )

    data class BiniFetchOutcome(
        val lyrics: ResolvedOnlineLyrics?,
        val log: SourceFetchLog
    )

    fun search(query: String): List<OnlineLyricCandidate> {
        val variants = MultiSourceLyricsProvider.queryVariantsForSearch(query)
        if (variants.isEmpty()) return emptyList()

        for (q in variants) {
            val res = httpGetWithRetry("$BASE_URL/getLyrics?q=${encode(q)}")
            val body = res.body ?: continue
            val parsed = parseResults(body)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    fun findBestForMediaWithLog(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long,
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = true
    ): BiniFetchOutcome {
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(title).ifBlank { title.trim() }
        val halfWidthTitle = MultiSourceLyricsProvider.toHalfWidthBrackets(title).trim()
        val artistVariants = MultiSourceLyricsProvider.artistSearchVariants(artist)
            .map { MultiSourceLyricsProvider.cleanArtistName(it) }
            .filter { it.isNotBlank() }
            .distinct()

        val titleVariants = linkedSetOf<String>().apply {
            if (cleanTitle.isNotBlank()) add(cleanTitle)
            if (halfWidthTitle.isNotBlank()) add(halfWidthTitle)
            if (title.trim().isNotBlank()) add(title.trim())
        }.toList()

        val queries = linkedSetOf<String>().apply {
            for (t in titleVariants) {
                for (a in artistVariants) {
                    add("$t $a".trim())
                }
            }
            if (cleanTitle.isNotBlank()) add(cleanTitle)
        }.filter { it.isNotBlank() }.toList()

        var lastQuery = queries.firstOrNull().orEmpty()
        var lastHttpStatus = -1
        var lastResultCount = 0
        var lastReason = "未找到符合條件的結果"

        for (q in queries) {
            lastQuery = q
            val resp = httpGetWithRetry("$BASE_URL/getLyrics?q=${encode(q)}")
            lastHttpStatus = resp.statusCode
            val body = resp.body
            if (resp.statusCode !in 200..299 || body.isNullOrBlank()) {
                lastReason = resp.errorMessage ?: "HTTP ${resp.statusCode}"
                continue
            }

            val candidates = parseResults(body)
            lastResultCount = candidates.size
            if (candidates.isEmpty()) {
                lastReason = "回傳 0 筆結果"
                continue
            }

            val eligible = candidates.filter { cand ->
                val timingOk = !requireWordTiming || cand.hasWordTiming
                val artistOk = matchesArtist(cand.artist, artist)
                val titleOk = matchesTitleNormalized(cand.title, title)
                timingOk && artistOk && titleOk
            }

            if (eligible.isEmpty()) {
                val sample = candidates.first()
                val sTimingOk = !requireWordTiming || sample.hasWordTiming
                val sArtistOk = matchesArtist(sample.artist, artist)
                val sTitleOk = matchesTitleNormalized(sample.title, title)
                lastReason = "共 ${candidates.size} 筆，但無符合條件（首筆：${sample.title} / ${sample.artist} | badge=${sample.providerBadge} | timingOk=$sTimingOk artistOk=$sArtistOk titleOk=$sTitleOk）"
                continue
            }

            val ranked = eligible.sortedWith(
                compareByDescending<OnlineLyricCandidate> {
                    if (allowWordByWord && it.hasWordTiming) 1 else 0
                }.thenByDescending { cand ->
                    scoreBiniCandidate(cand, title, artist, album, durationMs)
                }
            )

            for (cand in ranked.take(6)) {
                val outcome = fetchLyricsWithStatus(
                    candidate = cand,
                    allowWordByWord = allowWordByWord,
                    requireWordTiming = requireWordTiming
                )
                val resolved = outcome.first
                val ttmlStatus = outcome.second
                val failReason = outcome.third
                if (resolved != null && resolved.rawLyrics.isNotBlank()) {
                    val entries = LyricifyFormatDecoders.parseTtmlDocumentEntries(resolved.rawLyrics)
                    val wordCount = entries.sumOf { it.syllables.size }
                    val lineCount = entries.size
                    val timingAttr = LyricifyFormatDecoders.extractTtmlTimingAttribute(resolved.rawLyrics)
                        .ifBlank { if (resolved.hasWordTiming) "word" else "line" }
                    val log = SourceFetchLog(
                        source = "BiniLyrics/lrc.red",
                        query = q,
                        httpStatus = ttmlStatus.takeIf { it > 0 } ?: lastHttpStatus,
                        resultCount = lastResultCount,
                        selectedTitle = "${cand.title} (${cand.providerSongId})",
                        timingType = timingAttr,
                        lineCount = lineCount,
                        wordCount = wordCount,
                        accepted = true,
                        reason = "命中逐字 TTML（lyricsUrl=${cand.extraHash}）"
                    )
                    runCatching { Log.i(TAG, formatLogLine(log)) }
                    return BiniFetchOutcome(resolved, log)
                } else {
                    lastHttpStatus = ttmlStatus.takeIf { it != 0 } ?: lastHttpStatus
                    lastReason = failReason
                }
            }
        }

        val failLog = SourceFetchLog(
            source = "BiniLyrics/lrc.red",
            query = lastQuery,
            httpStatus = lastHttpStatus,
            resultCount = lastResultCount,
            timingType = "none",
            accepted = false,
            reason = lastReason
        )
        runCatching { Log.i(TAG, formatLogLine(failLog)) }
        return BiniFetchOutcome(null, failLog)
    }

    fun findBestForMedia(
        title: String,
        artist: String,
        durationMs: Long,
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = false,
        album: String = ""
    ): ResolvedOnlineLyrics? = findBestForMediaWithLog(
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        allowWordByWord = allowWordByWord,
        requireWordTiming = requireWordTiming
    ).lyrics

    fun fetchLyrics(
        candidate: OnlineLyricCandidate,
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = false
    ): ResolvedOnlineLyrics? = fetchLyricsWithStatus(candidate, allowWordByWord, requireWordTiming).first

    private fun fetchLyricsWithStatus(
        candidate: OnlineLyricCandidate,
        allowWordByWord: Boolean,
        requireWordTiming: Boolean
    ): Triple<ResolvedOnlineLyrics?, Int, String> {
        // 1. Check inline lyrics already present on candidate
        val inline = candidate.rawLyrics?.trim().orEmpty()
        if (inline.isNotEmpty() && isValidLyricsPayload(inline)) {
            val validation = validatePayloadTiming(inline, requireWordTiming)
            if (validation.first) {
                val isWord = validation.second && allowWordByWord
                return Triple(buildResolved(candidate, inline, isWord, candidate.coverUrl), 200, "OK")
            }
        }

        // 2. Fetch lyricsUrl (e.g. https://lrc.red/s/{ISRC}.ttml)
        val rawUrl = candidate.extraHash.trim()
        val resolvedUrl = when {
            rawUrl.startsWith("https://") -> rawUrl
            rawUrl.startsWith("http://") -> rawUrl.replaceFirst("http://", "https://")
            rawUrl.startsWith("/") -> "$LRC_RED_BASE$rawUrl"
            else -> ""
        }
        var lastStatus = 0
        var lastReason = "缺少 lyricsUrl 與 ISRC"

        if (resolvedUrl.startsWith("https://")) {
            val res = httpGetWithRetry(resolvedUrl, accept = "application/ttml+xml, application/xml, text/plain, */*")
            lastStatus = res.statusCode
            val payload = res.body?.trim().orEmpty()
            if (res.statusCode in 200..299 && isValidLyricsPayload(payload)) {
                val validation = validatePayloadTiming(payload, requireWordTiming)
                if (validation.first) {
                    val isWord = validation.second && allowWordByWord
                    return Triple(buildResolved(candidate, payload, isWord, candidate.coverUrl), res.statusCode, "OK")
                } else {
                    lastReason = validation.third
                }
            } else {
                lastReason = res.errorMessage ?: "TTML 下載失敗（HTTP ${res.statusCode}）"
            }
        }

        // 3. Direct lrc.red ISRC fallback
        val isrc = candidate.providerSongId.trim().uppercase()
        if (isrc.length in 10..15 && isrc.all { it.isLetterOrDigit() }) {
            val isrcUrl = "$LRC_RED_BASE/s/$isrc.ttml"
            if (isrcUrl != resolvedUrl) {
                val res = httpGetWithRetry(isrcUrl, accept = "application/ttml+xml, application/xml, text/plain, */*")
                lastStatus = res.statusCode
                val ttml = res.body?.trim().orEmpty()
                if (res.statusCode in 200..299 && isValidLyricsPayload(ttml)) {
                    val validation = validatePayloadTiming(ttml, requireWordTiming)
                    if (validation.first) {
                        val isWord = validation.second && allowWordByWord
                        val cover = candidate.coverUrl ?: LrcRedLyricsProvider.coverUrlForIsrc(isrc, size = 400)
                        return Triple(buildResolved(candidate, ttml, isWord, cover), res.statusCode, "OK")
                    } else {
                        lastReason = validation.third
                    }
                } else {
                    lastReason = res.errorMessage ?: "ISRC TTML 下載失敗（HTTP ${res.statusCode}）"
                }
            }
        }

        return Triple(null, lastStatus, lastReason)
    }

    /**
     * Validates a TTML/LRC payload using the real XmlPullParser for TTML documents.
     * Returns (accepted, isWordTimed, rejectReason).
     */
    private fun validatePayloadTiming(payload: String, requireWordTiming: Boolean): Triple<Boolean, Boolean, String> {
        if (payload.contains("<tt", ignoreCase = true)) {
            val timingAttr = LyricifyFormatDecoders.extractTtmlTimingAttribute(payload).lowercase()
            if (timingAttr == "line") {
                return if (requireWordTiming) {
                    Triple(false, false, "TTML timing=$timingAttr，逐字模式拒絕")
                } else {
                    Triple(true, false, "line")
                }
            }
            val entries = LyricifyFormatDecoders.parseTtmlDocumentEntries(payload)
            if (entries.isEmpty()) {
                return Triple(false, false, "XmlPullParser 解析 TTML 得到 0 行")
            }
            val wordCount = entries.sumOf { it.syllables.size }
            val hasRealWords = wordCount > 0
            return if (requireWordTiming && !hasRealWords) {
                Triple(false, false, "TTML body 內無真實逐字 span（timing=${timingAttr.ifBlank { "missing" }}）")
            } else {
                Triple(true, hasRealWords, timingAttr.ifBlank { if (hasRealWords) "word" else "line" })
            }
        }
        val hasEnhanced = Regex("""<\d{1,3}:\d{2}""").containsMatchIn(payload)
        return if (requireWordTiming && !hasEnhanced) {
            Triple(false, false, "非逐字格式")
        } else {
            Triple(true, hasEnhanced, if (hasEnhanced) "word" else "line")
        }
    }

    private fun parseResults(body: String): List<OnlineLyricCandidate> {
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
                for (i in 0 until array.length().coerceAtMost(15)) {
                    val item = array.optJSONObject(i) ?: continue
                    val title = item.optString("track_name")
                        .ifBlank { item.optString("title") }
                        .ifBlank { item.optString("trackName") }
                        .ifBlank { item.optString("name") }
                        .trim()
                    if (title.isEmpty()) continue

                    val artist = item.optString("artist_name")
                        .ifBlank { item.optString("artist") }
                        .ifBlank { item.optString("artistName") }
                        .trim()
                    val album = item.optString("album_name")
                        .ifBlank { item.optString("album") }
                        .ifBlank { item.optString("albumName") }
                        .trim()
                    val isrc = item.optString("isrc").trim().uppercase()
                    val timingType = item.optString("timing_type")
                        .ifBlank { item.optString("timingType") }
                        .trim()
                        .lowercase()
                    val lyricsUrl = item.optString("lyricsUrl")
                        .ifBlank { item.optString("lyrics_url") }
                        .ifBlank { item.optString("ttmlUrl") }
                        .ifBlank { item.optString("lrcUrl") }
                        .ifBlank { item.optString("url") }
                        .trim()
                    val inlineLyrics = item.optString("ttml")
                        .ifBlank { item.optString("lyrics") }
                        .ifBlank { item.optString("lrc") }
                        .trim()
                        .takeIf { isValidLyricsPayload(it) }

                    val rawDur = item.optLong("durationMs", item.optLong("duration_ms", item.optLong("duration", 0L)))
                    val durationMs = if (rawDur in 1..3000) rawDur * 1000L else rawDur.coerceAtLeast(0L)

                    val isWordTiming = when (timingType) {
                        "word", "syllable" -> true
                        "line", "plain", "unsynced" -> false
                        else -> {
                            if (inlineLyrics != null) {
                                validatePayloadTiming(inlineLyrics, requireWordTiming = true).first
                            } else {
                                lyricsUrl.endsWith(".ttml", ignoreCase = true)
                            }
                        }
                    }

                    val coverUrl = item.optString("coverUrl")
                        .ifBlank { item.optString("artworkUrl") }
                        .ifBlank { item.optString("artwork") }
                        .ifBlank { item.optString("albumArt") }
                        .takeIf { it.startsWith("https://") }
                        ?: isrc.takeIf { it.isNotEmpty() }?.let { LrcRedLyricsProvider.coverUrlForIsrc(it, size = 400) }

                    val badge = if (isWordTiming) "BiniLyrics/lrc.red・逐字" else "BiniLyrics/lrc.red・逐行"

                    add(
                        OnlineLyricCandidate(
                            uid = "bini_${isrc.ifBlank { "${title}_${artist}_$i" }}",
                            provider = LyricsProviderFilter.BINILYRICS,
                            providerBadge = badge,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            coverUrl = coverUrl,
                            rawLyrics = inlineLyrics,
                            hasWordTiming = isWordTiming,
                            isSynced = true,
                            providerSongId = isrc.ifBlank { "${title}_$i" },
                            extraHash = lyricsUrl.ifBlank {
                                if (isrc.isNotEmpty()) "$LRC_RED_BASE/s/$isrc.ttml" else ""
                            }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun matchesArtist(candidateArtist: String, queryArtist: String): Boolean {
        val cleanedQuery = MultiSourceLyricsProvider.cleanArtistName(queryArtist)
        if (cleanedQuery.isBlank()) return true
        val qSet = MultiSourceLyricsProvider.artistEquivalents(cleanedQuery)
            .map { MultiSourceLyricsProvider.normalizeForComparison(it) }
            .filter { it.isNotBlank() }
            .toSet()
        val cSet = MultiSourceLyricsProvider.artistEquivalents(MultiSourceLyricsProvider.cleanArtistName(candidateArtist))
            .map { MultiSourceLyricsProvider.normalizeForComparison(it) }
            .filter { it.isNotBlank() }
            .toSet()
        if (qSet.isEmpty() || cSet.isEmpty()) return false
        return qSet.any { qa -> cSet.any { ca -> ca == qa || ca.contains(qa) || qa.contains(ca) } }
    }

    private fun matchesTitleNormalized(candidateTitle: String, queryTitle: String): Boolean {
        val normC = MultiSourceLyricsProvider.normalizeForComparison(candidateTitle)
        val normQ = MultiSourceLyricsProvider.normalizeForComparison(queryTitle)
        val cleanC = MultiSourceLyricsProvider.normalizeForComparison(MultiSourceLyricsProvider.cleanQueryTitle(candidateTitle))
        val cleanQ = MultiSourceLyricsProvider.normalizeForComparison(MultiSourceLyricsProvider.cleanQueryTitle(queryTitle))
        if (normC == normQ || (cleanQ.isNotEmpty() && cleanC == cleanQ)) return true
        if (cleanQ.isNotEmpty() && (normC.startsWith(cleanQ) || normQ.startsWith(cleanC))) return true
        if (cleanQ.isNotEmpty() && cleanC.isNotEmpty() && (cleanC.contains(cleanQ) || cleanQ.contains(cleanC))) return true
        return false
    }

    private fun scoreBiniCandidate(
        cand: OnlineLyricCandidate,
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): Int {
        var score = MultiSourceLyricsProvider.scoreCandidateMatchPublic(cand, title, artist, durationMs)
        // Prefer duration within ±3s (PDF requirement)
        if (durationMs > 0L && cand.durationMs > 0L) {
            val diff = abs(durationMs - cand.durationMs)
            if (diff <= 3_000L) score += 25
            else if (diff > 10_000L) score -= 20
        }
        // Album bonus
        val normAlbum = MultiSourceLyricsProvider.normalizeForComparison(album)
        val candAlbum = MultiSourceLyricsProvider.normalizeForComparison(cand.album)
        if (normAlbum.isNotEmpty() && candAlbum.isNotEmpty()) {
            if (candAlbum == normAlbum) score += 18
            else if (candAlbum.contains(normAlbum) || normAlbum.contains(candAlbum)) score += 10
        }
        // Exact ISRC / lrc.red TTML URL bonus
        if (cand.extraHash.contains("lrc.red/s/", ignoreCase = true) && cand.extraHash.endsWith(".ttml", ignoreCase = true)) {
            score += 6
        }
        return score
    }

    private fun buildResolved(
        candidate: OnlineLyricCandidate,
        rawLyrics: String,
        isWordTimed: Boolean,
        coverUrl: String?
    ): ResolvedOnlineLyrics {
        val sourceLabel = if (isWordTimed) "BiniLyrics/lrc.red・逐字" else "BiniLyrics/lrc.red・逐行"
        return ResolvedOnlineLyrics(
            title = candidate.title,
            artist = candidate.artist,
            album = candidate.album,
            durationMs = candidate.durationMs,
            rawLyrics = rawLyrics,
            translationLrc = candidate.translationLrc,
            sourceLabel = sourceLabel,
            coverUrl = coverUrl,
            hasWordTiming = isWordTimed
        )
    }

    private fun isValidLyricsPayload(text: String): Boolean {
        if (text.isBlank()) return false
        return (text.contains("<tt", ignoreCase = true) && text.contains("<p", ignoreCase = true)) ||
            Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(text)
    }

    private fun httpGetWithRetry(
        url: String,
        accept: String = "application/json, application/ttml+xml, text/plain, */*"
    ): HttpResult {
        if (!url.startsWith("https://")) return HttpResult(-1, null, "不支援非 HTTPS URL")
        var lastResult = HttpResult(-1, null, "未知錯誤")
        for (attempt in 1..2) {
            val result = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", accept)
                    .build()
                client.newCall(req).execute().use { res ->
                    HttpResult(
                        statusCode = res.code,
                        body = if (res.isSuccessful) res.body?.string() else null,
                        errorMessage = if (res.isSuccessful) null else "HTTP ${res.code}"
                    )
                }
            }.getOrElse { err ->
                HttpResult(-1, null, err.javaClass.simpleName + ": " + (err.message ?: "network error"))
            }
            lastResult = result
            if (result.statusCode in 200..299 || result.statusCode in 400..499) {
                return result
            }
        }
        return lastResult
    }

    private fun formatLogLine(log: SourceFetchLog): String {
        return "[${log.source}] q=\"${log.query}\" | HTTP ${log.httpStatus} | results=${log.resultCount} | " +
            "selected=${log.selectedTitle.ifBlank { "-" }} | timing=${log.timingType} | " +
            "lines=${log.lineCount} | words=${log.wordCount} | accepted=${log.accepted} | ${log.reason}"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
