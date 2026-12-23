package com.example.data.remote

import android.util.Log
import com.example.data.lyrics.ChineseConverter
import com.example.data.lyrics.LyricifyFormatDecoders
import com.example.data.lyrics.LyricsParser
import com.example.data.lyrics.QrcDecrypter
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricsProviderFilter
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Structured diagnostic emitted for each verified BetterLyrics / Portato / Unison request.
 */
data class BetterLyricsDiagnostic(
    val source: String,
    val url: String,
    val httpStatus: Int,
    val timingType: String,
    val syllableCount: Int,
    val accepted: Boolean,
    val reason: String,
    val contributor: String? = null
)

data class BetterLyricsFetchResult(
    val lyrics: ResolvedOnlineLyrics?,
    val diagnostic: BetterLyricsDiagnostic
)

/**
 * Verified BetterLyrics ecosystem word-by-word lyrics provider:
 *
 * 1. BetterLyrics TTML:
 *    GET https://api.betterlyrics.org/getLyrics?s=<song>&a=<artist>&al=<album>&d=<seconds>
 *    - Always sends all 4 parameters from Spotify/MediaSession metadata (never guessed).
 *    - Reads JSON `ttml` field.
 *    - STRICTLY inspects `itunes:timing`: only `Word` / `Syllable` accepted; `Line` rejected.
 *    - HTTP 401 means uncached without API key -> logged and skipped immediately (no hardcoded key).
 *
 * 2. BetterLyrics Portato (QQ Music QRC):
 *    GET https://api.betterlyrics.org/qq/getLyrics?s=<song>&a=<artist>&al=<album>&d=<seconds>
 *    - Always sends all 4 parameters.
 *    - HTTP 401 logged and skipped cleanly.
 *    - Reads JSON `lyrics` field containing `<QrcInfos>` XML envelope.
 *    - Extracts `LyricContent` attribute (never parsed as plain line LRC), verifies QRC word tokens,
 *      and converts Simplified Chinese -> Taiwan Traditional Chinese via ChineseConverter.
 *
 * 3. Intentionally does NOT call `/kugou/getLyrics` (line-synced Simplified LRC).
 *
 * 4. Unison (crowdsourced BetterLyrics DB):
 *    GET https://unison.betterlyrics.org/lyrics?song=<song>&artist=<artist>
 *    - Checks JSON `format` and `syncType` (and TTML `itunes:timing` when applicable).
 *    - Accepts ONLY word / syllable timing.
 *    - Appends source + contributor attribution line at the end when adopted.
 */
object BetterLyricsProvider {

    private const val TAG = "BetterLyricsProvider"
    private const val BETTER_LYRICS_BASE = "https://api.betterlyrics.org"
    private const val UNISON_BASE = "https://unison.betterlyrics.org"
    private const val USER_AGENT = "LyricFlowAndroid/1.0 (BetterLyricsClient)"

