package com.example.data.lyrics

import android.util.Base64
import com.example.data.model.LyricAlignment
import com.example.data.model.LyricSyllable
import org.json.JSONArray
import org.json.JSONObject

internal data class ParsedLyricEntry(
    val startMs: Long,
    val explicitEndMs: Long?,
    val text: String,
    val translation: String? = null,
    val pronunciation: String? = null,
    val backgroundText: String? = null,
    val backgroundSyllables: List<LyricSyllable> = emptyList(),
    val alignment: LyricAlignment = LyricAlignment.UNSPECIFIED,
    val syllables: List<LyricSyllable> = emptyList(),
    val isExplicitBreak: Boolean = false,
    val isInfoLine: Boolean = false
)

internal data class DecodedFormatResult(
    val formatLabel: String,
    val entries: List<ParsedLyricEntry>
)

/**
 * Format decoders matching Lyricify.Lyrics.Helper specifications and demo files:
 * - Envelope unwrappers: Apple Music JSON, NetEase YRC JSON, QRC XML
 * - Spotify JSON (SYLLABLE_SYNCED with numChars, LINE_SYNCED, UNSYNCED)
 * - Musixmatch JSON (macro_calls RichSync / Subtitles / Lyrics)
 * - Lyricify Syllable (`[4]word (start,dur)...`) & Lyricify Lines (`[startMs,endMs]`)
 * - Apple Music TTML extensions (x-bg background vocals, duet ttm:agent, translations, transliterations)
 * - InfoLines credit detector
 */
internal object LyricifyFormatDecoders {

