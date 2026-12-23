package com.example.data.remote

import android.util.Base64
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.SourceFetchLog
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OnlineLyricCandidate(
    val uid: String,
    val provider: LyricsProviderFilter,
    val providerBadge: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
    val rawLyrics: String? = null,
    val translationLrc: String? = null,
    val hasWordTiming: Boolean = false,
    val isSynced: Boolean = true,
    val providerSongId: String = "",
    val extraHash: String = ""
)

data class ResolvedOnlineLyrics(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val rawLyrics: String,
    val translationLrc: String?,
    val sourceLabel: String,
    val coverUrl: String?,
    val hasWordTiming: Boolean
)

data class AutoFetchOutcome(
    val lyrics: ResolvedOnlineLyrics?,
    val logs: List<SourceFetchLog>
)

data class MatchedSourceCandidate(
    val id: String,
    val provider: LyricsProviderFilter,
    val sourceLabel: String,
    val timingType: String,
    val hasWordTiming: Boolean,
    val lineCount: Int,
    val wordCount: Int,
    val matchedTitle: String,
    val matchedArtist: String,
    val lyrics: ResolvedOnlineLyrics
)

/**
 * Zero-config multi-source synced lyrics aggregator following the PDF word-first spec:
 * 1. BiniLyrics / lrc.red TTML (`timing_type == "word"`)
 * 2. BetterLyrics TTML (`itunes:timing` Word/Syllable)
 * 3. BetterLyrics Portato / QQ QRC (`<QrcInfos>` XML envelope)
 * 4. Unison (word/syllable with submitter attribution)
 * 5. NetEase Cloud Music YRC (`cloudsearch/pc` + `song/lyric?lv=-1&kv=-1&tv=-1&yv=-1`)
 * 6. Line fallback (LRCLIB) — strictly disabled when `lineSourcesEnabled == false`
 */
object MultiSourceLyricsProvider {

    private val _lastFetchLogs = MutableStateFlow<List<SourceFetchLog>>(emptyList())
    val lastFetchLogs: StateFlow<List<SourceFetchLog>> = _lastFetchLogs.asStateFlow()

    private val _matchedSourceCandidates = MutableStateFlow<List<MatchedSourceCandidate>>(emptyList())
    val matchedSourceCandidates: StateFlow<List<MatchedSourceCandidate>> = _matchedSourceCandidates.asStateFlow()

    private val _isProbingAllSources = MutableStateFlow(false)
    val isProbingAllSources: StateFlow<Boolean> = _isProbingAllSources.asStateFlow()

    fun clearCurrentTrackFetchState() {
        _lastFetchLogs.value = emptyList()
        _matchedSourceCandidates.value = emptyList()
        _isProbingAllSources.value = false
    }

    fun seedCachedCandidate(document: com.example.data.model.LyricsDocument) {
        if (document.lines.isEmpty() || document.title.isBlank()) return
        val label = document.sourceLabel.ifBlank { document.formatLabel }
        val inferredProvider = when {
            label.contains("BiniLyrics", ignoreCase = true) -> LyricsProviderFilter.BINILYRICS
            label.contains("BetterLyrics QQ", ignoreCase = true) || label.contains("QRC", ignoreCase = true) -> LyricsProviderFilter.BETTER_LYRICS_QQ
            label.contains("BetterLyrics", ignoreCase = true) -> LyricsProviderFilter.BETTER_LYRICS
            label.contains("Unison", ignoreCase = true) -> LyricsProviderFilter.UNISON
            label.contains("網易", ignoreCase = true) || label.contains("YRC", ignoreCase = true) -> LyricsProviderFilter.NETEASE
            label.contains("QQ", ignoreCase = true) -> LyricsProviderFilter.QQ_MUSIC
            label.contains("lrc.red", ignoreCase = true) -> LyricsProviderFilter.LRC_RED
            label.contains("LRCLIB", ignoreCase = true) -> LyricsProviderFilter.LRCLIB
            label.contains("Apple", ignoreCase = true) -> LyricsProviderFilter.APPLE_MUSIC
            label.contains("Musixmatch", ignoreCase = true) -> LyricsProviderFilter.MUSIXMATCH
            else -> LyricsProviderFilter.ALL
        }
        val realWord = document.hasWordTiming
        val wordCount = document.lines.sumOf { it.syllables.size }
        val lineCount = document.lines.count { !it.isInstrumental }
        val candidate = MatchedSourceCandidate(
            id = "cached|${inferredProvider.name}|${label}|$lineCount",
            provider = inferredProvider,
            sourceLabel = label,
            timingType = if (realWord) "word" else "line",
            hasWordTiming = realWord,
            lineCount = lineCount,
            wordCount = wordCount,
            matchedTitle = document.title,
            matchedArtist = document.artist,
            lyrics = ResolvedOnlineLyrics(
                title = document.title,
                artist = document.artist,
                album = document.album,
                durationMs = document.durationMs,
                rawLyrics = document.rawLrc,
                translationLrc = null,
                sourceLabel = label,
                coverUrl = null,
                hasWordTiming = realWord
            )
        )
        recordMatchedCandidate(candidate)
    }

    private fun toMatchedCandidate(
        provider: LyricsProviderFilter,
        resolved: ResolvedOnlineLyrics
    ): MatchedSourceCandidate {
        val parsed = com.example.data.lyrics.LyricsParser.parse(
            rawText = resolved.rawLyrics,
            fallbackTitle = resolved.title,
            fallbackArtist = resolved.artist,
            fallbackAlbum = resolved.album,
            fallbackDurationMs = resolved.durationMs
        )
        val realWord = parsed.hasWordTiming || resolved.hasWordTiming
        val wordCount = parsed.lines.sumOf { it.syllables.size }
        val lineCount = parsed.lines.count { !it.isInstrumental }
        val normalizedLabel = normalizeSourceTimingLabel(resolved.sourceLabel, realWord)
        return MatchedSourceCandidate(
            id = "${provider.name}|${normalizedLabel}|${resolved.title.lowercase()}|$lineCount",
            provider = provider,
            sourceLabel = normalizedLabel,
            timingType = if (realWord) "word" else "line",
            hasWordTiming = realWord,
            lineCount = lineCount,
            wordCount = wordCount,
            matchedTitle = resolved.title,
            matchedArtist = resolved.artist,
            lyrics = resolved.copy(sourceLabel = normalizedLabel, hasWordTiming = realWord)
        )
    }

    private fun recordMatchedCandidate(candidate: MatchedSourceCandidate) {
        val current = _matchedSourceCandidates.value
        val updated = buildList {
            var replaced = false
            for (existing in current) {
                if (existing.provider == candidate.provider) {
                    add(candidate)
                    replaced = true
                } else {
                    add(existing)
                }
            }
            if (!replaced) add(candidate)
        }
        _matchedSourceCandidates.value = updated
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()
    }

    suspend fun search(
        query: String,
        filter: LyricsProviderFilter,
        appleMusicToken: String = "",
        musixmatchToken: String = "",
        sourceConfigs: List<com.example.data.model.LyricSourceConfig> = com.example.data.model.LyricSourceConfig.defaults()
    ): List<OnlineLyricCandidate> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()

        val providers = when (filter) {
            LyricsProviderFilter.ALL -> sourceConfigs
                .filter { it.enabled }
                .map { it.provider }
                .filter { it != LyricsProviderFilter.APPLE_MUSIC || appleMusicToken.isNotBlank() }
            else -> listOf(filter)
        }

        val queryVariants = queryVariantsForSearch(trimmed)