    private val itunesTimingRegex = Regex("""itunes:timing\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val qrcWordTokenRegex = Regex("""\(\d+,\d+\)""")
    private val qrcLineTagRegex = Regex("""^\[\d+,\d+]""", RegexOption.MULTILINE)
    private val xmlLyricContentAttrRegex = Regex("""LyricContent\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
    private val xmlLyricContentSingleAttrRegex = Regex("""LyricContent\s*=\s*'([^']*)'""", RegexOption.IGNORE_CASE)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private data class HttpResponsePayload(
        val statusCode: Int,
        val body: String?
    )

    // -------------------------------------------------------------------------
    // 1. BetterLyrics TTML (/getLyrics)
    // -------------------------------------------------------------------------

    fun fetchTtmlWithDiagnostics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): BetterLyricsFetchResult {
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(title).ifBlank { title.trim() }
        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0
        val url = "$BETTER_LYRICS_BASE/getLyrics" +
            "?s=${encode(cleanTitle)}" +
            "&a=${encode(artist.trim())}" +
            "&al=${encode(album.trim())}" +
            "&d=$durationSec"

        val resp = httpGet(url)
        if (resp.statusCode == 401) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics",
                url = url,
                httpStatus = 401,
                timingType = "unknown",
                syllableCount = 0,
                accepted = false,
                reason = "未快取且未提供 API key（HTTP 401），已略過並切換下一逐字詞源"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }
        if (resp.statusCode !in 200..299 || resp.body.isNullOrBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "none",
                syllableCount = 0,
                accepted = false,
                reason = "HTTP ${resp.statusCode} 或回應內容為空"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val ttml = extractJsonField(resp.body, listOf("ttml"))
            ?.takeIf { it.contains("<tt", ignoreCase = true) }
            ?: resp.body.trim().takeIf { it.startsWith("<") && it.contains("<tt", ignoreCase = true) }

        if (ttml.isNullOrBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "missing",
                syllableCount = 0,
                accepted = false,
                reason = "回應 JSON 缺少有效的 ttml 欄位"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val timingAttr = LyricifyFormatDecoders.extractTtmlTimingAttribute(ttml).trim()
        val timingNorm = timingAttr.lowercase()
        if (timingNorm != "word" && timingNorm != "syllable") {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics",
                url = url,
                httpStatus = resp.statusCode,
                timingType = timingAttr.ifBlank { "missing" },
                syllableCount = 0,
                accepted = false,
                reason = "TTML timing=${timingAttr.ifBlank { "missing" }} 非 Word/Syllable，已拒絕（不可顯示假逐字）"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val parsedEntries = LyricifyFormatDecoders.parseTtmlDocumentEntries(ttml)
        val syllableCount = parsedEntries.sumOf { it.syllables.size }
        if (syllableCount <= 0) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics",
                url = url,
                httpStatus = resp.statusCode,
                timingType = timingAttr,
                syllableCount = 0,
                accepted = false,
                reason = "TTML 標示 $timingAttr 但解析出 0 個逐字時間戳"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val resolved = ResolvedOnlineLyrics(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            rawLyrics = ttml,
            translationLrc = null,
            sourceLabel = "BetterLyrics・逐字",
            coverUrl = null,
            hasWordTiming = true
        )
        val diag = BetterLyricsDiagnostic(
            source = "BetterLyrics",
            url = url,
            httpStatus = resp.statusCode,
            timingType = timingAttr,
            syllableCount = syllableCount,
            accepted = true,
            reason = "命中 $timingAttr TTML 逐字歌詞"
        )
        logDiagnostic(diag)
        return BetterLyricsFetchResult(resolved, diag)
    }

    fun findBestTtml(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        requireWordTiming: Boolean = true
    ): ResolvedOnlineLyrics? {
        if (!requireWordTiming) {
            // BetterLyrics TTML strictly accepts Word / Syllable only per user preference
            val res = fetchTtmlWithDiagnostics(title, artist, album, durationMs)
            return res.lyrics
        }
        val artistVariants = MultiSourceLyricsProvider.artistSearchVariants(artist).ifEmpty { listOf(artist.trim()) }
        for (artistVariant in artistVariants) {
            val res = fetchTtmlWithDiagnostics(title, artistVariant, album, durationMs)
            if (res.lyrics != null && res.lyrics.hasWordTiming) {
                return res.lyrics
            }
            // If endpoint returned Line TTML, keep trying alternate artist spelling just in case;
            // on 401/network failure we still check alternate alias once before advancing source.
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 2. BetterLyrics Portato — QQ QRC (/qq/getLyrics)
    // -------------------------------------------------------------------------

    fun fetchQqQrcWithDiagnostics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): BetterLyricsFetchResult {
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(title).ifBlank { title.trim() }
        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0
        val url = "$BETTER_LYRICS_BASE/qq/getLyrics" +
            "?s=${encode(cleanTitle)}" +
            "&a=${encode(artist.trim())}" +
            "&al=${encode(album.trim())}" +
            "&d=$durationSec"

        val resp = httpGet(url)
        if (resp.statusCode == 401) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics QQ",
                url = url,
                httpStatus = 401,
                timingType = "unknown",
                syllableCount = 0,
                accepted = false,
                reason = "未快取且未提供 API key（HTTP 401），已略過並切換下一逐字詞源"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }
        if (resp.statusCode !in 200..299 || resp.body.isNullOrBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics QQ",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "none",
                syllableCount = 0,
                accepted = false,
                reason = "HTTP ${resp.statusCode} 或回應內容為空"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val rawLyricsField = extractJsonField(resp.body, listOf("lyrics", "qrc", "content"))
        if (rawLyricsField.isNullOrBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics QQ",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "missing",
                syllableCount = 0,
                accepted = false,
                reason = "回應 JSON 缺少 lyrics 欄位"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        // Unwrap <QrcInfos> XML envelope (and decrypt TripleDES hex if ever encoded)
        val qrcContent = extractQrcContentFromEnvelope(rawLyricsField)
        if (qrcContent.isNullOrBlank() || !looksLikeWordQrc(qrcContent)) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics QQ",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "line",
                syllableCount = 0,
                accepted = false,
                reason = "非有效的 <QrcInfos> QRC 逐字內容，已拒絕當純文字 LRC 解析"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        // Convert Simplified Chinese QRC lyrics to Taiwan Traditional Chinese
        val traditionalQrc = ChineseConverter.convert(qrcContent, ChineseConversionMode.TRADITIONAL)
        val probeDoc = LyricsParser.parse(
            rawText = traditionalQrc,
            fallbackTitle = title.trim(),
            fallbackArtist = artist.trim(),
            fallbackAlbum = album.trim(),
            fallbackDurationMs = durationMs
        )
        val syllableCount = probeDoc.lines.sumOf { it.syllables.size }
        if (syllableCount <= 0) {
            val diag = BetterLyricsDiagnostic(
                source = "BetterLyrics QQ",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "qrc_empty",
                syllableCount = 0,
                accepted = false,
                reason = "解析 <QrcInfos> LyricContent 後得到 0 個逐字時間戳"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val resolved = ResolvedOnlineLyrics(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            rawLyrics = traditionalQrc,
            translationLrc = null,
            sourceLabel = "BetterLyrics QQ・逐字",
            coverUrl = null,
            hasWordTiming = true
        )
        val diag = BetterLyricsDiagnostic(
            source = "BetterLyrics QQ",
            url = url,
            httpStatus = resp.statusCode,
            timingType = "QRC (Word)",
            syllableCount = syllableCount,
            accepted = true,
            reason = "成功解析 <QrcInfos> XML 並轉為台灣繁體"
        )
        logDiagnostic(diag)
        return BetterLyricsFetchResult(resolved, diag)
    }

    fun findBestQqQrc(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): ResolvedOnlineLyrics? {
        val artistVariants = MultiSourceLyricsProvider.artistSearchVariants(artist).ifEmpty { listOf(artist.trim()) }
        for (artistVariant in artistVariants) {
            val res = fetchQqQrcWithDiagnostics(title, artistVariant, album, durationMs)
            if (res.lyrics != null && res.lyrics.hasWordTiming) {
                return res.lyrics
            }
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 3. Unison (/lyrics?song=...&artist=...)
    // -------------------------------------------------------------------------

    fun fetchUnisonWithDiagnostics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): BetterLyricsFetchResult {
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(title).ifBlank { title.trim() }
        val url = "$UNISON_BASE/lyrics" +
            "?song=${encode(cleanTitle)}" +
            "&artist=${encode(artist.trim())}"

        val resp = httpGet(url)
        if (resp.statusCode !in 200..299 || resp.body.isNullOrBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "Unison",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "none",
                syllableCount = 0,
                accepted = false,
                reason = if (resp.statusCode == 401) {
                    "HTTP 401 未授權／未快取，已略過"
                } else {
                    "HTTP ${resp.statusCode} 或查無資料"
                }
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val parsed = runCatching {
            val root = JSONObject(resp.body.trim())
            val dataObj = root.optJSONObject("data") ?: root.optJSONObject("result") ?: root
            val format = dataObj.optString("format").ifBlank { root.optString("format") }.trim()
            val syncType = dataObj.optString("syncType")
                .ifBlank { dataObj.optString("sync_type") }
                .ifBlank { root.optString("syncType") }
                .ifBlank { root.optString("sync_type") }
                .trim()
            val contributor = extractContributor(dataObj, root)
            val lyricsPayload = dataObj.optString("lyrics")
                .ifBlank { dataObj.optString("ttml") }
                .ifBlank { dataObj.optString("content") }
                .ifBlank { root.optString("lyrics") }
                .ifBlank { root.optString("ttml") }
                .trim()
            Triple(format to syncType, contributor, lyricsPayload)
        }.getOrNull()

        if (parsed == null) {
            val diag = BetterLyricsDiagnostic(
                source = "Unison",
                url = url,
                httpStatus = resp.statusCode,
                timingType = "invalid_json",
                syllableCount = 0,
                accepted = false,
                reason = "Unison 回應非有效 JSON"
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val (formatSync, contributor, rawPayload) = parsed
        val (format, syncType) = formatSync
        val syncLabel = listOf(format, syncType).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "unknown" }

        val syncNorm = syncType.lowercase()
        val formatNorm = format.lowercase()
        val isSyncWord = syncNorm in setOf(
            "word", "syllable", "syllable_synced", "word_synced",
            "word-synced", "syllable-synced", "richsync", "karaoke"
        )
        val isSyncExplicitlyLine = syncNorm in setOf(
            "line", "line_synced", "line-synced", "plain", "unsynced", "none", "static"
        )

        if (isSyncExplicitlyLine || rawPayload.isBlank()) {
            val diag = BetterLyricsDiagnostic(
                source = "Unison",
                url = url,
                httpStatus = resp.statusCode,
                timingType = syncLabel,
                syllableCount = 0,
                accepted = false,
                reason = "format=$format, syncType=$syncType 非逐字／逐音節，已拒絕",
                contributor = contributor
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        // If TTML payload, double-check timing attribute via real XML parser
        val ttmlTimingAttr = if (rawPayload.contains("<tt", ignoreCase = true)) {
            LyricifyFormatDecoders.extractTtmlTimingAttribute(rawPayload).trim()
        } else ""
        if (ttmlTimingAttr.isNotBlank()) {
            val tNorm = ttmlTimingAttr.lowercase()
            if (tNorm != "word" && tNorm != "syllable") {
                val diag = BetterLyricsDiagnostic(
                    source = "Unison",
                    url = url,
                    httpStatus = resp.statusCode,
                    timingType = "$syncLabel (timing=$ttmlTimingAttr)",
                    syllableCount = 0,
                    accepted = false,
                    reason = "TTML timing=$ttmlTimingAttr 非 Word/Syllable，已拒絕",
                    contributor = contributor
                )
                logDiagnostic(diag)
                return BetterLyricsFetchResult(null, diag)
            }
        }

        // Unwrap QRC XML if Unison returns QRC format
        val effectivePayload = if (
            formatNorm.contains("qrc") ||
            rawPayload.contains("<QrcInfos", ignoreCase = true) ||
            rawPayload.contains("LyricContent=", ignoreCase = true)
        ) {
            extractQrcContentFromEnvelope(rawPayload) ?: rawPayload
        } else {
            rawPayload
        }

        if (!isSyncWord && ttmlTimingAttr.isBlank() &&
            !effectivePayload.contains("<span", ignoreCase = true) &&
            !looksLikeWordQrc(effectivePayload)
        ) {
            val diag = BetterLyricsDiagnostic(
                source = "Unison",
                url = url,
                httpStatus = resp.statusCode,
                timingType = syncLabel,
                syllableCount = 0,
                accepted = false,
                reason = "未偵測到逐字／逐音節 syncType 與時間標記，已拒絕",
                contributor = contributor
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        val probeDoc = LyricsParser.parse(
            rawText = effectivePayload,
            fallbackTitle = title.trim(),
            fallbackArtist = artist.trim(),
            fallbackAlbum = album.trim(),
            fallbackDurationMs = durationMs
        )
        val syllableCount = probeDoc.lines.sumOf { it.syllables.size }
        if (syllableCount <= 0) {
            val diag = BetterLyricsDiagnostic(
                source = "Unison",
                url = url,
                httpStatus = resp.statusCode,
                timingType = syncLabel,
                syllableCount = 0,
                accepted = false,
                reason = "解析 Unison 歌詞後得到 0 個逐字時間戳",
                contributor = contributor
            )
            logDiagnostic(diag)
            return BetterLyricsFetchResult(null, diag)
        }

        // Append required attribution credit at the end of Unison lyrics
        val creditText = if (!contributor.isNullOrBlank()) {
            "來源：Unison・提交者：$contributor"
        } else {
            "來源：Unison・社群貢獻"
        }
        val endMs = (probeDoc.lines.maxOfOrNull { it.endMs } ?: durationMs).coerceAtLeast(0L)
        val attributedRaw = appendAttributionToPayload(effectivePayload, endMs, creditText)

        val resolved = ResolvedOnlineLyrics(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            rawLyrics = attributedRaw,
            translationLrc = null,
            sourceLabel = if (!contributor.isNullOrBlank()) {
                "Unison ($contributor)・逐字"
            } else {
                "Unison・逐字"
            },
            coverUrl = null,
            hasWordTiming = true
        )
        val diag = BetterLyricsDiagnostic(
            source = "Unison",
            url = url,
            httpStatus = resp.statusCode,
            timingType = if (ttmlTimingAttr.isNotBlank()) ttmlTimingAttr else syncLabel,
            syllableCount = syllableCount,
            accepted = true,
            reason = "命中 Unison 逐字歌詞，已標示來源與提交者",
            contributor = contributor
        )
        logDiagnostic(diag)
        return BetterLyricsFetchResult(resolved, diag)
    }

    fun findBestUnison(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): ResolvedOnlineLyrics? {
        val artistVariants = MultiSourceLyricsProvider.artistSearchVariants(artist).ifEmpty { listOf(artist.trim()) }
        for (artistVariant in artistVariants) {
            val res = fetchUnisonWithDiagnostics(title, artistVariant, album, durationMs)
            if (res.lyrics != null && res.lyrics.hasWordTiming) {
                return res.lyrics
            }
        }
        return null
    }

    /**
     * Builds search candidates for manual search UI (delegating directly to the verified endpoints).
     */
    fun searchAsCandidates(
        provider: LyricsProviderFilter,
        query: String
    ): List<OnlineLyricCandidate> {
        val parts = query.trim().split(Regex("""\s+"""), limit = 2)
        val song = parts.firstOrNull().orEmpty()
        val artist = parts.getOrNull(1).orEmpty()
        if (song.isBlank()) return emptyList()

        val resolved = when (provider) {
            LyricsProviderFilter.BETTER_LYRICS ->
                findBestTtml(song, artist, album = "", durationMs = 0L, requireWordTiming = true)
            LyricsProviderFilter.BETTER_LYRICS_QQ ->
                findBestQqQrc(song, artist, album = "", durationMs = 0L)
            LyricsProviderFilter.UNISON ->
                findBestUnison(song, artist, album = "", durationMs = 0L)
            else -> null
        } ?: return emptyList()

        return listOf(
            OnlineLyricCandidate(
                uid = "${provider.name.lowercase()}_${song}_${artist}",
                provider = provider,
                providerBadge = resolved.sourceLabel,
                title = resolved.title,
                artist = resolved.artist,
                album = resolved.album,
                durationMs = resolved.durationMs,
                rawLyrics = resolved.rawLyrics,
                hasWordTiming = resolved.hasWordTiming,
                isSynced = true
            )
        )
    }

    // -------------------------------------------------------------------------
    // Internal parsing helpers (publicly testable via internal visibility)
    // -------------------------------------------------------------------------

    internal fun extractQrcContentFromEnvelope(rawLyrics: String): String? {
        val trimmed = rawLyrics.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return null

        // Decrypt if server returned hex-encoded TripleDES+zlib QRC payload
        val unwrappedXml = QrcDecrypter.decrypt(trimmed) ?: trimmed

        // 1. Real XML parser traversal: <QrcInfos> > <LyricInfo> > <Lyric_1 LyricContent="...">
        // Preserve literal line breaks inside LyricContent by encoding them as &#10; before XML parsing,
        // otherwise XML 1.0 §3.3.3 attribute-value normalization collapses every \n into a space.
        val newlineSafeXml = xmlLyricContentAttrRegex.replace(unwrappedXml) { m ->
            val escaped = m.groupValues[1].replace("\r\n", "&#10;").replace("\n", "&#10;").replace("\r", "&#10;")
            "LyricContent=\"$escaped\""
        }
        val xmlExtracted = runCatching {
            val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser().apply {
                setInput(java.io.StringReader(newlineSafeXml))
            }
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    val tagName = parser.name?.lowercase().orEmpty()
                    if (tagName.startsWith("lyric")) {
                        for (i in 0 until parser.attributeCount) {
                            if (parser.getAttributeName(i).equals("LyricContent", ignoreCase = true)) {
                                return@runCatching parser.getAttributeValue(i).trim().takeIf { it.isNotBlank() }
                            }
                        }
                    }
                }
                event = parser.next()
            }
            null
        }.getOrNull()
        if (!xmlExtracted.isNullOrBlank()) {
            return xmlExtracted
        }

        // 2. Fallback regex if XML contains unescaped ampersands
        val attrMatch = xmlLyricContentAttrRegex.find(unwrappedXml)
            ?: xmlLyricContentSingleAttrRegex.find(unwrappedXml)
        if (attrMatch != null) {
            return unescapeXmlEntities(attrMatch.groupValues[1]).trim().takeIf { it.isNotBlank() }
        }

        // 3. Fallback to LyricifyFormatDecoders XML unwrapper
        val (decoded, tag) = LyricifyFormatDecoders.unwrapEnvelope(unwrappedXml)
        if (tag == "QRC 逐字" && decoded.isNotBlank()) {
            return decoded.trim()
        }

        // 4. Raw QRC without XML envelope
        return if (looksLikeWordQrc(unwrappedXml)) unwrappedXml else null
    }

    internal fun looksLikeWordQrc(text: String): Boolean {
        return qrcLineTagRegex.containsMatchIn(text) && qrcWordTokenRegex.containsMatchIn(text)
    }

    private fun extractJsonField(body: String, keys: List<String>): String? {
        return runCatching {
            val trimmed = body.trim()
            if (!trimmed.startsWith("{")) return@runCatching null
            val root = JSONObject(trimmed)
            val containers = listOfNotNull(
                root,
                root.optJSONObject("data"),
                root.optJSONObject("result")
            )
            for (obj in containers) {
                for (key in keys) {
                    val value = obj.optString(key)
                    if (value.isNotBlank() && value != "null") {
                        return@runCatching value
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun extractContributor(dataObj: JSONObject, root: JSONObject): String? {
        val candidateKeys = listOf("contributor", "submittedBy", "submitted_by", "author", "uploader", "username", "user")
        for (obj in listOf(dataObj, root)) {
            for (key in candidateKeys) {
                val raw = obj.opt(key)
                when (raw) {
                    is String -> if (raw.isNotBlank() && raw != "null") return raw.trim()
                    is JSONObject -> {
                        val nested = raw.optString("name")
                            .ifBlank { raw.optString("username") }
                            .ifBlank { raw.optString("displayName") }
                        if (nested.isNotBlank() && nested != "null") return nested.trim()
                    }
                    is JSONArray -> if (raw.length() > 0) {
                        val joined = (0 until raw.length())
                            .mapNotNull { i -> raw.optString(i).takeIf { it.isNotBlank() && it != "null" } }
                            .joinToString(", ")
                        if (joined.isNotBlank()) return joined
                    }
                }
            }
        }
        return null
    }

    private fun appendAttributionToPayload(payload: String, endMs: Long, creditText: String): String {
        val safeEndMs = (endMs + 500L).coerceAtLeast(1000L)
        val escapedCredit = creditText
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        if (payload.contains("</body>", ignoreCase = true)) {
            val beginStr = formatTtmlTime(safeEndMs)
            val endStr = formatTtmlTime(safeEndMs + 4_000L)
            val creditTag = """<p begin="$beginStr" end="$endStr">$escapedCredit</p>"""
            return payload.replaceFirst(
                Regex("""</div>\s*</body>""", RegexOption.IGNORE_CASE),
                "$creditTag</div></body>"
            ).let { updated ->
                if (updated == payload) {
                    payload.replaceFirst(Regex("""</body>""", RegexOption.IGNORE_CASE), "<div>$creditTag</div></body>")
                } else updated
            }
        }

        if (looksLikeWordQrc(payload)) {
            return "$payload\n[$safeEndMs,4000]$creditText($safeEndMs,4000)"
        }

        val mm = (safeEndMs / 60_000L).toString().padStart(2, '0')
        val ss = ((safeEndMs % 60_000L) / 1000L).toString().padStart(2, '0')
        val cc = ((safeEndMs % 1000L) / 10L).toString().padStart(2, '0')
        return "$payload\n[$mm:$ss.$cc]$creditText"
    }

    private fun formatTtmlTime(ms: Long): String {
        val min = ms / 60_000L
        val sec = (ms % 60_000L) / 1000L
        val millis = ms % 1000L
        return "%02d:%02d.%03d".format(min, sec, millis)
    }

    private fun unescapeXmlEntities(input: String): String {
        return input
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&#34;", "\"")
            .replace("&#10;", "\n")
            .replace("&#13;", "\r")
            .replace("&#x0A;", "\n")
            .replace("&#x0D;", "\r")
    }

    private fun httpGet(url: String): HttpResponsePayload {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, application/ttml+xml, application/xml, text/plain, */*")
                .build()
            client.newCall(req).execute().use { res ->
                HttpResponsePayload(
                    statusCode = res.code,
                    body = res.body?.string()
                )
            }
        }.getOrElse { err ->
            runCatching { Log.w(TAG, "GET $url failed: ${err.message}") }
            HttpResponsePayload(statusCode = -1, body = null)
        }
    }

    private fun logDiagnostic(diag: BetterLyricsDiagnostic) {
        val msg = "[${diag.source}] HTTP ${diag.httpStatus} | timing=${diag.timingType} | " +
            "words=${diag.syllableCount} | accepted=${diag.accepted} | ${diag.reason}"
        runCatching { Log.i(TAG, msg) }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