    private val qrcXmlAttrRegex = Regex("""LyricContent="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val infoLinePrefixRegex = Regex(
        """^\s*(作[词詞]|作曲|[编編]曲|制作人|製作人|混音|录[音音]|錄音|母[带帶]|监制|監製|出品|发行|發行|合声|和声|和聲|词|詞|曲|[词詞]曲|演唱|歌手|lyrics\s*by|composed\s*by|written\s*by|produced\s*by|arranged\s*by|music\s*by|mixed\s*by|mastered\s*by)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    private val lyricifySyllableLineRegex = Regex("""^\[(\d+)](.+)$""")
    private val lyricifySyllableTokenRegex = Regex("""([^(]+?)\((\d+),(\d+)\)""")
    private val lyricifyLinesTagRegex = Regex("""^\[(\d+),(\d+)](.*)$""")

    /**
     * Removes UTF-8 BOM and unwraps AppleJson / YrcFull / QrcFull containers.
     */
    fun unwrapEnvelope(raw: String): Pair<String, String?> {
        val cleaned = raw.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return "" to null

        // 1. QRC XML wrapper (QrcFull)
        if (cleaned.contains("LyricContent=\"", ignoreCase = true)) {
            val match = qrcXmlAttrRegex.find(cleaned)
            if (match != null) {
                return unescapeXml(match.groupValues[1]) to "QRC 逐字"
            }
        }

        // 2. JSON wrappers (AppleJson / YrcFull)
        if (cleaned.startsWith("{")) {
            runCatching {
                val root = JSONObject(cleaned)
                // Apple Music JSON response: { "data": [ { "attributes": { "ttml": "..." } } ] }
                val appleData = root.optJSONArray("data")
                if (appleData != null && appleData.length() > 0) {
                    val first = appleData.optJSONObject(0)
                    val ttml = first?.optJSONObject("attributes")?.optString("ttml")
                    if (!ttml.isNullOrBlank() && ttml.contains("<tt", ignoreCase = true)) {
                        return ttml to "Apple TTML"
                    }
                }
                // NetEase YRC JSON response: { "yrc": { "lyric": "..." } }
                val yrcLyric = root.optJSONObject("yrc")?.optString("lyric")
                if (!yrcLyric.isNullOrBlank()) {
                    return yrcLyric to "YRC 逐字"
                }
            }
        }

        return cleaned to null
    }

    /**
     * Parses Spotify lyrics JSON (SYLLABLE_SYNCED / LINE_SYNCED / UNSYNCED).
     */
    fun tryParseSpotifyJson(jsonText: String): DecodedFormatResult? {
        if (!jsonText.startsWith("{") || !jsonText.contains("\"syncType\"")) return null
        return runCatching {
            val root = JSONObject(jsonText)
            val lyricsObj = root.optJSONObject("lyrics") ?: root
            val syncType = lyricsObj.optString("syncType")
            val linesArr = lyricsObj.optJSONArray("lines") ?: return@runCatching null
            if (linesArr.length() == 0) return@runCatching null

            val entries = mutableListOf<ParsedLyricEntry>()
            val isUnsynced = syncType.equals("UNSYNCED", ignoreCase = true)
            var hasSyllables = false

            for (i in 0 until linesArr.length()) {
                val obj = linesArr.optJSONObject(i) ?: continue
                val startMs = obj.optString("startTimeMs").toLongOrNull()
                    ?: obj.optLong("startTimeMs", 0L)
                val endMsRaw = obj.optString("endTimeMs").toLongOrNull()
                    ?: obj.optLong("endTimeMs", 0L)
                val wordsText = obj.optString("words")
                val trimmedWords = wordsText.trim()

                if (trimmedWords.isEmpty() || trimmedWords == "♪") {
                    if (!isUnsynced) {
                        entries.add(
                            ParsedLyricEntry(
                                startMs = startMs,
                                explicitEndMs = endMsRaw.takeIf { it > startMs },
                                text = LyricsParser.INSTRUMENTAL_SYMBOL,
                                isExplicitBreak = true
                            )
                        )
                    }
                    continue
                }

                val syllablesArr = obj.optJSONArray("syllables")
                val syllables = mutableListOf<LyricSyllable>()
                if (syllablesArr != null && syllablesArr.length() > 0 && !isUnsynced) {
                    var charCursor = 0
                    for (s in 0 until syllablesArr.length()) {
                        val sObj = syllablesArr.optJSONObject(s) ?: continue
                        val sStart = sObj.optString("startTimeMs").toLongOrNull()
                            ?: sObj.optLong("startTimeMs", startMs)
                        val sEnd = sObj.optString("endTimeMs").toLongOrNull()
                            ?: sObj.optLong("endTimeMs", sStart + 250L)
                        val numChars = sObj.optString("numChars").toIntOrNull()
                            ?: sObj.optInt("numChars", 0)
                        if (numChars <= 0 || charCursor >= wordsText.length) continue
                        val sliceEnd = (charCursor + numChars).coerceAtMost(wordsText.length)
                        val piece = wordsText.substring(charCursor, sliceEnd)
                        charCursor = sliceEnd
                        if (piece.isNotEmpty()) {
                            syllables.add(
                                LyricSyllable(
                                    text = piece,
                                    startMs = sStart,
                                    endMs = maxOf(sStart + 60L, sEnd)
                                )
                            )
                        }
                    }
                    if (syllables.isNotEmpty()) hasSyllables = true
                }

                val effectiveStart = if (isUnsynced) i * 3_800L else startMs
                val effectiveEnd = when {
                    isUnsynced -> (i + 1) * 3_800L
                    endMsRaw > effectiveStart -> endMsRaw
                    syllables.isNotEmpty() -> syllables.last().endMs
                    else -> null
                }

                entries.add(
                    ParsedLyricEntry(
                        startMs = effectiveStart,
                        explicitEndMs = effectiveEnd,
                        text = trimmedWords,
                        syllables = syllables,
                        isInfoLine = detectInfoLine(trimmedWords)
                    )
                )
            }

            if (entries.isEmpty()) return@runCatching null
            val label = when {
                hasSyllables -> "Spotify 逐字"
                isUnsynced -> "Spotify 純文字"
                else -> "Spotify 逐行"
            }
            DecodedFormatResult(label, entries)
        }.getOrNull()
    }

    /**
     * Parses Musixmatch JSON (macro_calls bundle or direct richsync/subtitle/lyrics body).
     */
    fun tryParseMusixmatchJson(jsonText: String): DecodedFormatResult? {
        if (!jsonText.startsWith("{") ||
            (!jsonText.contains("macro_calls") && !jsonText.contains("richsync_body") && !jsonText.contains("subtitle_body"))
        ) {
            return null
        }

        return runCatching {
            val root = JSONObject(jsonText)
            val body = root.optJSONObject("message")?.optJSONObject("body") ?: root
            val macro = body.optJSONObject("macro_calls")

            // 1. RichSync (word-by-word)
            val richBody = macro?.optJSONObject("track.richsync.get")
                ?.optJSONObject("message")?.optJSONObject("body")
                ?.optJSONObject("richsync")?.optString("richsync_body")
                ?.takeIf { it.isNotBlank() }
                ?: body.optJSONObject("richsync")?.optString("richsync_body")?.takeIf { it.isNotBlank() }

            if (richBody != null) {
                val arr = JSONArray(richBody)
                val entries = mutableListOf<ParsedLyricEntry>()
                for (i in 0 until arr.length()) {
                    val lineObj = arr.optJSONObject(i) ?: continue
                    val tsSec = lineObj.optDouble("ts", -1.0)
                    val teSec = lineObj.optDouble("te", -1.0)
                    if (tsSec < 0.0) continue
                    val lineStartMs = (tsSec * 1000.0).toLong()
                    val lineEndMs = if (teSec > tsSec) (teSec * 1000.0).toLong() else null
                    val tokens = lineObj.optJSONArray("l")
                    val syllables = mutableListOf<LyricSyllable>()
                    if (tokens != null && tokens.length() > 0) {
                        for (t in 0 until tokens.length()) {
                            val tObj = tokens.optJSONObject(t) ?: continue
                            val text = tObj.optString("c")
                            val offsetSec = tObj.optDouble("o", 0.0)
                            val wStart = lineStartMs + (offsetSec * 1000.0).toLong()
                            val nextOffset = if (t + 1 < tokens.length()) {
                                tokens.optJSONObject(t + 1)?.optDouble("o", -1.0) ?: -1.0
                            } else -1.0
                            val wEnd = when {
                                nextOffset >= offsetSec -> lineStartMs + (nextOffset * 1000.0).toLong()
                                lineEndMs != null && lineEndMs > wStart -> lineEndMs
                                else -> wStart + 320L
                            }
                            if (text.isNotEmpty()) {
                                syllables.add(LyricSyllable(text = text, startMs = wStart, endMs = maxOf(wStart + 50L, wEnd)))
                            }
                        }
                    }
                    val fullText = lineObj.optString("x").ifBlank { syllables.joinToString("") { it.text } }.trim()
                    if (fullText.isNotEmpty()) {
                        entries.add(
                            ParsedLyricEntry(
                                startMs = lineStartMs,
                                explicitEndMs = lineEndMs ?: syllables.lastOrNull()?.endMs,
                                text = fullText,
                                syllables = syllables,
                                isInfoLine = detectInfoLine(fullText)
                            )
                        )
                    }
                }
                if (entries.isNotEmpty()) return@runCatching DecodedFormatResult("Musixmatch 逐字", entries)
            }

            // 2. Subtitles (LRC string inside JSON)
            val subBody = macro?.optJSONObject("track.subtitles.get")
                ?.optJSONObject("message")?.optJSONObject("body")
                ?.optJSONArray("subtitle_list")?.optJSONObject(0)
                ?.optJSONObject("subtitle")?.optString("subtitle_body")
                ?.takeIf { it.isNotBlank() }
                ?: body.optJSONObject("subtitle")?.optString("subtitle_body")?.takeIf { it.isNotBlank() }

            if (subBody != null) {
                val parsed = LyricsParser.parse(subBody)
                val entries = parsed.lines.map {
                    ParsedLyricEntry(
                        startMs = it.startMs,
                        explicitEndMs = it.endMs,
                        text = it.text,
                        translation = it.translation,
                        syllables = it.syllables,
                        isExplicitBreak = it.isInstrumental,
                        isInfoLine = it.isInfoLine
                    )
                }
                if (entries.isNotEmpty()) return@runCatching DecodedFormatResult("Musixmatch 逐行", entries)
            }

            // 3. Plain lyrics fallback
            val plainBody = macro?.optJSONObject("track.lyrics.get")
                ?.optJSONObject("message")?.optJSONObject("body")
                ?.optJSONObject("lyrics")?.optString("lyrics_body")
                ?.substringBefore("*******")?.trim()?.takeIf { it.isNotBlank() }
                ?: body.optJSONObject("lyrics")?.optString("lyrics_body")?.substringBefore("*******")?.trim()?.takeIf { it.isNotBlank() }

            if (plainBody != null) {
                val plainLines = plainBody.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                val entries = plainLines.mapIndexed { idx, line ->
                    ParsedLyricEntry(
                        startMs = idx * 3_800L,
                        explicitEndMs = (idx + 1) * 3_800L,
                        text = line,
                        isInfoLine = detectInfoLine(line)
                    )
                }
                if (entries.isNotEmpty()) return@runCatching DecodedFormatResult("Musixmatch 純文字", entries)
            }

            null
        }.getOrNull()
    }

    /**
     * Parses a Lyricify Syllable line: `[type]word (startMs,durMs)...`
     * Matches LyricifySyllableDemo & LsMixQrcDemo.
     * Alignment / role mapping per Lyricify spec:
     * - 0, 1, 2, 4, 6 -> Main / Left
     * - 5, 8 -> Right (duet)
     * - 3, 7, 9 -> Background vocal (x-bg)
     */
    fun tryParseLyricifySyllableLine(trimmed: String): ParsedLyricEntry? {
        val match = lyricifySyllableLineRegex.matchEntire(trimmed) ?: return null
        val typeCode = match.groupValues[1].toIntOrNull() ?: return null
        if (typeCode > 15) return null // Prevent confusing [mm,ss] or large numbers
        val body = match.groupValues[2]
        val matches = lyricifySyllableTokenRegex.findAll(body).toList()
        if (matches.isEmpty()) return null

        val syllables = matches.mapNotNull { m ->
            val word = m.groupValues[1]
            val start = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val dur = m.groupValues[3].toLongOrNull() ?: 250L
            if (word.isEmpty()) return@mapNotNull null
            LyricSyllable(text = word, startMs = start, endMs = start + dur.coerceAtLeast(60L))
        }
        if (syllables.isEmpty()) return null

        val joined = syllables.joinToString("") { it.text }.trim()
        if (joined.isEmpty()) return null

        val isBg = typeCode == 3 || typeCode == 7 || typeCode == 9
        val alignment = when (typeCode) {
            5, 8 -> LyricAlignment.RIGHT
            4, 6 -> LyricAlignment.LEFT
            else -> LyricAlignment.UNSPECIFIED
        }

        return ParsedLyricEntry(
            startMs = syllables.first().startMs,
            explicitEndMs = syllables.last().endMs,
            text = if (isBg) joined.removeSurrounding("(", ")") else joined,
            alignment = alignment,
            syllables = syllables,
            backgroundText = if (isBg) "__IS_BG_VOCAL__" else null,
            isInfoLine = detectInfoLine(joined)
        )
    }

    /**
     * Parses a Lyricify Lines line: `[startMs,endMs]text` (where the second number is endMs, NOT duration).
     */
    fun tryParseLyricifyLinesEntry(trimmed: String): ParsedLyricEntry? {
        val m = lyricifyLinesTagRegex.matchEntire(trimmed) ?: return null
        val startMs = m.groupValues[1].toLongOrNull() ?: return null
        val endMs = m.groupValues[2].toLongOrNull() ?: (startMs + 3_500L)
        val text = m.groupValues[3].trim()
        if (text.isEmpty() || text == "♪") {
            return ParsedLyricEntry(
                startMs = startMs,
                explicitEndMs = endMs.takeIf { it > startMs },
                text = LyricsParser.INSTRUMENTAL_SYMBOL,
                isExplicitBreak = true
            )
        }
        return ParsedLyricEntry(
            startMs = startMs,
            explicitEndMs = endMs.takeIf { it > startMs },
            text = text,
            isInfoLine = detectInfoLine(text)
        )
    }

    /**
     * Extracts root TTML timing attribute (`lrc:timing`, `itunes:timing`, or `timing`)
     * using XmlPullParser with local-name comparison (prefix-independent).
     */
    fun extractTtmlTimingAttribute(xml: String): String {
        return runCatching {
            val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val parser = factory.newPullParser().apply {
                setInput(java.io.StringReader(xml.removePrefix("\uFEFF").trim()))
            }
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    val local = parser.name?.substringAfter(':') ?: ""
                    if (local.equals("tt", ignoreCase = true)) {
                        for (i in 0 until parser.attributeCount) {
                            val attrName = parser.getAttributeName(i)
                            val attrLocal = attrName.substringAfter(':')
                            if (attrLocal.equals("timing", ignoreCase = true)) {
                                return@runCatching parser.getAttributeValue(i).trim()
                            }
                        }
                        return@runCatching ""
                    }
                }
                event = parser.next()
            }
            ""
        }.getOrDefault("")
    }

    /**
     * Parses TTML (Apple Music / BiniLyrics / lrc.red / BetterLyrics) using a real XML parser:
     * - Local-name matching (prefix-independent for `lrc:timing`, `itunes:timing`, `ttm:role`, `ttm:agent`)
     * - Reads `<translations>` into line translation map by `for`/`key`
     * - Completely ignores `<head>`, `<metadata>`, and `<transliterations>` (never leaks pinyin!)
     * - Parses only `<body>` -> `<div>` -> `<p>`
     * - Recursively collects nested `<span>` text + tail whitespace preserving exact word spacing
     * - Separates `ttm:role="x-bg"` background vocals cleanly from main lyric line
     * - Supports `"21.436"`, `"0:21.436"`, `"00:00:21.436"` time formats -> ms Long
     * - Clamps `endMs > startMs`, removes empty spans; lines without span timing keep `syllables = emptyList()`
     */
    fun parseTtmlDocumentEntries(xml: String): List<ParsedLyricEntry> {
        val cleaned = xml.removePrefix("\uFEFF").trim()
        if (!cleaned.contains("<tt", ignoreCase = true)) return emptyList()

        data class RawP(
            val startMs: Long,
            val endMs: Long,
            val agent: String?,
            val lineKey: String?,
            val text: String,
            val syllables: List<LyricSyllable>,
            val bgText: String?,
            val bgSyllables: List<LyricSyllable>
        )

        fun localNameOf(raw: String?): String = raw?.substringAfter(':')?.lowercase().orEmpty()

        fun attrLocal(parser: org.xmlpull.v1.XmlPullParser, targetLocal: String): String? {
            for (i in 0 until parser.attributeCount) {
                val n = parser.getAttributeName(i)
                if (n.substringAfter(':').equals(targetLocal, ignoreCase = true)) {
                    return parser.getAttributeValue(i)
                }
            }
            return null
        }

        // Map key -> Pair(priority, text). Priority: 3 = zh-Hant/TW/HK, 2 = generic zh/cmn, 1 = zh-Hans/CN, 0 = unlabeled CJK
        val translationsMap = mutableMapOf<String, Pair<Int, String>>()
        val rawList = mutableListOf<RawP>()

        fun chineseLangPriority(langRaw: String?): Int {
            val l = langRaw?.trim()?.lowercase()?.replace('_', '-') ?: return 0
            if (l.contains("latn") || l.contains("roman") || l.contains("pinyin")) return -1
            return when {
                l == "zh-hant" || l.startsWith("zh-hant-") || l == "zh-tw" || l == "zh-hk" || l == "zh-mo" -> 3
                l == "zh" || l == "cmn" || l == "yue" -> 2
                l == "zh-hans" || l.startsWith("zh-hans-") || l == "zh-cn" || l == "zh-sg" -> 1
                else -> -1
            }
        }

        val ok = runCatching {
            val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val parser = factory.newPullParser().apply {
                setInput(java.io.StringReader(cleaned))
            }

            data class SpanFrame(
                val startMs: Long?,
                val endMs: Long?,
                val isBg: Boolean,
                val textBuf: StringBuilder = StringBuilder(),
                var emittedChildSpan: Boolean = false
            )

            var inBody = false
            var inDiv = false
            var inTranslations = false
            var inTransliterations = false
            var currentTranslationLangPriority = -1
            var currentTransFor: String? = null
            val currentTransBuf = StringBuilder()

            var inP = false
            var pStartMs = 0L
            var pEndMs = 0L
            var pKey: String? = null
            var pAgent: String? = null
            val pMainText = StringBuilder()
            val pMainSyllables = mutableListOf<LyricSyllable>()
            val pBgText = StringBuilder()
            val pBgSyllables = mutableListOf<LyricSyllable>()
            val spanStack = ArrayDeque<SpanFrame>()

            fun isInsideBg(): Boolean = spanStack.any { it.isBg }

            fun markTrailingSpace(isBg: Boolean) {
                if (isBg) {
                    val last = pBgSyllables.lastOrNull()
                    if (last != null && !last.spaceAfter) {
                        pBgSyllables[pBgSyllables.lastIndex] = last.copy(spaceAfter = true)
                    }
                    if (pBgText.isNotEmpty() && !pBgText.endsWith(" ")) pBgText.append(" ")
                } else {
                    val last = pMainSyllables.lastOrNull()
                    if (last != null && !last.spaceAfter) {
                        pMainSyllables[pMainSyllables.lastIndex] = last.copy(spaceAfter = true)
                    }
                    if (pMainText.isNotEmpty() && !pMainText.endsWith(" ")) pMainText.append(" ")
                }
            }

            fun appendText(raw: String) {
                if (raw.isEmpty()) return
                if (currentTransFor != null && !inTransliterations) {
                    currentTransBuf.append(raw)
                    return
                }
                if (!inP || inTransliterations) return

                val top = spanStack.lastOrNull()
                if (top != null) {
                    top.textBuf.append(raw)
                } else if (raw.any { it.isWhitespace() }) {
                    // Whitespace text node outside <span> is tail spacing after the previous word/syllable
                    markTrailingSpace(isInsideBg())
                    val nonWs = raw.trim()
                    if (nonWs.isNotEmpty()) {
                        pMainText.append(nonWs)
                    }
                } else {
                    pMainText.append(raw)
                }
            }

            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                when (event) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> {
                        val tag = localNameOf(parser.name)
                        when {
                            tag == "translations" -> {
                                inTranslations = true
                                currentTranslationLangPriority = -1
                            }
                            inTranslations && tag == "translation" -> {
                                val typeAttr = attrLocal(parser, "type")?.lowercase().orEmpty()
                                val langAttr = attrLocal(parser, "lang")
                                currentTranslationLangPriority = if (typeAttr.contains("transliterat") || typeAttr.contains("roman")) {
                                    -1
                                } else {
                                    chineseLangPriority(langAttr)
                                }
                            }
                            tag == "transliterations" || tag == "transliteration" -> inTransliterations = true
                            inTranslations && !inTransliterations && tag == "text" -> {
                                val textLang = attrLocal(parser, "lang")
                                val effectivePriority = if (textLang != null) {
                                    chineseLangPriority(textLang)
                                } else if (currentTranslationLangPriority >= 0) {
                                    currentTranslationLangPriority
                                } else {
                                    0
                                }
                                if (effectivePriority >= 0) {
                                    currentTransFor = attrLocal(parser, "for")?.trim()
                                    currentTransBuf.clear()
                                } else {
                                    currentTransFor = null
                                }
                            }
                            tag == "body" -> inBody = true
                            inBody && !inTransliterations && tag == "div" -> inDiv = true
                            inBody && inDiv && !inTransliterations && !inTranslations && tag == "p" -> {
                                val beginStr = attrLocal(parser, "begin")
                                val startParsed = beginStr?.let(::parseTtmlTimeMs)
                                if (startParsed != null) {
                                    val endStr = attrLocal(parser, "end")
                                    val endParsed = endStr?.let(::parseTtmlTimeMs) ?: (startParsed + 4000L)
                                    inP = true
                                    pStartMs = startParsed
                                    pEndMs = maxOf(startParsed + 100L, endParsed)
                                    pKey = attrLocal(parser, "key")?.trim()
                                    pAgent = attrLocal(parser, "agent")?.trim()
                                    pMainText.clear()
                                    pMainSyllables.clear()
                                    pBgText.clear()
                                    pBgSyllables.clear()
                                    spanStack.clear()
                                }
                            }
                            inP && tag == "span" -> {
                                val role = attrLocal(parser, "role")?.lowercase()
                                val isBg = role == "x-bg"
                                val sStart = attrLocal(parser, "begin")?.let(::parseTtmlTimeMs)
                                val sEnd = attrLocal(parser, "end")?.let(::parseTtmlTimeMs)
                                spanStack.addLast(SpanFrame(startMs = sStart, endMs = sEnd, isBg = isBg))
                            }
                        }
                    }

                    org.xmlpull.v1.XmlPullParser.TEXT -> {
                        val text = parser.text.orEmpty()
                        appendText(text)
                    }

                    org.xmlpull.v1.XmlPullParser.END_TAG -> {
                        val tag = localNameOf(parser.name)
                        when {
                            tag == "translations" -> {
                                inTranslations = false
                                currentTranslationLangPriority = -1
                            }
                            tag == "translation" -> {
                                currentTranslationLangPriority = -1
                            }
                            tag == "transliterations" || tag == "transliteration" -> inTransliterations = false
                            currentTransFor != null && tag == "text" -> {
                                val key = currentTransFor!!
                                val txt = currentTransBuf.toString().replace(Regex("""\s+"""), " ").trim()
                                val prio = currentTranslationLangPriority.coerceAtLeast(0)
                                val hasCjk = txt.any { it in '\u4E00'..'\u9FFF' }
                                if (txt.isNotEmpty() && (prio > 0 || hasCjk)) {
                                    val prev = translationsMap[key]
                                    if (prev == null || prio > prev.first) {
                                        translationsMap[key] = prio to txt
                                    }
                                }
                                currentTransFor = null
                                currentTransBuf.clear()
                            }
                            inP && tag == "span" && spanStack.isNotEmpty() -> {
                                val frame = spanStack.removeLast()
                                val rawText = frame.textBuf.toString()
                                val parent = spanStack.lastOrNull()
                                val inBgAfterPop = frame.isBg || isInsideBg()

                                if (frame.isBg) {
                                    if (rawText.isNotBlank() && !frame.emittedChildSpan) {
                                        val cleanBg = rawText.replace(Regex("""\s+"""), " ").trim()
                                        if (pBgText.isNotEmpty() && !pBgText.endsWith(" ")) pBgText.append(" ")
                                        pBgText.append(cleanBg)
                                    }
                                } else if (frame.startMs != null && !frame.emittedChildSpan) {
                                    // Leaf timed span (word / syllable)
                                    val clampedEnd = maxOf(frame.startMs + 50L, frame.endMs ?: (frame.startMs + 300L))
                                    val trimmedCheck = rawText.trim()
                                    val hasLeadingSpace = rawText.firstOrNull()?.isWhitespace() == true
                                    val hasTrailingSpace = rawText.lastOrNull()?.isWhitespace() == true
                                    if (trimmedCheck.isNotEmpty()) {
                                        if (hasLeadingSpace) {
                                            markTrailingSpace(inBgAfterPop)
                                        }
                                        val syl = LyricSyllable(
                                            text = trimmedCheck,
                                            startMs = frame.startMs,
                                            endMs = clampedEnd,
                                            spaceAfter = hasTrailingSpace
                                        )
                                        if (inBgAfterPop) {
                                            pBgSyllables.add(syl)
                                            pBgText.append(trimmedCheck)
                                            if (hasTrailingSpace) pBgText.append(" ")
                                        } else {
                                            pMainSyllables.add(syl)
                                            pMainText.append(trimmedCheck)
                                            if (hasTrailingSpace) pMainText.append(" ")
                                        }
                                        parent?.emittedChildSpan = true
                                    } else if (rawText.any { it.isWhitespace() }) {
                                        // Whitespace-only span attaches spaceAfter to the previous syllable
                                        markTrailingSpace(inBgAfterPop)
                                    }
                                } else if (parent != null) {
                                    parent.textBuf.append(rawText)
                                    if (frame.emittedChildSpan) parent.emittedChildSpan = true
                                } else if (!frame.emittedChildSpan && rawText.isNotEmpty()) {
                                    if (rawText.isBlank()) {
                                        markTrailingSpace(inBgAfterPop)
                                    } else if (inBgAfterPop) {
                                        pBgText.append(rawText)
                                    } else {
                                        pMainText.append(rawText)
                                    }
                                }
                            }
                            inP && tag == "p" -> {
                                inP = false
                                val finalMainText = pMainText.toString()
                                    .replace(Regex("""\s+"""), " ")
                                    .trim()
                                val sortedMainSyls = pMainSyllables
                                    .filter { it.text.trim().isNotEmpty() }
                                    .sortedBy { it.startMs }
                                    .map { it.copy(endMs = maxOf(it.startMs + 50L, it.endMs)) }
                                val sortedBgSyls = pBgSyllables
                                    .filter { it.text.trim().isNotEmpty() }
                                    .sortedBy { it.startMs }
                                    .map { it.copy(endMs = maxOf(it.startMs + 50L, it.endMs)) }
                                val finalBgText = pBgText.toString()
                                    .replace(Regex("""\s+"""), " ")
                                    .trim()
                                    .removeSurrounding("(", ")")
                                    .trim()
                                    .takeIf { it.isNotEmpty() }

                                // If <p> had tail whitespace between timed spans, preserve it on the syllable text
                                if (finalMainText.isNotEmpty()) {
                                    rawList.add(
                                        RawP(
                                            startMs = pStartMs,
                                            endMs = pEndMs,
                                            agent = pAgent,
                                            lineKey = pKey,
                                            text = finalMainText,
                                            syllables = sortedMainSyls,
                                            bgText = finalBgText,
                                            bgSyllables = sortedBgSyls
                                        )
                                    )
                                }
                            }
                            tag == "div" -> inDiv = false
                            tag == "body" -> inBody = false
                        }
                    }
                }
                event = parser.next()
            }
        }.isSuccess

        if (!ok || rawList.isEmpty()) return emptyList()

        // Only enable duet LEFT/RIGHT alignment when 2+ distinct singers exist
        val distinctAgents = rawList.mapNotNull { it.agent }.distinct()
        val isDuet = distinctAgents.size >= 2
        val firstAgent = distinctAgents.firstOrNull()

        return rawList.map { r ->
            val align = when {
                !isDuet || r.agent == null -> LyricAlignment.UNSPECIFIED
                r.agent == firstAgent -> LyricAlignment.LEFT
                else -> LyricAlignment.RIGHT
            }
            val rawTrans = r.lineKey?.let { translationsMap[it]?.second }
            val filteredTrans = rawTrans?.takeUnless {
                com.example.data.model.isRedundantTranslation(r.text, it)
            }
            ParsedLyricEntry(
                startMs = r.startMs,
                explicitEndMs = r.endMs,
                text = r.text,
                translation = filteredTrans,
                pronunciation = null, // Never mix transliteration pinyin spans into lyrics
                backgroundText = r.bgText,
                backgroundSyllables = r.bgSyllables,
                alignment = align, // Kept in data model; layout defaults to LEFT
                syllables = r.syllables,
                isInfoLine = detectInfoLine(r.text)
            )
        }
    }

    /**
     * Detects lyric credit/metadata lines matching Lyricify.Lyrics.Helper InfoLines rules.
     */
    fun detectInfoLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return infoLinePrefixRegex.containsMatchIn(trimmed)
    }

    private fun parseTtmlTimeMs(raw: String): Long? {
        val t = raw.trim()
        if (t.endsWith("s", ignoreCase = true) && !t.contains(":")) {
            val sec = t.dropLast(1).toDoubleOrNull() ?: return null
            return (sec * 1000.0).toLong()
        }
        val parts = t.split(":")
        return when (parts.size) {
            2 -> {
                val min = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                min * 60_000L + (sec * 1000.0).toLong()
            }
            3 -> {
                val hr = parts[0].toLongOrNull() ?: return null
                val min = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                hr * 3_600_000L + min * 60_000L + (sec * 1000.0).toLong()
            }
            else -> t.toDoubleOrNull()?.times(1000.0)?.toLong()
        }
    }

    private fun unescapeXml(s: String): String {
        return s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#10;", "\n")
    }
}