        val deferred = providers.map { provider ->
            val wordEnabled = sourceConfigs.find { it.provider == provider }?.wordByWordEnabled ?: true
            async {
                withTimeoutOrNull(11_000L) {
                    var found: List<OnlineLyricCandidate> = emptyList()
                    for (q in queryVariants) {
                        val batch = when (provider) {
                            LyricsProviderFilter.BETTER_LYRICS,
                            LyricsProviderFilter.BETTER_LYRICS_QQ,
                            LyricsProviderFilter.UNISON ->
                                BetterLyricsProvider.searchAsCandidates(provider, q)
                            LyricsProviderFilter.BINILYRICS ->
                                BiniLyricsProvider.search(q)
                            LyricsProviderFilter.APPLE_MUSIC ->
                                AppleMusicLyricsProvider.search(q, appleMusicToken)
                            LyricsProviderFilter.AMLL ->
                                AmllLyricsProvider.search(q)
                            LyricsProviderFilter.LRC_RED ->
                                LrcRedLyricsProvider.search(q)
                            LyricsProviderFilter.MUSIXMATCH ->
                                MusixmatchLyricsProvider.search(q, musixmatchToken)
                            LyricsProviderFilter.NETEASE -> searchNetEase(q)
                            LyricsProviderFilter.QQ_MUSIC -> searchQQMusic(q)
                            LyricsProviderFilter.LRCLIB -> searchLrcLib(q)
                            LyricsProviderFilter.LYRICS_PLUS,
                            LyricsProviderFilter.ALL -> emptyList()
                        }
                        if (batch.isNotEmpty()) {
                            found = batch
                            break
                        }
                    }
                    found.map { c ->
                        if (!wordEnabled && c.hasWordTiming) {
                            c.copy(
                                hasWordTiming = false,
                                providerBadge = c.providerBadge.replace("逐字", "逐行")
                            )
                        } else c
                    }
                }.orEmpty()
            }
        }

