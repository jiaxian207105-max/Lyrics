package com.example.data.lyrics

import com.example.data.model.LyricLine
import com.example.data.model.LyricSyllable
import com.example.data.model.LyricsDocument

/**
 * Multi-format synced lyrics parser following Lyricify.Lyrics.Helper specifications.
 * Supports:
 * 1. Standard LRC ([mm:ss.xx], [mm:ss.xxx], multi-timestamp lines, metadata tags)
 * 2. Enhanced LRC word-by-word (<mm:ss.xx>word)
 * 3. NetEase YRC word-by-word ([lineStart,lineDur](wordStart,wordDur,0)word) & JSON wrapper
 * 4. QQ Music QRC word-by-word ([lineStart,lineDur]word(wordStart,wordDur)) & XML wrapper
 * 5. KuGou KRC word-by-word ([lineStart,lineDur]<wordOffset,wordDur,0>word) + [language:] translations
 * 6. Apple Music TTML (+ AppleJson wrapper, x-bg background vocals, duet alignment, translations, pronunciations)
 * 7. Lyricify Syllable ([4]word (start,dur)) & Lyricify Lines ([type:LyricifyLines])
 * 8. Spotify JSON (SYLLABLE_SYNCED, LINE_SYNCED, UNSYNCED) & Musixmatch JSON (macro_calls RichSync/Subtitles)
 * 9. Automatic Intro & Interlude detection (♪) & InfoLines credit detection
 */
object LyricsParser {

    const val INSTRUMENTAL_SYMBOL = "♪"
    private const val INTRO_MIN_MS = 1_500L
    private const val INTERLUDE_MIN_GAP_MS = 3_000L
    private const val PLAIN_LINE_ESTIMATED_SING_MS = 4_800L

