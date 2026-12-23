package com.example.data

import com.example.data.local.CachedLyricEntity
import com.example.data.local.LyricDao
import com.example.data.local.StarterLyricsCatalog
import com.example.data.lyrics.LyricsParser
import com.example.data.model.LyricsDocument
import com.example.data.model.LyricsProviderFilter
import com.example.data.remote.LrcLibApi
import com.example.data.remote.MatchedSourceCandidate
import com.example.data.remote.MultiSourceLyricsProvider
import com.example.data.remote.OnlineLyricCandidate
import com.example.data.remote.ResolvedOnlineLyrics
import kotlinx.coroutines.flow.Flow

class LyricRepository(
    private val lyricDao: LyricDao,
    @Suppress("unused") private val lrcLibApi: LrcLibApi
) {
    val cachedLyrics: Flow<List<CachedLyricEntity>> = lyricDao.observeAll()
    val lastFetchLogs = MultiSourceLyricsProvider.lastFetchLogs
    val matchedSourceCandidates = MultiSourceLyricsProvider.matchedSourceCandidates
    val isProbingAllSources = MultiSourceLyricsProvider.isProbingAllSources

    fun clearCurrentTrackFetchState() {
        MultiSourceLyricsProvider.clearCurrentTrackFetchState()
    }

    suspend fun probeAllSourcesForTrack(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        prefs: com.example.data.model.DisplayPreferences
    ): List<MatchedSourceCandidate> {
        return MultiSourceLyricsProvider.probeAllSourcesForTrack(
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            prefs = prefs
        )
    }

    suspend fun saveManualSourceSelection(
        trackTitle: String,
        trackArtist: String,
        candidate: MatchedSourceCandidate
    ): LyricsDocument {
        val (cacheTitle, cacheArtist) = canonicalCacheKey(trackTitle, trackArtist)
        val existing = findCachedEntity(trackTitle, trackArtist, requiredTimingType = null)
        val baseLabel = candidate.sourceLabel
            .removeSuffix(" · 手動")
            .trim()
        val manualLabel = "$baseLabel · 手動"
        val doc = persistResolved(
            resolved = candidate.lyrics.copy(
                title = cacheTitle,
                artist = cacheArtist,
                sourceLabel = manualLabel
            ),
            existingHint = existing,
            preserveExactSourceLabel = true
        )
        return doc.copy(title = trackTitle.trim().ifBlank { doc.title }, artist = trackArtist.trim().ifBlank { doc.artist })
    }

    suspend fun ensureStarterDataSeeded() {
        if (lyricDao.count() == 0) {
            StarterLyricsCatalog.starterTracks.forEach { entity ->
                lyricDao.insert(entity)
            }
        }
    }

    suspend fun searchOnline(
        query: String,
        filter: LyricsProviderFilter = LyricsProviderFilter.ALL,
        appleMusicToken: String = "",
        musixmatchToken: String = "",
        sourceConfigs: List<com.example.data.model.LyricSourceConfig> = com.example.data.model.LyricSourceConfig.defaults()
    ): Result<List<OnlineLyricCandidate>> = runCatching {
        MultiSourceLyricsProvider.search(
            query = query,
            filter = filter,
            appleMusicToken = appleMusicToken,
            musixmatchToken = musixmatchToken,
            sourceConfigs = sourceConfigs
        )
    }

    private suspend fun findCachedEntity(
        rawTitle: String,
        rawArtist: String,
        requiredTimingType: String? = null
    ): CachedLyricEntity? {
        val trimmedTitle = rawTitle.trim()
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(trimmedTitle).ifBlank { trimmedTitle }
        val artistVariants = MultiSourceLyricsProvider.artistSearchVariants(rawArtist.trim())
            .ifEmpty { listOf(rawArtist.trim()) }
        val titleVariants = listOf(cleanTitle, trimmedTitle).filter { it.isNotBlank() }.distinct()

        for (t in titleVariants) {
            for (a in artistVariants) {
                val found = if (requiredTimingType != null) {
                    lyricDao.findByTitleArtistAndTiming(t, a, requiredTimingType)
                } else {
                    lyricDao.findByTitleAndArtist(t, a)
                }
                if (found != null) return found
            }
        }
        return null
    }

    private fun canonicalCacheKey(title: String, artist: String): Pair<String, String> {
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        val cleanTitle = MultiSourceLyricsProvider.cleanQueryTitle(trimmedTitle).ifBlank { trimmedTitle }
        val canonicalArtist = MultiSourceLyricsProvider.resolveArtistAlias(trimmedArtist).ifBlank { trimmedArtist }
        return cleanTitle to canonicalArtist
    }

    suspend fun findOrFetchForMedia(
        title: String,
        artist: String,
        durationMs: Long,
        prefs: com.example.data.model.DisplayPreferences,
        album: String = "",
        forceRefetch: Boolean = false
    ): Pair<LyricsDocument, String?>? {
        if (title.isBlank()) return null

        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        val (cacheTitle, cacheArtist) = canonicalCacheKey(trimmedTitle, trimmedArtist)

        // Check custom imported/edited/manually-selected entries first so user overrides are respected unless force-refetching
        val anyCached = findCachedEntity(trimmedTitle, trimmedArtist, requiredTimingType = null)
        val isCustomEntry = !forceRefetch && anyCached != null && isManualEntry(anyCached)
        if (isCustomEntry && anyCached != null) {
            val doc = entityToDocument(anyCached).copy(title = trimmedTitle, artist = trimmedArtist)
            MultiSourceLyricsProvider.seedCachedCandidate(doc)
            return doc to null
        }

        if (prefs.preferWordByWordLyrics) {
            // 1. Only return cached lyrics immediately when they are TRUE word-timed ("word") AND match current source version
            if (!forceRefetch) {
                val wordCached = findCachedEntity(trimmedTitle, trimmedArtist, requiredTimingType = "word")
                if (wordCached != null && isCacheVersionCurrent(wordCached, durationMs)) {
                    val doc = entityToDocument(wordCached)
                    if (doc.hasWordTiming) {
                        val hydrated = doc.copy(title = trimmedTitle, artist = trimmedArtist)
                        MultiSourceLyricsProvider.seedCachedCandidate(hydrated)
                        return hydrated to null
                    }
                }
            }

            // 2. Otherwise (stale "line" cache or force refetch), run strict word-first fetch
            val staleLineCached = findCachedEntity(trimmedTitle, trimmedArtist, requiredTimingType = "line")
                ?: anyCached?.takeIf { it.timingType != "word" }
            val resolved = MultiSourceLyricsProvider.autoFetchBestForMedia(
                title = trimmedTitle,
                artist = trimmedArtist,
                album = album,
                durationMs = durationMs,
                prefs = prefs
            )

            if (resolved != null && resolved.hasWordTiming) {
                val upgradedDoc = persistResolved(
                    resolved.copy(title = cacheTitle, artist = cacheArtist),
                    existingHint = staleLineCached ?: anyCached
                )
                return upgradedDoc.copy(title = trimmedTitle, artist = trimmedArtist) to null
            }

            // 3. All word sources failed: never permanently cache "not found"; only allow line fallback if enabled
            if (!prefs.lineSourcesEnabled) {
                return null
            }

            if (resolved != null) {
                val savedLine = persistResolved(
                    resolved.copy(title = cacheTitle, artist = cacheArtist),
                    existingHint = staleLineCached ?: anyCached
                )
                return savedLine.copy(title = trimmedTitle, artist = trimmedArtist) to null
            }

            return if (forceRefetch) null else staleLineCached?.let {
                val hydrated = entityToDocument(it).copy(title = trimmedTitle, artist = trimmedArtist)
                MultiSourceLyricsProvider.seedCachedCandidate(hydrated)
                hydrated to null
            }
        } else {
            // Line-synced preference mode: check "line" cache first, then "word" cache
            if (!forceRefetch) {
                val cached = findCachedEntity(trimmedTitle, trimmedArtist, requiredTimingType = "line")
                    ?: findCachedEntity(trimmedTitle, trimmedArtist, requiredTimingType = "word")
                    ?: anyCached
                if (cached != null && isCacheVersionCurrent(cached, durationMs)) {
                    val hydrated = entityToDocument(cached).copy(title = trimmedTitle, artist = trimmedArtist)
                    MultiSourceLyricsProvider.seedCachedCandidate(hydrated)
                    return hydrated to null
                }
            }

            val resolved = MultiSourceLyricsProvider.autoFetchBestForMedia(
                title = trimmedTitle,
                artist = trimmedArtist,
                album = album,
                durationMs = durationMs,
                prefs = prefs
            ) ?: return null
            val doc = persistResolved(resolved.copy(title = cacheTitle, artist = cacheArtist), existingHint = anyCached)
            return doc.copy(title = trimmedTitle, artist = trimmedArtist) to resolved.coverUrl
        }
    }

    private fun isCacheVersionCurrent(entity: CachedLyricEntity, expectedDurationMs: Long): Boolean {
        if (entity.timingType.isBlank()) return false
        val versionOk = entity.rawLrc.contains(CACHE_VERSION_MARKER) || entity.source.contains("匯入") || entity.source.contains("編輯")
        if (!versionOk) return false
        if (expectedDurationMs > 0L && entity.durationMs > 0L) {
            if (kotlin.math.abs(expectedDurationMs - entity.durationMs) > 6_000L) return false
        }
        return true
    }

    suspend fun saveOnlineCandidate(
        candidate: OnlineLyricCandidate,
        appleMusicToken: String = "",
        musixmatchToken: String = "",
        allowWordByWord: Boolean = true
    ): Pair<LyricsDocument, String?>? {
        val resolved = MultiSourceLyricsProvider.resolveLyrics(
            candidate = candidate,
            appleMusicToken = appleMusicToken,
            musixmatchToken = musixmatchToken,
            allowWordByWord = allowWordByWord
        ) ?: return null
        val (cacheTitle, cacheArtist) = canonicalCacheKey(resolved.title, resolved.artist)
        val doc = persistResolved(resolved.copy(title = cacheTitle, artist = cacheArtist))
        return doc.copy(title = resolved.title, artist = resolved.artist) to (resolved.coverUrl ?: candidate.coverUrl)
    }

    private suspend fun persistResolved(
        resolved: ResolvedOnlineLyrics,
        existingHint: CachedLyricEntity? = null,
        preserveExactSourceLabel: Boolean = false
    ): LyricsDocument {
        val (cacheTitle, cacheArtist) = canonicalCacheKey(resolved.title, resolved.artist)
        val baseRaw = if (!resolved.translationLrc.isNullOrBlank()) {
            "${resolved.rawLyrics}\n$TRANSLATION_DELIMITER\n${resolved.translationLrc}"
        } else {
            resolved.rawLyrics
        }
        val storedRaw = "$CACHE_VERSION_MARKER\n$baseRaw"
        val parsedProbe = LyricsParser.parse(
            rawText = resolved.rawLyrics,
            fallbackTitle = cacheTitle,
            fallbackArtist = cacheArtist,
            fallbackAlbum = resolved.album,
            fallbackDurationMs = resolved.durationMs
        )
        val isWord = parsedProbe.hasWordTiming || resolved.hasWordTiming
        val timingType = if (isWord) "word" else "line"
        val cleanSourceLabel = if (preserveExactSourceLabel) {
            resolved.sourceLabel.trim()
        } else {
            resolved.sourceLabel
                .substringBefore("・")
                .substringBefore(" ·")
                .trim()
                .ifBlank { resolved.sourceLabel.trim() }
                .let { "$it・${if (isWord) "逐字" else "逐行"}" }
        }

        // Replace any existing row sharing the canonical key (so stale "line" cache is overwritten by "word")
        val existing = existingHint ?: findCachedEntity(cacheTitle, cacheArtist, requiredTimingType = null)
        val entity = CachedLyricEntity(
            id = existing?.id ?: 0L,
            title = cacheTitle,
            artist = cacheArtist,
            album = resolved.album,
            durationMs = resolved.durationMs,
            rawLrc = storedRaw,
            source = cleanSourceLabel,
            timingType = timingType,
            updatedAt = System.currentTimeMillis()
        )
        val id = lyricDao.insert(entity)
        return entityToDocument(entity.copy(id = id))
    }

    suspend fun saveCustomLrc(
        id: Long = 0L,
        title: String,
        artist: String,
        album: String = "",
        rawLrc: String,
        source: String = "自訂匯入"
    ): LyricsDocument {
        val parsed = LyricsParser.parse(
            rawText = rawLrc,
            fallbackTitle = title.ifBlank { "未命名歌曲" },
            fallbackArtist = artist.ifBlank { "未知演出者" },
            fallbackAlbum = album
        )
        val entity = CachedLyricEntity(
            id = id,
            title = parsed.title,
            artist = parsed.artist,
            album = parsed.album,
            durationMs = parsed.durationMs,
            rawLrc = rawLrc,
            source = source,
            timingType = if (parsed.hasWordTiming) "word" else "line",
            updatedAt = System.currentTimeMillis()
        )
        val insertedId = lyricDao.insert(entity)
        return parsed.copy(id = insertedId, sourceLabel = source)
    }

    suspend fun saveTranslationForTrack(
        document: LyricsDocument,
        translationLrc: String?
    ): LyricsDocument {
        val primary = document.rawLrc.split(TRANSLATION_DELIMITER, limit = 2).firstOrNull().orEmpty()
            .ifBlank {
                document.lines
                    .filter { !it.isInstrumental }
                    .joinToString("\n") { line ->
                        val min = line.startMs / 60_000L
                        val sec = (line.startMs % 60_000L) / 1000L
                        val millis = line.startMs % 1000L
                        "[%02d:%02d.%03d]%s".format(min, sec, millis, line.text)
                    }
            }
        val storedRaw = if (!translationLrc.isNullOrBlank()) {
            "$primary\n$TRANSLATION_DELIMITER\n$translationLrc"
        } else {
            primary
        }

        val parsed = LyricsParser.parse(
            rawText = primary,
            fallbackTitle = document.title,
            fallbackArtist = document.artist,
            fallbackAlbum = document.album,
            fallbackDurationMs = document.durationMs,
            id = document.id,
            translationLrc = translationLrc?.takeIf { it.isNotBlank() }
        )

        val existing = (if (document.id > 0L) lyricDao.getById(document.id) else null)
            ?: findCachedEntity(document.title, document.artist)
        val preservedSource = existing?.source ?: document.sourceLabel.ifBlank { document.formatLabel }
        val targetId = if (document.id > 0L) document.id else (existing?.id ?: 0L)
        if (targetId > 0L) {
            val (cacheTitle, cacheArtist) = if (existing != null) {
                existing.title to existing.artist
            } else {
                canonicalCacheKey(document.title, document.artist)
            }
            val entity = CachedLyricEntity(
                id = targetId,
                title = cacheTitle,
                artist = cacheArtist,
                album = document.album,
                durationMs = document.durationMs,
                rawLrc = storedRaw,
                source = preservedSource,
                updatedAt = System.currentTimeMillis()
            )
            lyricDao.insert(entity)
        }
        return parsed.copy(id = targetId, rawLrc = storedRaw, sourceLabel = preservedSource)
    }

    suspend fun deleteTrack(id: Long) {
        lyricDao.deleteById(id)
    }

    suspend fun deleteTracks(ids: List<Long>) {
        if (ids.isEmpty()) return
        lyricDao.deleteByIds(ids)
    }

    suspend fun deleteAllTracks() {
        lyricDao.deleteAll()
    }

    suspend fun deleteCachedForTrack(title: String, artist: String) {
        val target = findCachedEntity(title, artist, requiredTimingType = null)
        if (target != null && !isManualEntry(target)) {
            lyricDao.deleteById(target.id)
        }
    }

    suspend fun clearAutoCacheOnly(): Int {
        val all = lyricDao.getAllOnce()
        val autoIds = all.filter { !isManualEntry(it) }.map { it.id }
        if (autoIds.isNotEmpty()) {
            lyricDao.deleteByIds(autoIds)
        }
        return autoIds.size
    }

    private fun isManualEntry(entity: CachedLyricEntity): Boolean {
        return entity.source.contains("匯入") ||
            entity.source.contains("編輯") ||
            entity.source.contains("手動")
    }

    fun entityToDocument(entity: CachedLyricEntity): LyricsDocument {
        val stripped = entity.rawLrc.removePrefix("$CACHE_VERSION_MARKER\n").removePrefix(CACHE_VERSION_MARKER)
        val parts = stripped.split(TRANSLATION_DELIMITER, limit = 2)
        val primary = parts[0]
        val trans = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        return LyricsParser.parse(
            rawText = primary,
            fallbackTitle = entity.title,
            fallbackArtist = entity.artist,
            fallbackAlbum = entity.album,
            fallbackDurationMs = entity.durationMs,
            id = entity.id,
            translationLrc = trans
        ).copy(sourceLabel = entity.source)
    }

    companion object {
        private const val TRANSLATION_DELIMITER = "<<<LYRICFLOW_TRANSLATION>>>"
        private const val CACHE_VERSION_MARKER = "<<<LYRICFLOW_V4_SPACE>>>"
    }
}