        deferred.awaitAll().flatten()
    }

    suspend fun resolveLyrics(
        candidate: OnlineLyricCandidate,
        appleMusicToken: String = "",
        musixmatchToken: String = "",
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = false
    ): ResolvedOnlineLyrics? {
        val resolved = if (!candidate.rawLyrics.isNullOrBlank()) {
            val isWord = candidate.hasWordTiming && allowWordByWord
            if (requireWordTiming && !isWord) return null
            ResolvedOnlineLyrics(
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationMs = candidate.durationMs,
                rawLyrics = candidate.rawLyrics,
                translationLrc = candidate.translationLrc,
                sourceLabel = normalizeSourceTimingLabel(candidate.provider.label, isWord),
                coverUrl = candidate.coverUrl,
                hasWordTiming = isWord
            )
        } else {
            when (candidate.provider) {
                LyricsProviderFilter.BETTER_LYRICS ->
                    BetterLyricsProvider.findBestTtml(
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album,
                        durationMs = candidate.durationMs,
                        requireWordTiming = true
                    )
                LyricsProviderFilter.BETTER_LYRICS_QQ ->
                    BetterLyricsProvider.findBestQqQrc(
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album,
                        durationMs = candidate.durationMs
                    )
                LyricsProviderFilter.UNISON ->
                    BetterLyricsProvider.findBestUnison(
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album,
                        durationMs = candidate.durationMs
                    )
                LyricsProviderFilter.BINILYRICS ->
                    BiniLyricsProvider.fetchLyrics(
                        candidate,
                        allowWordByWord = allowWordByWord,
                        requireWordTiming = requireWordTiming
                    )
                LyricsProviderFilter.APPLE_MUSIC ->
                    AppleMusicLyricsProvider.fetchLyrics(candidate, appleMusicToken)
                LyricsProviderFilter.AMLL ->
                    AmllLyricsProvider.fetchLyrics(candidate)
                LyricsProviderFilter.LRC_RED ->
                    LrcRedLyricsProvider.fetchLyrics(
                        candidate,
                        preferWordByWord = allowWordByWord,
                        requireWordTiming = requireWordTiming
                    )
                LyricsProviderFilter.MUSIXMATCH ->
                    MusixmatchLyricsProvider.fetchLyrics(candidate, musixmatchToken)
                LyricsProviderFilter.NETEASE ->
                    fetchNetEaseLyrics(candidate, allowWordByWord, requireWordTiming)
                LyricsProviderFilter.QQ_MUSIC ->
                    fetchQQMusicLyrics(candidate, allowWordByWord, requireWordTiming)
                LyricsProviderFilter.LRCLIB,
                LyricsProviderFilter.LYRICS_PLUS,
                LyricsProviderFilter.ALL -> null
            }
        } ?: return null

        if (requireWordTiming && !resolved.hasWordTiming) return null

        return if (!allowWordByWord && resolved.hasWordTiming) {
            resolved.copy(
                hasWordTiming = false,
                rawLyrics = stripWordTimingTags(resolved.rawLyrics),
                sourceLabel = normalizeSourceTimingLabel(resolved.sourceLabel, hasWordTiming = false)
            )
        } else {
            resolved.copy(
                sourceLabel = normalizeSourceTimingLabel(resolved.sourceLabel, resolved.hasWordTiming)
            )
        }
    }

    private fun normalizeSourceTimingLabel(rawSource: String, hasWordTiming: Boolean): String {
        val providerName = rawSource
            .substringBefore("・")
            .substringBefore(" ·")
            .trim()
            .ifBlank { rawSource.trim() }
        val timing = if (hasWordTiming) "逐字" else "逐行"
        return "$providerName・$timing"
    }

    /**
     * Strict two-phase auto-fetch:
     * - Phase 1 (when preferWordByWordLyrics == true): Sequentially queries enabled word-capable
     *   sources in strict priority order (BiniLyrics -> lrc.red -> NetEase YRC -> remaining word sources),
     *   accepting ONLY true timing_type=word payloads. Never lets a fast line-synced result win first.
     * - Phase 2 (fallback): ONLY runs after ALL word-capable sources fail AND line-only sources
     *   (LRCLIB) are enabled. When line sources are disabled, LRCLIB is NEVER queried.
     */
    suspend fun autoFetchBestForMedia(
        title: String,
        artist: String,
        durationMs: Long,
        prefs: com.example.data.model.DisplayPreferences,
        album: String = ""
    ): ResolvedOnlineLyrics? = autoFetchBestForMediaWithLogs(
        title = title,
        artist = artist,
        durationMs = durationMs,
        prefs = prefs,
        album = album
    ).lyrics

    suspend fun autoFetchBestForMediaWithLogs(
        title: String,
        artist: String,
        durationMs: Long,
        prefs: com.example.data.model.DisplayPreferences,
        album: String = ""
    ): AutoFetchOutcome = coroutineScope {
        val logs = mutableListOf<SourceFetchLog>()
        val cleanedTitle = cleanQueryTitle(title)
        val effectiveTitle = cleanedTitle.ifBlank { title.trim() }
        val cleanArtist = cleanArtistName(artist)
        val artistVariants = artistSearchVariants(cleanArtist)
        val primaryQuery = "$effectiveTitle ${artistVariants.firstOrNull().orEmpty()}".trim()
        if (primaryQuery.isEmpty()) {
            _lastFetchLogs.value = emptyList()
            return@coroutineScope AutoFetchOutcome(null, emptyList())
        }

        val lineSourcesEnabled = prefs.lineSourcesEnabled
        val enabledConfigs = prefs.sourceConfigs.filter { cfg ->
            cfg.enabled &&
                cfg.provider != LyricsProviderFilter.LYRICS_PLUS &&
                (cfg.provider != LyricsProviderFilter.APPLE_MUSIC || prefs.appleMusicToken.isNotBlank()) &&
                (cfg.provider != LyricsProviderFilter.LRCLIB || lineSourcesEnabled)
        }
        if (enabledConfigs.isEmpty()) {
            _lastFetchLogs.value = emptyList()
            return@coroutineScope AutoFetchOutcome(null, emptyList())
        }

        val minScore = prefs.minMatchLevel.minScore
        val tryNextCandidate = prefs.unavailableAction == com.example.data.model.UnavailableLyricAction.TRY_NEXT_CANDIDATE

        data class ScoredLyrics(
            val orderIndex: Int,
            val matchScore: Int,
            val lyrics: ResolvedOnlineLyrics
        )

        suspend fun fetchForSource(
            orderIndex: Int,
            cfg: com.example.data.model.LyricSourceConfig,
            requireWordTiming: Boolean
        ): ScoredLyrics? {
            if (requireWordTiming && !cfg.provider.supportsNativeWordByWord) return null
            return withTimeoutOrNull(14_000L) {
                val allowWord = prefs.preferWordByWordLyrics && cfg.wordByWordEnabled

                // Source 1: BiniLyrics / lrc.red TTML
                if (cfg.provider == LyricsProviderFilter.BINILYRICS) {
                    val outcome = BiniLyricsProvider.findBestForMediaWithLog(
                        title = title,
                        artist = cleanArtist,
                        album = album,
                        durationMs = durationMs,
                        allowWordByWord = allowWord,
                        requireWordTiming = requireWordTiming
                    )
                    logs.add(outcome.log)
                    val direct = outcome.lyrics
                    if (direct != null && direct.rawLyrics.isNotBlank()) {
                        if (requireWordTiming && !direct.hasWordTiming) return@withTimeoutOrNull null
                        return@withTimeoutOrNull ScoredLyrics(
                            orderIndex,
                            100,
                            direct.copy(
                                sourceLabel = normalizeSourceTimingLabel(direct.sourceLabel, direct.hasWordTiming)
                            )
                        )
                    }
                    return@withTimeoutOrNull null
                }

                // Source 2: BetterLyrics TTML
                if (cfg.provider == LyricsProviderFilter.BETTER_LYRICS) {
                    var best: ResolvedOnlineLyrics? = null
                    val variants = artistVariants.ifEmpty { listOf(cleanArtist) }
                    for (artistVariant in variants) {
                        val res = BetterLyricsProvider.fetchTtmlWithDiagnostics(title, artistVariant, album, durationMs)
                        val d = res.diagnostic
                        logs.add(
                            SourceFetchLog(
                                source = "BetterLyrics TTML",
                                query = "s=$effectiveTitle&a=$artistVariant&al=$album&d=${durationMs / 1000L}",
                                httpStatus = d.httpStatus,
                                resultCount = if (d.accepted) 1 else 0,
                                selectedTitle = if (d.accepted) title else "",
                                timingType = d.timingType,
                                wordCount = d.syllableCount,
                                accepted = d.accepted,
                                reason = d.reason
                            )
                        )
                        if (res.lyrics != null && res.lyrics.hasWordTiming && res.lyrics.rawLyrics.isNotBlank()) {
                            best = res.lyrics
                            break
                        }
                    }
                    if (best != null) {
                        return@withTimeoutOrNull ScoredLyrics(
                            orderIndex,
                            99,
                            best.copy(sourceLabel = normalizeSourceTimingLabel(best.sourceLabel, true))
                        )
                    }
                    return@withTimeoutOrNull null
                }

                // Source 3: BetterLyrics Portato / QQ QRC
                if (cfg.provider == LyricsProviderFilter.BETTER_LYRICS_QQ) {
                    var best: ResolvedOnlineLyrics? = null
                    val variants = artistVariants.ifEmpty { listOf(cleanArtist) }
                    for (artistVariant in variants) {
                        val res = BetterLyricsProvider.fetchQqQrcWithDiagnostics(title, artistVariant, album, durationMs)
                        val d = res.diagnostic
                        logs.add(
                            SourceFetchLog(
                                source = "BetterLyrics QQ QRC",
                                query = "s=$effectiveTitle&a=$artistVariant&al=$album&d=${durationMs / 1000L}",
                                httpStatus = d.httpStatus,
                                resultCount = if (d.accepted) 1 else 0,
                                selectedTitle = if (d.accepted) title else "",
                                timingType = d.timingType,
                                wordCount = d.syllableCount,
                                accepted = d.accepted,
                                reason = d.reason
                            )
                        )
                        if (res.lyrics != null && res.lyrics.hasWordTiming && res.lyrics.rawLyrics.isNotBlank()) {
                            best = res.lyrics
                            break
                        }
                    }
                    if (best != null) {
                        return@withTimeoutOrNull ScoredLyrics(
                            orderIndex,
                            98,
                            best.copy(sourceLabel = normalizeSourceTimingLabel(best.sourceLabel, true))
                        )
                    }
                    return@withTimeoutOrNull null
                }

                // Source 4: Unison
                if (cfg.provider == LyricsProviderFilter.UNISON) {
                    var best: ResolvedOnlineLyrics? = null
                    val variants = artistVariants.ifEmpty { listOf(cleanArtist) }
                    for (artistVariant in variants) {
                        val res = BetterLyricsProvider.fetchUnisonWithDiagnostics(title, artistVariant, album, durationMs)
                        val d = res.diagnostic
                        logs.add(
                            SourceFetchLog(
                                source = "Unison",
                                query = "song=$effectiveTitle&artist=$artistVariant",
                                httpStatus = d.httpStatus,
                                resultCount = if (d.accepted) 1 else 0,
                                selectedTitle = if (d.accepted) title else "",
                                timingType = d.timingType,
                                wordCount = d.syllableCount,
                                accepted = d.accepted,
                                reason = d.reason
                            )
                        )
                        if (res.lyrics != null && res.lyrics.hasWordTiming && res.lyrics.rawLyrics.isNotBlank()) {
                            best = res.lyrics
                            break
                        }
                    }
                    if (best != null) {
                        return@withTimeoutOrNull ScoredLyrics(
                            orderIndex,
                            97,
                            best.copy(sourceLabel = normalizeSourceTimingLabel(best.sourceLabel, true))
                        )
                    }
                    return@withTimeoutOrNull null
                }

                val attemptLimit = when {
                    tryNextCandidate -> 4
                    allowWord -> 4
                    else -> 1
                }
                val variantsToTry = artistVariants.ifEmpty { listOf("") }
                var lineFallback: ScoredLyrics? = null

                // Try canonical artist alias first; if not found, retry with alternate name inside this same source.
                for (artistVariant in variantsToTry) {
                    val variantQuery = "$effectiveTitle $artistVariant".trim()
                    if (variantQuery.isEmpty()) continue

                    val rawCandidates = when (cfg.provider) {
                        LyricsProviderFilter.BETTER_LYRICS,
                        LyricsProviderFilter.BETTER_LYRICS_QQ,
                        LyricsProviderFilter.UNISON,
                        LyricsProviderFilter.LYRICS_PLUS,
                        LyricsProviderFilter.BINILYRICS -> emptyList()
                        LyricsProviderFilter.APPLE_MUSIC -> AppleMusicLyricsProvider.search(variantQuery, prefs.appleMusicToken)
                        LyricsProviderFilter.AMLL -> {
                            val exact = AmllLyricsProvider.findExactForMedia(effectiveTitle, artistVariant, durationMs)
                            if (exact != null) listOf(exact) else AmllLyricsProvider.search(variantQuery)
                        }
                        LyricsProviderFilter.LRC_RED -> LrcRedLyricsProvider.search(variantQuery)
                        LyricsProviderFilter.MUSIXMATCH -> MusixmatchLyricsProvider.search(variantQuery, prefs.musixmatchToken)
                        LyricsProviderFilter.NETEASE -> searchNetEase(variantQuery)
                        LyricsProviderFilter.QQ_MUSIC -> searchQQMusic(variantQuery)
                        LyricsProviderFilter.LRCLIB -> {
                            if (requireWordTiming || !lineSourcesEnabled) {
                                emptyList()
                            } else {
                                val exact = runCatching {
                                    LrcLibClient.api.getLyrics(effectiveTitle, artistVariant)
                                }.getOrNull() ?: if (effectiveTitle != title.trim()) {
                                    runCatching {
                                        LrcLibClient.api.getLyrics(title.trim(), artistVariant)
                                    }.getOrNull()
                                } else null
                                if (exact != null && !exact.bestLyrics.isNullOrBlank()) {
                                    val raw = exact.bestLyrics!!
                                    val wordTimed = raw.contains(Regex("""<\d{1,3}:\d{2}"""))
                                    listOf(
                                        OnlineLyricCandidate(
                                            uid = "lrclib_exact_${exact.id}",
                                            provider = LyricsProviderFilter.LRCLIB,
                                            providerBadge = if (wordTimed) "LRCLIB・逐字" else "LRCLIB・逐行",
                                            title = exact.trackName.ifBlank { title },
                                            artist = exact.artistName.ifBlank { artistVariant.ifBlank { artist } },
                                            album = exact.albumName.orEmpty(),
                                            durationMs = exact.duration?.times(1000.0)?.toLong() ?: durationMs,
                                            rawLyrics = raw,
                                            hasWordTiming = wordTimed,
                                            isSynced = exact.isSynced
                                        )
                                    )
                                } else {
                                    searchLrcLib(variantQuery)
                                }
                            }
                        }
                        LyricsProviderFilter.ALL -> emptyList()
                    }

                    if (rawCandidates.isEmpty()) {
                        logs.add(
                            SourceFetchLog(
                                source = cfg.provider.label,
                                query = variantQuery,
                                httpStatus = 200,
                                resultCount = 0,
                                timingType = "none",
                                accepted = false,
                                reason = "回傳 0 筆結果"
                            )
                        )
                        continue
                    }

                    val ranked = rawCandidates
                        .map { it to scoreCandidateMatch(it, title, artist, durationMs) }
                        .sortedByDescending { it.second }
                        .filter { it.second >= minScore }

                    if (ranked.isEmpty()) {
                        logs.add(
                            SourceFetchLog(
                                source = cfg.provider.label,
                                query = variantQuery,
                                httpStatus = 200,
                                resultCount = rawCandidates.size,
                                timingType = "none",
                                accepted = false,
                                reason = "匹配分數低於門檻（最高候選：${rawCandidates.first().title}）"
                            )
                        )
                        continue
                    }

                    for ((cand, matchScore) in ranked.take(attemptLimit)) {
                        val resolved = resolveLyrics(
                            candidate = cand,
                            appleMusicToken = prefs.appleMusicToken,
                            musixmatchToken = prefs.musixmatchToken,
                            allowWordByWord = allowWord,
                            requireWordTiming = requireWordTiming
                        )
                        if (resolved != null && resolved.rawLyrics.isNotBlank()) {
                            if (requireWordTiming && !resolved.hasWordTiming) continue
                            val scored = ScoredLyrics(orderIndex, matchScore, resolved)
                            if (requireWordTiming || !allowWord || resolved.hasWordTiming) {
                                logs.add(
                                    SourceFetchLog(
                                        source = cfg.provider.label,
                                        query = variantQuery,
                                        httpStatus = 200,
                                        resultCount = rawCandidates.size,
                                        selectedTitle = "${cand.title} (${cand.artist})",
                                        timingType = if (resolved.hasWordTiming) "word" else "line",
                                        accepted = true,
                                        reason = "匹配成功（score=$matchScore）"
                                    )
                                )
                                return@withTimeoutOrNull scored
                            }
                            if (lineFallback == null) {
                                lineFallback = scored
                            }
                        }
                    }
                    logs.add(
                        SourceFetchLog(
                            source = cfg.provider.label,
                            query = variantQuery,
                            httpStatus = 200,
                            resultCount = rawCandidates.size,
                            timingType = if (requireWordTiming) "no_word" else "none",
                            accepted = false,
                            reason = if (requireWordTiming) "候選歌曲無真實逐字時間軸（YRC/QRC/TTML）" else "未能解析有效歌詞"
                        )
                    )
                    if (lineFallback != null && !requireWordTiming && !allowWord) {
                        return@withTimeoutOrNull lineFallback
                    }
                }
                if (requireWordTiming) null else lineFallback
            }
        }

        if (prefs.preferWordByWordLyrics) {
            // Phase 1: Strictly follow PDF priority order (no first-success race):
            // 1. BiniLyrics / lrc.red TTML -> 2. BetterLyrics TTML -> 3. BetterLyrics QQ QRC
            // -> 4. Unison -> 5. NetEase YRC -> remaining word-capable sources
            val priorityRank = mapOf(
                LyricsProviderFilter.BINILYRICS to 0,
                LyricsProviderFilter.BETTER_LYRICS to 1,
                LyricsProviderFilter.BETTER_LYRICS_QQ to 2,
                LyricsProviderFilter.UNISON to 3,
                LyricsProviderFilter.NETEASE to 4,
                LyricsProviderFilter.LRC_RED to 5
            )
            val wordConfigs = enabledConfigs
                .filter { it.provider.supportsNativeWordByWord && it.wordByWordEnabled }
                .withIndex()
                .sortedWith(
                    compareBy(
                        { priorityRank[it.value.provider] ?: (10 + it.index) },
                        { it.index }
                    )
                )
                .map { it.value }

            for ((idx, cfg) in wordConfigs.withIndex()) {
                val foundWord = fetchForSource(idx, cfg, requireWordTiming = true)
                if (foundWord != null && foundWord.lyrics.hasWordTiming) {
                    _lastFetchLogs.value = logs.toList()
                    _matchedSourceCandidates.value = listOf(toMatchedCandidate(cfg.provider, foundWord.lyrics))
                    return@coroutineScope AutoFetchOutcome(foundWord.lyrics, logs.toList())
                }
            }

            // Phase 2: All word-capable sources failed -> ONLY query line sources if explicitly enabled!
            if (!lineSourcesEnabled) {
                _lastFetchLogs.value = logs.toList()
                _matchedSourceCandidates.value = emptyList()
                return@coroutineScope AutoFetchOutcome(null, logs.toList())
            }

            val lineConfigs = enabledConfigs.filter { it.provider == LyricsProviderFilter.LRCLIB }
            for ((idx, cfg) in lineConfigs.withIndex()) {
                val foundLine = fetchForSource(idx, cfg, requireWordTiming = false)
                if (foundLine != null) {
                    _lastFetchLogs.value = logs.toList()
                    _matchedSourceCandidates.value = listOf(toMatchedCandidate(cfg.provider, foundLine.lyrics))
                    return@coroutineScope AutoFetchOutcome(foundLine.lyrics, logs.toList())
                }
            }
            _lastFetchLogs.value = logs.toList()
            _matchedSourceCandidates.value = emptyList()
            return@coroutineScope AutoFetchOutcome(null, logs.toList())
        }

        // Line-synced preference mode: still honor enabled/disabled source toggles strictly
        for ((idx, cfg) in enabledConfigs.withIndex()) {
            val found = fetchForSource(idx, cfg, requireWordTiming = false)
            if (found != null) {
                _lastFetchLogs.value = logs.toList()
                _matchedSourceCandidates.value = listOf(toMatchedCandidate(cfg.provider, found.lyrics))
                return@coroutineScope AutoFetchOutcome(found.lyrics, logs.toList())
            }
        }
        _lastFetchLogs.value = logs.toList()
        _matchedSourceCandidates.value = emptyList()
        AutoFetchOutcome(null, logs.toList())
    }

    /**
     * Queries ALL enabled lyrics sources in parallel for the current song so the Stage
     * Source Switcher sheet presents clickable cards for every provider that has a match,
     * while respecting lineSourcesEnabled (never querying LRCLIB when disabled).
     */
    suspend fun probeAllSourcesForTrack(
        title: String,
        artist: String,
        durationMs: Long,
        prefs: com.example.data.model.DisplayPreferences,
        album: String = ""
    ): List<MatchedSourceCandidate> = coroutineScope {
        val cleanedTitle = cleanQueryTitle(title).ifBlank { title.trim() }
        val cleanArtist = cleanArtistName(artist)
        if (cleanedTitle.isBlank()) return@coroutineScope emptyList()

        val lineSourcesEnabled = prefs.lineSourcesEnabled
        val enabledConfigs = prefs.sourceConfigs.filter { cfg ->
            cfg.enabled &&
                cfg.provider != LyricsProviderFilter.LYRICS_PLUS &&
                (cfg.provider != LyricsProviderFilter.APPLE_MUSIC || prefs.appleMusicToken.isNotBlank()) &&
                (cfg.provider != LyricsProviderFilter.LRCLIB || lineSourcesEnabled)
        }
        if (enabledConfigs.isEmpty()) return@coroutineScope emptyList()

        _isProbingAllSources.value = true
        try {
            val existingByProvider = _matchedSourceCandidates.value.associateBy { it.provider }
            val probeLogs = mutableListOf<SourceFetchLog>()
            val artistVariants = artistSearchVariants(cleanArtist).ifEmpty { listOf(cleanArtist) }

            val deferred = enabledConfigs.map { cfg ->
                async {
                    existingByProvider[cfg.provider]?.let { return@async it }
                    val requireWord = prefs.preferWordByWordLyrics &&
                        cfg.provider.supportsNativeWordByWord &&
                        cfg.wordByWordEnabled
                    val allowWord = prefs.preferWordByWordLyrics && cfg.wordByWordEnabled
                    withTimeoutOrNull(12_000L) {
                        val resolved: ResolvedOnlineLyrics? = when (cfg.provider) {
                            LyricsProviderFilter.BINILYRICS -> {
                                val out = BiniLyricsProvider.findBestForMediaWithLog(
                                    title = title,
                                    artist = cleanArtist,
                                    album = album,
                                    durationMs = durationMs,
                                    allowWordByWord = allowWord,
                                    requireWordTiming = requireWord
                                )
                                synchronized(probeLogs) { probeLogs.add(out.log) }
                                out.lyrics
                            }
                            LyricsProviderFilter.BETTER_LYRICS -> {
                                var hit: ResolvedOnlineLyrics? = null
                                for (v in artistVariants) {
                                    val r = BetterLyricsProvider.fetchTtmlWithDiagnostics(title, v, album, durationMs)
                                    val d = r.diagnostic
                                    synchronized(probeLogs) {
                                        probeLogs.add(
                                            SourceFetchLog(
                                                source = "BetterLyrics TTML",
                                                query = "s=$cleanedTitle&a=$v&al=$album&d=${durationMs / 1000L}",
                                                httpStatus = d.httpStatus,
                                                resultCount = if (d.accepted) 1 else 0,
                                                selectedTitle = if (d.accepted) title else "",
                                                timingType = d.timingType,
                                                wordCount = d.syllableCount,
                                                accepted = d.accepted,
                                                reason = d.reason
                                            )
                                        )
                                    }
                                    if (r.lyrics != null && r.lyrics.hasWordTiming && r.lyrics.rawLyrics.isNotBlank()) {
                                        hit = r.lyrics
                                        break
                                    }
                                }
                                hit
                            }
                            LyricsProviderFilter.BETTER_LYRICS_QQ -> {
                                var hit: ResolvedOnlineLyrics? = null
                                for (v in artistVariants) {
                                    val r = BetterLyricsProvider.fetchQqQrcWithDiagnostics(title, v, album, durationMs)
                                    val d = r.diagnostic
                                    synchronized(probeLogs) {
                                        probeLogs.add(
                                            SourceFetchLog(
                                                source = "BetterLyrics QQ QRC",
                                                query = "s=$cleanedTitle&a=$v&al=$album&d=${durationMs / 1000L}",
                                                httpStatus = d.httpStatus,
                                                resultCount = if (d.accepted) 1 else 0,
                                                selectedTitle = if (d.accepted) title else "",
                                                timingType = d.timingType,
                                                wordCount = d.syllableCount,
                                                accepted = d.accepted,
                                                reason = d.reason
                                            )
                                        )
                                    }
                                    if (r.lyrics != null && r.lyrics.hasWordTiming && r.lyrics.rawLyrics.isNotBlank()) {
                                        hit = r.lyrics
                                        break
                                    }
                                }
                                hit
                            }
                            LyricsProviderFilter.UNISON -> {
                                var hit: ResolvedOnlineLyrics? = null
                                for (v in artistVariants) {
                                    val r = BetterLyricsProvider.fetchUnisonWithDiagnostics(title, v, album, durationMs)
                                    val d = r.diagnostic
                                    synchronized(probeLogs) {
                                        probeLogs.add(
                                            SourceFetchLog(
                                                source = "Unison",
                                                query = "song=$cleanedTitle&artist=$v",
                                                httpStatus = d.httpStatus,
                                                resultCount = if (d.accepted) 1 else 0,
                                                selectedTitle = if (d.accepted) title else "",
                                                timingType = d.timingType,
                                                wordCount = d.syllableCount,
                                                accepted = d.accepted,
                                                reason = d.reason
                                            )
                                        )
                                    }
                                    if (r.lyrics != null && r.lyrics.hasWordTiming && r.lyrics.rawLyrics.isNotBlank()) {
                                        hit = r.lyrics
                                        break
                                    }
                                }
                                hit
                            }
                            else -> {
                                var hit: ResolvedOnlineLyrics? = null
                                for (v in artistVariants) {
                                    val q = "$cleanedTitle $v".trim()
                                    if (q.isEmpty()) continue
                                    val rawCands = when (cfg.provider) {
                                        LyricsProviderFilter.NETEASE -> searchNetEase(q)
                                        LyricsProviderFilter.QQ_MUSIC -> searchQQMusic(q)
                                        LyricsProviderFilter.LRC_RED -> LrcRedLyricsProvider.search(q)
                                        LyricsProviderFilter.AMLL -> {
                                            val exact = AmllLyricsProvider.findExactForMedia(cleanedTitle, v, durationMs)
                                            if (exact != null) listOf(exact) else AmllLyricsProvider.search(q)
                                        }
                                        LyricsProviderFilter.APPLE_MUSIC -> AppleMusicLyricsProvider.search(q, prefs.appleMusicToken)
                                        LyricsProviderFilter.MUSIXMATCH -> MusixmatchLyricsProvider.search(q, prefs.musixmatchToken)
                                        LyricsProviderFilter.LRCLIB -> if (lineSourcesEnabled) searchLrcLib(q) else emptyList()
                                        else -> emptyList()
                                    }
                                    val ranked = rawCands
                                        .map { it to scoreCandidateMatch(it, title, artist, durationMs) }
                                        .sortedByDescending { it.second }
                                        .filter { it.second >= prefs.minMatchLevel.minScore }
                                    for ((cand, score) in ranked.take(3)) {
                                        val res = resolveLyrics(
                                            candidate = cand,
                                            appleMusicToken = prefs.appleMusicToken,
                                            musixmatchToken = prefs.musixmatchToken,
                                            allowWordByWord = allowWord,
                                            requireWordTiming = requireWord
                                        )
                                        if (res != null && res.rawLyrics.isNotBlank()) {
                                            hit = res
                                            synchronized(probeLogs) {
                                                probeLogs.add(
                                                    SourceFetchLog(
                                                        source = cfg.provider.label,
                                                        query = q,
                                                        httpStatus = 200,
                                                        resultCount = rawCands.size,
                                                        selectedTitle = "${cand.title} (${cand.artist})",
                                                        timingType = if (res.hasWordTiming) "word" else "line",
                                                        accepted = true,
                                                        reason = "匹配成功（score=$score）"
                                                    )
                                                )
                                            }
                                            break
                                        }
                                    }
                                    if (hit != null) break
                                }
                                hit
                            }
                        }
                        resolved?.takeIf { it.rawLyrics.isNotBlank() }?.let { toMatchedCandidate(cfg.provider, it) }
                    }
                }
            }

            val results = deferred.awaitAll().filterNotNull()
            val merged = buildList {
                val seen = LinkedHashSet<LyricsProviderFilter>()
                for (c in _matchedSourceCandidates.value) {
                    if (seen.add(c.provider)) add(c)
                }
                for (c in results) {
                    if (seen.add(c.provider)) add(c)
                }
            }
            _matchedSourceCandidates.value = merged
            if (probeLogs.isNotEmpty()) {
                val existingLogs = _lastFetchLogs.value
                val combined = (existingLogs + probeLogs).distinctBy { "${it.source}|${it.query}|${it.accepted}" }
                _lastFetchLogs.value = combined
            }
            merged
        } finally {
            _isProbingAllSources.value = false
        }
    }

    /**
     * Converts full-width brackets to half-width ASCII brackets.
     */
    fun toHalfWidthBrackets(raw: String): String {
        return raw
            .replace('（', '(')
            .replace('）', ')')
            .replace('【', '[')
            .replace('】', ']')
            .replace('［', '[')
            .replace('］', ']')
            .replace('「', '(')
            .replace('」', ')')
            .replace('　', ' ')
    }

    /**
     * Removes trailing " - Topic" suffix from YouTube Music artist strings.
     */
    fun cleanArtistName(raw: String): String {
        return raw.replace(Regex("""\s*[-–—]\s*Topic\s*$""", RegexOption.IGNORE_CASE), "").trim()
    }

    /**
     * Normalizes full/half-width brackets, punctuation, whitespace, and Simplified/Traditional
     * variants for reliable title/artist/album comparison.
     */
    fun normalizeForComparison(raw: String): String {
        val trad = ChineseConverter.convert(toHalfWidthBrackets(raw), ChineseConversionMode.TRADITIONAL)
        return trad
            .lowercase()
            .replace(Regex("""[\s\p{P}\p{S}]+"""), "")
    }

    /**
     * Strips soundtrack, cover/tribute, remaster, MV/HD/4K, and featuring suffixes from track titles
     * before querying lyrics APIs (e.g. "- 滾石撞樂隊2（原唱：…）", "(《…》片尾曲)").
     */
    fun cleanQueryTitle(raw: String): String {
        val trimmed = toHalfWidthBrackets(raw).trim()
        if (trimmed.isEmpty()) return ""
        var cleaned = trimmed
        // Remove parenthetical suffixes describing OST/theme/original singer/feat/remaster/live/MV
        cleaned = cleaned.replace(
            Regex("""\s*[\(\[](?:[^\)\]]*(?:片尾曲|片頭曲|主題曲|插曲|宣傳曲|推廣曲|原唱|翻唱|滾石|撞樂隊|Official\s*Video|Official\s*Audio|Lyrics?\s*Video|MV|HD|4K|Live|現場|版|Ver\.?|feat\.?|ft\.?|Remaster|Demo|Acoustic|OST)[^\)\]]*)[\)\]]""", RegexOption.IGNORE_CASE),
            ""
        )
        // Remove trailing " - ..." or " – ..." edition/series tags
        cleaned = cleaned.replace(
            Regex("""\s+[-–—]\s+.*(?:滾石|原唱|翻唱|Live|現場|Remaster|Ver\.?|Edition|Version|OST|片尾曲|主題曲|插曲|Acoustic|Demo|Official|MV|HD|4K).*$""", RegexOption.IGNORE_CASE),
            ""
        )
        // Also trim generic trailing parenthetical book-title tags like "(《...》)"
        cleaned = cleaned.replace(
            Regex("""\s*[\(\[]\s*《[^》]+》[^\)\]]*[\)\]]\s*$"""),
            ""
        )
        return cleaned.trim().ifEmpty { trimmed }
    }

    /**
     * Extensible multilingual artist alias equivalence groups.
     * The first element in each group is the preferred canonical display/cache alias;
     * ALL names in a group are treated as identical during multi-source querying,
     * candidate matching, and cache lookup (e.g. Girls' Generation = 少女時代 = 소녀시대 = SNSD).
     */
    private val ARTIST_ALIAS_GROUPS: List<List<String>> = listOf(
        listOf("美秀集團", "Amazing Show"),
        listOf("怕胖團", "PA PUN BAND", "Pa Pun Band"),
        listOf("溫蒂漫步", "Wendy Wander"),
        listOf("少女時代", "Girls' Generation", "Girls Generation", "소녀시대", "SNSD"),
        listOf("告五人", "Accusefive"),
        listOf("TWICE", "트와이스"),
        listOf("HWASA", "화사", "華莎"),
        listOf("IU", "아이유", "李知恩"),
        listOf("NewJeans", "뉴진스"),
        listOf("BLACKPINK", "블랙핑크"),
        listOf("aespa", "에스파"),
        listOf("IVE", "아이브"),
        listOf("LE SSERAFIM", "르세라핌"),
        listOf("(G)I-DLE", "여자아이들", "G-IDLE"),
        listOf("Red Velvet", "레드벨벳"),
        listOf("BTS", "방탄소년단", "防彈少年團"),
        listOf("SEVENTEEN", "세븐틴"),
        listOf("TAEYEON", "태연", "太妍", "泰妍"),
        listOf("五月天", "Mayday"),
        listOf("周杰倫", "Jay Chou"),
        listOf("林俊傑", "JJ Lin"),
        listOf("鄧紫棋", "G.E.M."),
        listOf("蔡依林", "Jolin Tsai"),
        listOf("田馥甄", "Hebe Tien"),
        listOf("草東沒有派對", "No Party For Cao Dong"),
        listOf("落日飛車", "Sunset Rollercoaster"),
        listOf("茄子蛋", "EggPlantEgg"),
        listOf("理想混蛋", "Bestards"),
        listOf("麋先生", "MIXER"),
        listOf("YOASOBI", "ヨアソビ")
    )

    private val ARTIST_MULTI_SPLIT = Regex("""\s*(?:/|,|、|&|feat\.?|ft\.?)\s*""", RegexOption.IGNORE_CASE)

    private fun isAsciiWord(text: String): Boolean = text.all { it.code < 128 }

    private fun buildAliasRegex(alias: String): Regex {
        val escaped = Regex.escape(alias)
        return if (isAsciiWord(alias) && alias.first().isLetterOrDigit() && alias.last().isLetterOrDigit()) {
            Regex("""(?i)\b$escaped\b""")
        } else {
            Regex("""(?i)$escaped""")
        }
    }

    private fun matchesAliasInText(text: String, alias: String): Boolean {
        if (text.isBlank() || alias.isBlank()) return false
        val normText = normalizeForComparison(text)
        val normAlias = normalizeForComparison(alias)
        if (normText.isNotEmpty() && normAlias.isNotEmpty() && normText == normAlias) return true
        return buildAliasRegex(alias).containsMatchIn(text)
    }

    private fun replaceAliasInText(text: String, fromAlias: String, toAlias: String): String {
        val normText = normalizeForComparison(text)
        val normFrom = normalizeForComparison(fromAlias)
        if (normText.isNotEmpty() && normText == normFrom) return toAlias
        return buildAliasRegex(fromAlias).replace(text, toAlias).trim()
    }

    /**
     * Resolves any known alias in an equivalence group to its canonical alias
     * (preserving original text if no alias applies). Also handles multi-artist strings.
     */
    fun resolveArtistAlias(rawArtist: String): String {
        val trimmed = cleanArtistName(rawArtist)
        if (trimmed.isEmpty()) return ""
        var resolved = trimmed
        for (group in ARTIST_ALIAS_GROUPS) {
            val canonical = group.first()
            for (alias in group) {
                if (alias.equals(canonical, ignoreCase = true)) continue
                if (matchesAliasInText(resolved, alias)) {
                    resolved = replaceAliasInText(resolved, alias, canonical)
                    break
                }
            }
        }
        return resolved.trim()
    }

    /**
     * Returns ordered distinct artist names to query across EVERY alias in the matching group:
     * canonical alias first, original name next, then every remaining multilingual alias in the group.
     */
    fun artistSearchVariants(rawArtist: String): List<String> {
        val trimmed = cleanArtistName(rawArtist)
        if (trimmed.isEmpty()) return emptyList()
        val variants = LinkedHashSet<String>()
        val resolved = resolveArtistAlias(trimmed)
        if (resolved.isNotEmpty()) variants.add(resolved)
        variants.add(trimmed)

        for (group in ARTIST_ALIAS_GROUPS) {
            val matchedAlias = group.firstOrNull { matchesAliasInText(trimmed, it) }
            if (matchedAlias != null) {
                for (candidateAlias in group) {
                    val substituted = replaceAliasInText(trimmed, matchedAlias, candidateAlias)
                    if (substituted.isNotBlank()) variants.add(substituted)
                    variants.add(candidateAlias)
                }
            }
        }
        return variants.toList()
    }

    /**
     * Returns all normalized (lowercased) equivalent names for an artist across every alias
     * in matching equivalence groups (English, Traditional/Simplified Chinese, Korean, Japanese, abbreviations).
     */
    fun artistEquivalents(rawArtist: String): Set<String> {
        val trimmed = cleanArtistName(rawArtist)
        if (trimmed.isEmpty()) return emptySet()
        val set = LinkedHashSet<String>()
        fun addWithAliases(value: String) {
            val v = value.trim()
            if (v.isEmpty()) return
            set.add(v.lowercase())
            for (group in ARTIST_ALIAS_GROUPS) {
                val matchedAlias = group.firstOrNull { matchesAliasInText(v, it) }
                if (matchedAlias != null) {
                    for (alias in group) {
                        set.add(alias.lowercase())
                        val substituted = replaceAliasInText(v, matchedAlias, alias)
                        if (substituted.isNotBlank()) set.add(substituted.lowercase())
                    }
                }
            }
        }
        addWithAliases(trimmed)
        trimmed.split(ARTIST_MULTI_SPLIT).forEach { part ->
            if (part.isNotBlank()) addWithAliases(part)
        }
        return set
    }

    /**
     * Applies canonical artist alias substitutions inside a free-text search query
     * (e.g. "Amazing Show 捲菸" -> "美秀集團 捲菸", "Girls' Generation Gee" -> "少女時代 Gee").
     */
    fun applyArtistAliasInQuery(rawQuery: String): String {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ""
        var updated = trimmed
        for (group in ARTIST_ALIAS_GROUPS) {
            val canonical = group.first()
            for (alias in group) {
                if (alias.equals(canonical, ignoreCase = true)) continue
                if (matchesAliasInText(updated, alias)) {
                    updated = replaceAliasInText(updated, alias, canonical)
                    break
                }
            }
        }
        return updated.trim()
    }

    /**
     * Ordered query variants for free-text search expanding ALL aliases in matching groups.
     */
    fun queryVariantsForSearch(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        val cleaned = cleanQueryTitle(trimmed)
        val variants = LinkedHashSet<String>()
        val aliasedClean = applyArtistAliasInQuery(cleaned)
        val aliasedRaw = applyArtistAliasInQuery(trimmed)
        if (aliasedClean.isNotBlank()) variants.add(aliasedClean)
        if (aliasedRaw.isNotBlank()) variants.add(aliasedRaw)
        if (cleaned.isNotBlank()) variants.add(cleaned)
        variants.add(trimmed)

        for (group in ARTIST_ALIAS_GROUPS) {
            val matchedInClean = group.firstOrNull { matchesAliasInText(cleaned, it) }
            if (matchedInClean != null) {
                for (alias in group) {
                    variants.add(replaceAliasInText(cleaned, matchedInClean, alias))
                }
            }
            val matchedInRaw = group.firstOrNull { matchesAliasInText(trimmed, it) }
            if (matchedInRaw != null) {
                for (alias in group) {
                    variants.add(replaceAliasInText(trimmed, matchedInRaw, alias))
                }
            }
        }
        return variants.filter { it.isNotBlank() }.toList()
    }

    fun scoreCandidateMatchPublic(
        c: OnlineLyricCandidate,
        title: String,
        artist: String,
        durationMs: Long
    ): Int = scoreCandidateMatch(c, title, artist, durationMs)

    private fun scoreCandidateMatch(
        c: OnlineLyricCandidate,
        title: String,
        artist: String,
        durationMs: Long
    ): Int {
        var score = 0
        val normTitle = ChineseConverter.convert(title.trim(), ChineseConversionMode.TRADITIONAL).lowercase()
        val normCleanTitle = ChineseConverter.convert(cleanQueryTitle(title), ChineseConversionMode.TRADITIONAL).lowercase()
        val ct = ChineseConverter.convert(c.title.trim(), ChineseConversionMode.TRADITIONAL).lowercase()
        val ctClean = ChineseConverter.convert(cleanQueryTitle(c.title), ChineseConversionMode.TRADITIONAL).lowercase()

        when {
            ct == normTitle || (normCleanTitle.isNotEmpty() && ctClean == normCleanTitle) -> score += 50
            ct == normCleanTitle || ctClean == normTitle -> score += 46
            ct.contains(normTitle) || normTitle.contains(ct) ||
                (normCleanTitle.isNotEmpty() && (ct.contains(normCleanTitle) || normCleanTitle.contains(ctClean))) -> score += 32
        }

        val queryArtists = artistEquivalents(artist)
            .map { ChineseConverter.convert(it, ChineseConversionMode.TRADITIONAL).lowercase() }
            .toSet()
        val candArtists = artistEquivalents(c.artist)
            .map { ChineseConverter.convert(it, ChineseConversionMode.TRADITIONAL).lowercase() }
            .toSet()
        if (queryArtists.isNotEmpty()) {
            val exactMatch = queryArtists.any { it in candArtists }
            val partialMatch = !exactMatch && queryArtists.any { qa ->
                candArtists.any { ca -> ca.contains(qa) || qa.contains(ca) }
            }
            if (exactMatch) score += 30
            else if (partialMatch) score += 20
        } else {
            score += 15
        }

        if (durationMs > 0L && c.durationMs > 0L) {
            val diff = kotlin.math.abs(durationMs - c.durationMs)
            when {
                diff < 2_500L -> score += 20
                diff < 6_000L -> score += 12
                diff < 12_000L -> score += 5
            }
        } else {
            score += 8
        }
        return score.coerceIn(0, 100)
    }

    private fun stripWordTimingTags(raw: String): String {
        // Enhanced LRC: remove <mm:ss.xx> tags
        if (raw.contains(Regex("""<\d{1,3}:\d{2}"""))) {
            return raw.replace(Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>"""), "")
        }
        // YRC: convert [start,dur](wStart,wDur,0)word -> [mm:ss.xx]line
        if (raw.contains(Regex("""^\[\d+,\d+]\(\d+,\d+,\d+\)""", RegexOption.MULTILINE))) {
            return raw.lineSequence().mapNotNull { line ->
                val t = line.trim()
                val m = Regex("""^\[(\d+),\d+](.+)$""").matchEntire(t) ?: return@mapNotNull null
                val startMs = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val text = Regex("""\(\d+,\d+,\d+\)""").replace(m.groupValues[2], "").trim()
                if (text.isEmpty()) null else "[${formatMsToLrc(startMs)}]$text"
            }.joinToString("\n").ifBlank { raw }
        }
        // QRC: convert [start,dur]word(wStart,wDur) -> [mm:ss.xx]line
        if (raw.contains(Regex("""^\[\d+,\d+][^\r\n]*\(\d+,\d+\)""", RegexOption.MULTILINE))) {
            return raw.lineSequence().mapNotNull { line ->
                val t = line.trim()
                val m = Regex("""^\[(\d+),\d+](.+)$""").matchEntire(t) ?: return@mapNotNull null
                val startMs = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val text = Regex("""\(\d+,\d+\)""").replace(m.groupValues[2], "").trim()
                if (text.isEmpty()) null else "[${formatMsToLrc(startMs)}]$text"
            }.joinToString("\n").ifBlank { raw }
        }
        // TTML: drop inline <span> tags keeping inner text
        if (raw.contains("<tt", ignoreCase = true)) {
            return raw.replace(Regex("""</?span[^>]*>""", RegexOption.IGNORE_CASE), "")
        }
        return raw
    }

    private fun formatMsToLrc(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val mins = safe / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val centis = (safe % 1000L) / 10L
        return String.format(java.util.Locale.US, "%02d:%02d.%02d", mins, secs, centis)
    }

    // region LRCLIB
    private suspend fun searchLrcLib(query: String): List<OnlineLyricCandidate> {
        return runCatching {
            LrcLibClient.api.searchLyrics(query)
                .filter { !it.bestLyrics.isNullOrBlank() }
                .sortedByDescending { it.isSynced }
                .take(8)
                .map { dto ->
                    val raw = dto.bestLyrics.orEmpty()
                    val wordTimed = raw.contains(Regex("""<\d{1,3}:\d{2}"""))
                    OnlineLyricCandidate(
                        uid = "lrclib_${dto.id}",
                        provider = LyricsProviderFilter.LRCLIB,
                        providerBadge = when {
                            wordTimed -> "LRCLIB · 逐字"
                            dto.isSynced -> "LRCLIB · 同步"
                            else -> "LRCLIB · 純文字"
                        },
                        title = dto.trackName,
                        artist = dto.artistName,
                        album = dto.albumName.orEmpty(),
                        durationMs = dto.duration?.times(1000.0)?.toLong() ?: 0L,
                        rawLyrics = raw,
                        hasWordTiming = wordTimed,
                        isSynced = dto.isSynced
                    )
                }
        }.getOrDefault(emptyList())
    }
    // endregion

    // region NetEase Cloud Music (YRC Word-by-Word + LRC + Translation)
    private fun searchNetEase(query: String): List<OnlineLyricCandidate> {
        return runCatching {
            val formBody = FormBody.Builder()
                .add("s", query)
                .add("type", "1")
                .add("offset", "0")
                .add("limit", "8")
                .build()
            val req = Request.Builder()
                .url("https://music.163.com/api/cloudsearch/pc")
                .post(formBody)
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string()
            } ?: return@runCatching emptyList()

            val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs")
                ?: return@runCatching emptyList()

            buildList {
                for (i in 0 until songs.length()) {
                    val s = songs.optJSONObject(i) ?: continue
                    val id = s.optLong("id", 0L)
                    if (id == 0L) continue
                    val name = s.optString("name")
                    val artistsArr = s.optJSONArray("ar") ?: s.optJSONArray("artists")
                    val artistNames = buildList {
                        if (artistsArr != null) {
                            for (a in 0 until artistsArr.length()) {
                                artistsArr.optJSONObject(a)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }.joinToString(" / ")
                    val albumObj = s.optJSONObject("al") ?: s.optJSONObject("album")
                    val albumName = albumObj?.optString("name").orEmpty()
                    val picUrl = albumObj?.optString("picUrl")?.takeIf { it.startsWith("http") }
                    val duration = s.optLong("dt", s.optLong("duration", 0L))

                    add(
                        OnlineLyricCandidate(
                            uid = "netease_$id",
                            provider = LyricsProviderFilter.NETEASE,
                            providerBadge = "網易雲 · 支援逐字",
                            title = name,
                            artist = artistNames,
                            album = albumName,
                            durationMs = duration,
                            coverUrl = picUrl,
                            hasWordTiming = true,
                            isSynced = true,
                            providerSongId = id.toString()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchNetEaseLyrics(
        candidate: OnlineLyricCandidate,
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = false
    ): ResolvedOnlineLyrics? {
        return runCatching {
            val id = candidate.providerSongId
            val url = "https://music.163.com/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1&yv=-1"
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string()
            } ?: return@runCatching null

            val json = JSONObject(body)
            val yrc = if (allowWordByWord || requireWordTiming) {
                json.optJSONObject("yrc")?.optString("lyric")?.takeIf { raw ->
                    raw.isNotBlank() && raw.contains(Regex("""\(\d+,\d+,\d+\)"""))
                }
            } else null
            if (requireWordTiming && yrc == null) return@runCatching null
            val lrc = if (requireWordTiming) null else json.optJSONObject("lrc")?.optString("lyric")?.takeIf { it.isNotBlank() }
            val trans = json.optJSONObject("tlyric")?.optString("lyric")?.takeIf { it.isNotBlank() }
                ?: json.optJSONObject("ytlrc")?.optString("lyric")?.takeIf { it.isNotBlank() }

            val bestRaw = yrc ?: lrc ?: return@runCatching null
            val hasWord = yrc != null
            val traditionalRaw = ChineseConverter.convert(bestRaw, ChineseConversionMode.TRADITIONAL)
            val traditionalTrans = trans?.let { ChineseConverter.convert(it, ChineseConversionMode.TRADITIONAL) }

            ResolvedOnlineLyrics(
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationMs = candidate.durationMs,
                rawLyrics = traditionalRaw,
                translationLrc = traditionalTrans,
                sourceLabel = if (hasWord) "網易雲・逐字" else "網易雲・逐行",
                coverUrl = candidate.coverUrl,
                hasWordTiming = hasWord
            )
        }.getOrNull()
    }
    // endregion

    // region QQ Music (LRC + Translation)
    private fun searchQQMusic(query: String): List<OnlineLyricCandidate> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.song&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=8&w=$encoded&format=json"
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string()
            } ?: return@runCatching emptyList()

            val list = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: return@runCatching emptyList()

            buildList {
                for (i in 0 until list.length()) {
                    val s = list.optJSONObject(i) ?: continue
                    val mid = s.optString("mid").ifBlank { s.optString("songmid") }
                    if (mid.isBlank()) continue
                    val numericId = s.optLong("id", s.optLong("songid", 0L))
                        .takeIf { it > 0L }
                        ?.toString()
                        .orEmpty()
                    val name = s.optString("name").ifBlank { s.optString("songname") }
                    val singers = s.optJSONArray("singer")
                    val artistNames = buildList {
                        if (singers != null) {
                            for (a in 0 until singers.length()) {
                                singers.optJSONObject(a)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }.joinToString(" / ")
                    val albumObj = s.optJSONObject("album")
                    val albumName = albumObj?.optString("name") ?: s.optString("albumname")
                    val albumMid = albumObj?.optString("mid") ?: s.optString("albummid")
                    val cover = albumMid.takeIf { it.isNotBlank() }?.let {
                        "https://y.gtimg.cn/music/photo_new/T002R500x500M000$it.jpg"
                    }
                    val intervalSec = s.optLong("interval", 0L)

                    add(
                        OnlineLyricCandidate(
                            uid = "qq_$mid",
                            provider = LyricsProviderFilter.QQ_MUSIC,
                            providerBadge = if (numericId.isNotEmpty()) "QQ音樂 · 支援逐字" else "QQ音樂 · 同步",
                            title = name,
                            artist = artistNames,
                            album = albumName,
                            durationMs = intervalSec * 1000L,
                            coverUrl = cover,
                            hasWordTiming = numericId.isNotEmpty(),
                            isSynced = true,
                            providerSongId = mid,
                            extraHash = numericId
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchQQMusicLyrics(
        candidate: OnlineLyricCandidate,
        allowWordByWord: Boolean = true,
        requireWordTiming: Boolean = false
    ): ResolvedOnlineLyrics? {
        // 1. Try TripleDES-encrypted QRC word-by-word lyrics when numeric musicid is available
        val numericId = candidate.extraHash.trim()
        if ((allowWordByWord || requireWordTiming) && numericId.isNotEmpty() && numericId.all { it.isDigit() }) {
            val qrcResult = runCatching {
                val qrcUrl = "https://c.y.qq.com/qqmusic/fcgi-bin/lyric_download.fcg?version=15&miniversion=82&lrctype=4&musicid=$numericId"
                val qrcReq = Request.Builder()
                    .url(qrcUrl)
                    .header("Referer", "https://y.qq.com/")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()
                val xmlBody = client.newCall(qrcReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string()
                } ?: return@runCatching null

                val encryptedMain = com.example.data.lyrics.QrcDecrypter.extractXmlTagContent(xmlBody, "content")
                    ?: return@runCatching null
                val decryptedMain = com.example.data.lyrics.QrcDecrypter.decrypt(encryptedMain)
                    ?.takeIf { it.isNotBlank() }
                    ?: return@runCatching null

                val hasQrcWordTiming = decryptedMain.contains("LyricContent=", ignoreCase = true) ||
                    decryptedMain.contains(Regex("""\(\d+,\d+\)"""))
                if (!hasQrcWordTiming) return@runCatching null

                val decryptedTrans = com.example.data.lyrics.QrcDecrypter.extractXmlTagContent(xmlBody, "contentts")
                    ?.let { com.example.data.lyrics.QrcDecrypter.decrypt(it) }
                    ?.takeIf { it.isNotBlank() }

                ResolvedOnlineLyrics(
                    title = candidate.title,
                    artist = candidate.artist,
                    album = candidate.album,
                    durationMs = candidate.durationMs,
                    rawLyrics = decryptedMain,
                    translationLrc = decryptedTrans,
                    sourceLabel = "QQ音樂・逐字",
                    coverUrl = candidate.coverUrl,
                    hasWordTiming = true
                )
            }.getOrNull()

            if (qrcResult != null) return qrcResult
        }

        if (requireWordTiming) return null

        // 2. Fallback: Standard synced LRC + translation
        return runCatching {
            val mid = candidate.providerSongId
            val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&nobase64=1"
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string()
            } ?: return@runCatching null

            val json = JSONObject(body)
            val rawLyric = decodeMaybeBase64(json.optString("lyric"))
                ?.takeIf { it.isNotBlank() }
                ?: return@runCatching null
            val trans = decodeMaybeBase64(json.optString("trans"))?.takeIf { it.isNotBlank() }

            ResolvedOnlineLyrics(
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationMs = candidate.durationMs,
                rawLyrics = rawLyric,
                translationLrc = trans,
                sourceLabel = "QQ音樂・逐行",
                coverUrl = candidate.coverUrl,
                hasWordTiming = false
            )
        }.getOrNull()
    }
    // endregion

    private fun decodeMaybeBase64(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (raw.contains("[0") || raw.contains("[ti:") || raw.contains("[ar:")) {
            return unescapeHtmlEntities(raw)
        }
        return runCatching {
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            unescapeHtmlEntities(String(bytes, Charsets.UTF_8))
        }.getOrElse { unescapeHtmlEntities(raw) }
    }

    private fun unescapeHtmlEntities(s: String): String {
        return s.replace("&#58;", ":")
            .replace("&#46;", ".")
            .replace("&#32;", " ")
            .replace("&#10;", "\n")
            .replace("&#13;", "")
            .replace("&#38;", "&")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
    }
}