    private val metaTagRegex = Regex("""^\[([a-zA-Z]+):(.*)]$""")
    private val lrcTimestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val enhancedWordRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>([^<]*)""")
    private val bracketStartDurRegex = Regex("""^\[(\d+),(\d+)](.+)$""")
    private val yrcSyllableRegex = Regex("""\((\d+),(\d+),\d+\)([^(]*)""")
    private val qrcSyllableRegex = Regex("""([^(]+)\((\d+),(\d+)\)""")
    private val krcSyllableRegex = Regex("""<(\d+),(\d+),\d+>([^<]*)""")

    fun parse(
        rawText: String,
        fallbackTitle: String = "未命名歌曲",
        fallbackArtist: String = "未知演出者",
        fallbackAlbum: String = "",
        fallbackDurationMs: Long = 0L,
        id: Long = 0L,
        translationLrc: String? = null
    ): LyricsDocument {
        val normalizedRaw = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val (unwrapped, wrappedFormat) = LyricifyFormatDecoders.unwrapEnvelope(normalizedRaw)
        val normalized = unwrapped.replace("\r\n", "\n").replace("\r", "\n")

        // 1. Check Spotify JSON (SYLLABLE_SYNCED / LINE_SYNCED / UNSYNCED)
        LyricifyFormatDecoders.tryParseSpotifyJson(normalized)?.let { decoded ->
            return finalizeDocument(
                parsedEntries = decoded.entries,
                title = fallbackTitle,
                artist = fallbackArtist,
                album = fallbackAlbum,
                offsetMs = 0L,
                detectedFormat = decoded.formatLabel,
                fallbackDurationMs = fallbackDurationMs,
                id = id,
                rawText = rawText,
                translationLrc = translationLrc
            )
        }

        // 2. Check Musixmatch JSON (macro_calls RichSync / Subtitles / Lyrics)
        LyricifyFormatDecoders.tryParseMusixmatchJson(normalized)?.let { decoded ->
            return finalizeDocument(
                parsedEntries = decoded.entries,
                title = fallbackTitle,
                artist = fallbackArtist,
                album = fallbackAlbum,
                offsetMs = 0L,
                detectedFormat = decoded.formatLabel,
                fallbackDurationMs = fallbackDurationMs,
                id = id,
                rawText = rawText,
                translationLrc = translationLrc
            )
        }

        // 3. Check TTML XML (including Apple Music extensions: x-bg, agent, translations, transliterations)
        if (normalized.contains("<tt", ignoreCase = true) && normalized.contains("<p", ignoreCase = true)) {
            val ttmlEntries = LyricifyFormatDecoders.parseTtmlDocumentEntries(normalized)
            if (ttmlEntries.isNotEmpty()) {
                val hasWord = ttmlEntries.any { it.syllables.isNotEmpty() }
                return finalizeDocument(
                    parsedEntries = ttmlEntries,
                    title = fallbackTitle,
                    artist = fallbackArtist,
                    album = fallbackAlbum,
                    offsetMs = 0L,
                    detectedFormat = wrappedFormat ?: if (hasWord) "TTML 逐字" else "TTML",
                    fallbackDurationMs = fallbackDurationMs,
                    id = id,
                    rawText = rawText,
                    translationLrc = translationLrc
                )
            }
        }

        val rawLines = normalized.split("\n")
        var title = fallbackTitle
        var artist = fallbackArtist
        var album = fallbackAlbum
        var offsetMs = 0L
        var isLyricifyLinesMode = normalized.contains("[type:LyricifyLines]", ignoreCase = true)
        var krcLanguageTranslations: List<String>? = null

        val parsedEntries = mutableListOf<ParsedLyricEntry>()
        var detectedFormat = wrappedFormat ?: if (isLyricifyLinesMode) "Lyricify Lines" else "LRC"

        for (line in rawLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            // Skip NetEase JSON metadata lines inside YRC
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) continue

            // Decode KuGou KRC embedded Base64 translations `[language:...]`
            if (trimmed.startsWith("[language:", ignoreCase = true) && trimmed.endsWith("]")) {
                val payload = trimmed.substringAfter(":").removeSuffix("]").trim()
                if (payload.isNotEmpty()) {
                    krcLanguageTranslations = LyricifyFormatDecoders.decodeKrcLanguageTranslations(payload)
                }
                continue
            }

            // Lyricify Lines mode: `[startMs,endMs]text` (second number is endMs, NOT duration)
            if (isLyricifyLinesMode) {
                val llEntry = LyricifyFormatDecoders.tryParseLyricifyLinesEntry(trimmed)
                if (llEntry != null) {
                    detectedFormat = "Lyricify Lines"
                    parsedEntries.add(llEntry)
                    continue
                }
            }

            // Check Lyricify Syllable: `[type]word (startMs,durMs)...` (also handles LsMixQrcDemo)
            val lsEntry = LyricifyFormatDecoders.tryParseLyricifySyllableLine(trimmed)
            if (lsEntry != null) {
                detectedFormat = if (detectedFormat.contains("QRC")) "QRC / Lyricify" else "Lyricify 逐字"
                parsedEntries.add(lsEntry)
                continue
            }

            // Check [startMs,durationMs]... formats (YRC, KRC, QRC)
            val sdMatch = bracketStartDurRegex.matchEntire(trimmed)
            if (sdMatch != null) {
                val lineStart = sdMatch.groupValues[1].toLongOrNull() ?: continue
                val lineDur = sdMatch.groupValues[2].toLongOrNull() ?: 3500L
                val body = sdMatch.groupValues[3]

                // 1. NetEase YRC: (start,dur,0)word
                val yrcMatches = yrcSyllableRegex.findAll(body).toList()
                if (yrcMatches.isNotEmpty()) {
                    val syllables = mutableListOf<LyricSyllable>()
                    yrcMatches.forEach { m ->
                        val sStart = m.groupValues[1].toLongOrNull() ?: return@forEach
                        val sDur = m.groupValues[2].toLongOrNull() ?: 250L
                        val rawWord = m.groupValues[3]
                        val clean = rawWord.trim()
                        if (clean.isEmpty()) {
                            if (rawWord.any { it.isWhitespace() } && syllables.isNotEmpty()) {
                                val last = syllables.last()
                                syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                            }
                            return@forEach
                        }
                        if (rawWord.first().isWhitespace() && syllables.isNotEmpty()) {
                            val last = syllables.last()
                            syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                        }
                        syllables.add(
                            LyricSyllable(
                                text = clean,
                                startMs = sStart,
                                endMs = sStart + sDur.coerceAtLeast(60L),
                                spaceAfter = rawWord.last().isWhitespace()
                            )
                        )
                    }
                    val joined = buildString {
                        syllables.forEachIndexed { idx, s ->
                            append(s.text)
                            if (s.spaceAfter && idx < syllables.lastIndex) append(' ')
                        }
                    }.trim()
                    if (joined.isNotEmpty()) {
                        detectedFormat = "YRC 逐字"
                        parsedEntries.add(
                            ParsedLyricEntry(
                                startMs = lineStart,
                                explicitEndMs = lineStart + lineDur,
                                text = joined,
                                syllables = syllables,
                                isInfoLine = LyricifyFormatDecoders.detectInfoLine(joined)
                            )
                        )
                    }
                    continue
                }

                // 2. KuGou KRC: <offset,dur,0>word
                val krcMatches = krcSyllableRegex.findAll(body).toList()
                if (krcMatches.isNotEmpty()) {
                    val syllables = mutableListOf<LyricSyllable>()
                    krcMatches.forEach { m ->
                        val relStart = m.groupValues[1].toLongOrNull() ?: return@forEach
                        val sDur = m.groupValues[2].toLongOrNull() ?: 250L
                        val rawWord = m.groupValues[3]
                        val clean = rawWord.trim()
                        if (clean.isEmpty()) {
                            if (rawWord.any { it.isWhitespace() } && syllables.isNotEmpty()) {
                                val last = syllables.last()
                                syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                            }
                            return@forEach
                        }
                        if (rawWord.first().isWhitespace() && syllables.isNotEmpty()) {
                            val last = syllables.last()
                            syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                        }
                        val absStart = lineStart + relStart
                        syllables.add(
                            LyricSyllable(
                                text = clean,
                                startMs = absStart,
                                endMs = absStart + sDur.coerceAtLeast(60L),
                                spaceAfter = rawWord.last().isWhitespace()
                            )
                        )
                    }
                    val joined = buildString {
                        syllables.forEachIndexed { idx, s ->
                            append(s.text)
                            if (s.spaceAfter && idx < syllables.lastIndex) append(' ')
                        }
                    }.trim()
                    if (joined.isNotEmpty()) {
                        detectedFormat = "KRC 逐字"
                        parsedEntries.add(
                            ParsedLyricEntry(
                                startMs = lineStart,
                                explicitEndMs = lineStart + lineDur,
                                text = joined,
                                syllables = syllables,
                                isInfoLine = LyricifyFormatDecoders.detectInfoLine(joined)
                            )
                        )
                    }
                    continue
                }

                // 3. QQ Music QRC: word(start,dur)
                val qrcMatches = qrcSyllableRegex.findAll(body).toList()
                if (qrcMatches.isNotEmpty()) {
                    val syllables = mutableListOf<LyricSyllable>()
                    qrcMatches.forEach { m ->
                        val rawWord = m.groupValues[1]
                        val sStart = m.groupValues[2].toLongOrNull() ?: return@forEach
                        val sDur = m.groupValues[3].toLongOrNull() ?: 250L
                        val clean = rawWord.trim()
                        if (clean.isEmpty()) {
                            if (rawWord.any { it.isWhitespace() } && syllables.isNotEmpty()) {
                                val last = syllables.last()
                                syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                            }
                            return@forEach
                        }
                        if (rawWord.first().isWhitespace() && syllables.isNotEmpty()) {
                            val last = syllables.last()
                            syllables[syllables.lastIndex] = last.copy(spaceAfter = true)
                        }
                        syllables.add(
                            LyricSyllable(
                                text = clean,
                                startMs = sStart,
                                endMs = sStart + sDur.coerceAtLeast(60L),
                                spaceAfter = rawWord.last().isWhitespace()
                            )
                        )
                    }
                    val joined = buildString {
                        syllables.forEachIndexed { idx, s ->
                            append(s.text)
                            if (s.spaceAfter && idx < syllables.lastIndex) append(' ')
                        }
                    }.trim()
                    if (joined.isNotEmpty()) {
                        detectedFormat = if (detectedFormat.contains("Lyricify")) "QRC / Lyricify" else "QRC 逐字"
                        parsedEntries.add(
                            ParsedLyricEntry(
                                startMs = lineStart,
                                explicitEndMs = lineStart + lineDur,
                                text = joined,
                                syllables = syllables,
                                isInfoLine = LyricifyFormatDecoders.detectInfoLine(joined)
                            )
                        )
                    }
                    continue
                }
            }

            // Check Standard & Enhanced LRC timestamps
            val timeMatches = lrcTimestampRegex.findAll(trimmed).toList()
            if (timeMatches.isNotEmpty()) {
                val lastMatchEnd = timeMatches.last().range.last + 1
                val content = trimmed.substring(lastMatchEnd).trim()

                val isInstrumentalMarker = content.isEmpty() ||
                    content == INSTRUMENTAL_SYMBOL ||
                    content == "🎵" ||
                    content == "🎶" ||
                    content.equals("instrumental", ignoreCase = true) ||
                    content == "間奏" ||
                    content == "前奏" ||
                    content == "纯音乐，请欣赏" ||
                    content == "純音樂，請欣賞"

                if (isInstrumentalMarker) {
                    for (match in timeMatches) {
                        val startMs = parseTimestampToMs(
                            match.groupValues[1],
                            match.groupValues[2],
                            match.groupValues[3]
                        )
                        parsedEntries.add(
                            ParsedLyricEntry(
                                startMs = startMs,
                                explicitEndMs = null,
                                text = INSTRUMENTAL_SYMBOL,
                                isExplicitBreak = true
                            )
                        )
                    }
                    continue
                }

                val wordMatches = enhancedWordRegex.findAll(content).toList()
                val syllables = if (wordMatches.isNotEmpty()) {
                    detectedFormat = "ELRC 逐字"
                    val list = mutableListOf<LyricSyllable>()
                    wordMatches.forEachIndexed { idx, match ->
                        val sStart = parseTimestampToMs(
                            match.groupValues[1],
                            match.groupValues[2],
                            match.groupValues[3]
                        )
                        val rawWord = match.groupValues[4]
                        val clean = rawWord.trim()
                        val nextStart = if (idx + 1 < wordMatches.size) {
                            parseTimestampToMs(
                                wordMatches[idx + 1].groupValues[1],
                                wordMatches[idx + 1].groupValues[2],
                                wordMatches[idx + 1].groupValues[3]
                            )
                        } else {
                            sStart + 650L
                        }
                        if (clean.isEmpty()) {
                            if (rawWord.any { it.isWhitespace() } && list.isNotEmpty()) {
                                val last = list.last()
                                list[list.lastIndex] = last.copy(spaceAfter = true)
                            }
                        } else {
                            if (rawWord.first().isWhitespace() && list.isNotEmpty()) {
                                val last = list.last()
                                list[list.lastIndex] = last.copy(spaceAfter = true)
                            }
                            list.add(
                                LyricSyllable(
                                    text = clean,
                                    startMs = sStart,
                                    endMs = maxOf(sStart + 120L, nextStart),
                                    spaceAfter = rawWord.last().isWhitespace()
                                )
                            )
                        }
                    }
                    list
                } else {
                    emptyList()
                }

                val cleanText = if (syllables.isNotEmpty()) {
                    buildString {
                        syllables.forEachIndexed { idx, s ->
                            append(s.text)
                            if (s.spaceAfter && idx < syllables.lastIndex) append(' ')
                        }
                    }.trim()
                } else {
                    content
                }

                for (match in timeMatches) {
                    val startMs = parseTimestampToMs(
                        match.groupValues[1],
                        match.groupValues[2],
                        match.groupValues[3]
                    )
                    parsedEntries.add(
                        ParsedLyricEntry(
                            startMs = startMs,
                            explicitEndMs = syllables.lastOrNull()?.endMs,
                            text = cleanText,
                            syllables = syllables,
                            isInfoLine = LyricifyFormatDecoders.detectInfoLine(cleanText)
                        )
                    )
                }
                continue
            }

            // Metadata tags
            val metaMatch = metaTagRegex.matchEntire(trimmed)
            if (metaMatch != null) {
                val key = metaMatch.groupValues[1].lowercase()
                val value = metaMatch.groupValues[2].trim()
                if (value.isNotEmpty()) {
                    when (key) {
                        "ti" -> if (fallbackTitle.isBlank() || fallbackTitle == "未命名歌曲") title = value
                        "ar" -> if (fallbackArtist.isBlank() || fallbackArtist == "未知演出者") artist = value
                        "al" -> if (fallbackAlbum.isBlank()) album = value
                        "offset" -> offsetMs = value.toLongOrNull() ?: 0L
                    }
                }
            }
        }

        // Plain-text fallback
        if (parsedEntries.isEmpty()) {
            val plainLines = rawLines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("[") }
            if (plainLines.isNotEmpty()) {
                detectedFormat = "純文字"
                val stepMs = if (fallbackDurationMs > 10_000L) {
                    (fallbackDurationMs / plainLines.size).coerceIn(2500L, 6000L)
                } else {
                    3800L
                }
                plainLines.forEachIndexed { idx, text ->
                    val start = idx * stepMs
                    parsedEntries.add(
                        ParsedLyricEntry(
                            startMs = start,
                            explicitEndMs = start + stepMs,
                            text = text,
                            isInfoLine = LyricifyFormatDecoders.detectInfoLine(text)
                        )
                    )
                }
            }
        }

        // Attach KuGou KRC embedded [language:...] translations in exact original line order
        val finalEntries = if (krcLanguageTranslations != null && parsedEntries.isNotEmpty()) {
            parsedEntries.mapIndexed { idx, entry ->
                val tr = krcLanguageTranslations.getOrNull(idx)?.trim()?.takeIf { it.isNotEmpty() }
                if (tr != null && entry.translation == null && !entry.isExplicitBreak) {
                    entry.copy(translation = tr)
                } else entry
            }
        } else {
            parsedEntries
        }

        return finalizeDocument(
            parsedEntries = finalEntries,
            title = title,
            artist = artist,
            album = album,
            offsetMs = offsetMs,
            detectedFormat = detectedFormat,
            fallbackDurationMs = fallbackDurationMs,
            id = id,
            rawText = rawText,
            translationLrc = translationLrc
        )
    }

    /**
     * Generates smooth weighted syllable timings for standard line-synced LRC lines
     * so every song supports smooth word-by-word / character-by-character karaoke sweep.
     */
    fun buildInterpolatedSyllables(line: LyricLine): List<LyricSyllable> {
        if (line.syllables.isNotEmpty()) return line.syllables
        if (line.isInstrumental || line.text.isBlank()) return emptyList()

        val tokens = tokenizeForWordSync(line.text)
        if (tokens.isEmpty()) return emptyList()

        val totalSpan = (line.endMs - line.startMs).coerceIn(800L, 6_500L)
        val effectiveSingSpan = (totalSpan * 0.88f).toLong().coerceAtLeast(600L)
        val weights = tokens.map { token ->
            val trimmed = token.trim()
            when {
                trimmed.isEmpty() -> 0.25f
                trimmed.length == 1 && trimmed[0].code > 127 -> 1.15f // CJK char
                else -> (0.7f + trimmed.length * 0.16f).coerceIn(0.7f, 2.2f)
            }
        }
        val weightSum = weights.sum().coerceAtLeast(1f)
        var cursor = line.startMs.toFloat()

        return tokens.mapIndexed { idx, token ->
            val dur = (effectiveSingSpan * (weights[idx] / weightSum)).coerceAtLeast(80f)
            val sStart = cursor.toLong()
            val sEnd = (cursor + dur).toLong()
            cursor += dur
            LyricSyllable(text = token, startMs = sStart, endMs = maxOf(sStart + 60L, sEnd))
        }
    }

    private fun tokenizeForWordSync(text: String): List<String> {
        val result = mutableListOf<String>()
        val latinBuffer = StringBuilder()

        fun flushLatin() {
            if (latinBuffer.isNotEmpty()) {
                result.add(latinBuffer.toString())
                latinBuffer.clear()
            }
        }

        for (ch in text) {
            if (ch.code > 127) {
                flushLatin()
                result.add(ch.toString())
            } else if (ch == ' ') {
                latinBuffer.append(ch)
                flushLatin()
            } else {
                latinBuffer.append(ch)
            }
        }
        flushLatin()
        return result
    }

    private fun finalizeDocument(
        parsedEntries: List<ParsedLyricEntry>,
        title: String,
        artist: String,
        album: String,
        offsetMs: Long,
        detectedFormat: String,
        fallbackDurationMs: Long,
        id: Long,
        rawText: String,
        translationLrc: String?
    ): LyricsDocument {
        val sorted = parsedEntries.sortedBy { it.startMs }
        val merged = mutableListOf<LyricLine>()

        for (entry in sorted) {
            val previous = merged.lastOrNull()
            if (entry.isExplicitBreak) {
                if (previous != null && previous.isInstrumental) continue
                merged.add(
                    LyricLine(
                        startMs = entry.startMs,
                        endMs = entry.explicitEndMs ?: (entry.startMs + 3000L),
                        text = INSTRUMENTAL_SYMBOL,
                        translation = null,
                        syllables = emptyList(),
                        isInstrumental = true
                    )
                )
            } else if (
                entry.backgroundText == "__IS_BG_VOCAL__" &&
                previous != null &&
                !previous.isInstrumental &&
                entry.startMs <= previous.endMs + 2_200L
            ) {
                // Attach Lyricify [7] background vocal to overlapping main lyric line
                val combinedBg = listOfNotNull(previous.backgroundText, entry.text).joinToString(" / ")
                merged[merged.lastIndex] = previous.copy(
                    backgroundText = combinedBg,
                    backgroundSyllables = previous.backgroundSyllables + entry.syllables,
                    endMs = maxOf(previous.endMs, entry.explicitEndMs ?: previous.endMs)
                )
            } else if (
                previous != null &&
                !previous.isInstrumental &&
                kotlin.math.abs(previous.startMs - entry.startMs) <= 40L &&
                previous.translation == null &&
                entry.syllables.isEmpty()
            ) {
                merged[merged.lastIndex] = previous.copy(translation = entry.text)
            } else {
                merged.add(
                    LyricLine(
                        startMs = entry.startMs,
                        endMs = entry.explicitEndMs ?: (entry.startMs + PLAIN_LINE_ESTIMATED_SING_MS),
                        text = entry.text,
                        translation = entry.translation,
                        pronunciation = entry.pronunciation,
                        backgroundText = entry.backgroundText?.takeUnless { it == "__IS_BG_VOCAL__" },
                        backgroundSyllables = entry.backgroundSyllables,
                        alignment = entry.alignment,
                        syllables = entry.syllables,
                        isInstrumental = false,
                        isInfoLine = entry.isInfoLine
                    )
                )
            }
        }

        // Attach external translation track if provided (e.g., NetEase tlyric / QQ trans)
        // and reject any translation that merely duplicates the original line
        if (!translationLrc.isNullOrBlank()) {
            val transMap = parseTranslationMap(translationLrc)
            for (i in merged.indices) {
                val line = merged[i]
                if (!line.isInstrumental && line.translation == null) {
                    val closest = transMap.minByOrNull { (ts, _) -> kotlin.math.abs(ts - line.startMs) }
                    if (closest != null && kotlin.math.abs(closest.key - line.startMs) <= 350L &&
                        !com.example.data.model.isRedundantTranslation(line.text, closest.value, line.pronunciation)
                    ) {
                        merged[i] = line.copy(translation = closest.value)
                    }
                }
            }
        }
        for (i in merged.indices) {
            val line = merged[i]
            if (line.translation != null &&
                com.example.data.model.isRedundantTranslation(line.text, line.translation, line.pronunciation)
            ) {
                merged[i] = line.copy(translation = null)
            }
        }

        // Insert Intro & Interlude music-note placeholders
        val withBreaks = mutableListOf<LyricLine>()

        val firstLine = merged.firstOrNull()
        if (firstLine != null && !firstLine.isInstrumental && firstLine.startMs >= INTRO_MIN_MS) {
            withBreaks.add(
                LyricLine(
                    startMs = 0L,
                    endMs = firstLine.startMs,
                    text = INSTRUMENTAL_SYMBOL,
                    translation = null,
                    syllables = emptyList(),
                    isInstrumental = true
                )
            )
        }

        for (i in merged.indices) {
            val line = merged[i]
            val next = merged.getOrNull(i + 1)

            if (line.isInstrumental) {
                val breakEnd = next?.startMs ?: maxOf(fallbackDurationMs, line.startMs + 4000L)
                if (breakEnd > line.startMs + 400L) {
                    withBreaks.add(line.copy(endMs = breakEnd))
                }
                continue
            }

            if (next != null) {
                val gapTotal = next.startMs - line.startMs
                val naturalEnd = if (line.syllables.isNotEmpty()) {
                    line.syllables.last().endMs
                } else {
                    val estimated = (2_200L + line.text.length * 190L).coerceIn(3_200L, 6_200L)
                    line.startMs + estimated
                }

                val silentGap = next.startMs - naturalEnd
                if (!next.isInstrumental && silentGap >= INTERLUDE_MIN_GAP_MS && gapTotal >= 6_500L) {
                    val clampedEnd = naturalEnd.coerceAtMost(next.startMs - INTERLUDE_MIN_GAP_MS)
                    withBreaks.add(line.copy(endMs = maxOf(line.startMs + 500L, clampedEnd)))
                    withBreaks.add(
                        LyricLine(
                            startMs = maxOf(line.startMs + 500L, clampedEnd),
                            endMs = next.startMs,
                            text = INSTRUMENTAL_SYMBOL,
                            translation = null,
                            syllables = emptyList(),
                            isInstrumental = true
                        )
                    )
                } else {
                    withBreaks.add(line.copy(endMs = maxOf(line.startMs + 500L, next.startMs)))
                }
            } else {
                val finalEnd = if (line.syllables.isNotEmpty()) {
                    maxOf(line.syllables.last().endMs, line.startMs + 2500L)
                } else {
                    line.startMs + 4500L
                }
                val docEnd = maxOf(fallbackDurationMs, finalEnd)
                withBreaks.add(line.copy(endMs = finalEnd))
                if (docEnd - finalEnd >= 4_000L) {
                    withBreaks.add(
                        LyricLine(
                            startMs = finalEnd,
                            endMs = docEnd,
                            text = INSTRUMENTAL_SYMBOL,
                            translation = null,
                            syllables = emptyList(),
                            isInstrumental = true
                        )
                    )
                }
            }
        }

        val computedDuration = maxOf(
            fallbackDurationMs,
            withBreaks.lastOrNull()?.endMs ?: 0L
        )

        return LyricsDocument(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = computedDuration,
            offsetMs = offsetMs,
            lines = withBreaks,
            formatLabel = detectedFormat,
            rawLrc = rawText
        )
    }

    private fun parseTranslationMap(rawLrc: String): Map<Long, String> {
        val map = mutableMapOf<Long, String>()
        rawLrc.replace("\r\n", "\n").split("\n").forEach { line ->
            val trimmed = line.trim()
            val matches = lrcTimestampRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val content = trimmed.substring(matches.last().range.last + 1).trim()
                if (content.isNotEmpty()) {
                    for (m in matches) {
                        val ts = parseTimestampToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                        map[ts] = content
                    }
                }
            }
        }
        return map
    }

    private fun parseTimestampToMs(minStr: String, secStr: String, fracStr: String): Long {
        val minutes = minStr.toLongOrNull() ?: 0L
        val seconds = secStr.toLongOrNull() ?: 0L
        val millis = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000L + seconds * 1000L + millis
    }
}
