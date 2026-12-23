package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.example.data.LyricRepository
import com.example.data.local.CachedLyricEntity
import com.example.data.local.PreferencesRepository
import com.example.data.lyrics.ChineseConverter
import com.example.data.lyrics.LyricsParser
import com.example.data.model.ChineseConversionMode
import com.example.data.model.DisplayPreferences
import com.example.data.model.LyricLine
import com.example.data.model.LyricsDocument
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipAspectMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.SyncSource
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.WidgetAccentColor
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.data.remote.CoverArtFetcher
import com.example.data.remote.LyricsTranslator
import com.example.data.remote.MatchedSourceCandidate
import com.example.data.remote.MultiSourceLyricsProvider
import com.example.data.remote.SpotifyApiResult
import com.example.data.remote.SpotifyWebApiManager
import com.example.service.LiveLyricsNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Bridge allowing LyricsEngine to forward Play/Pause, Previous Track, and Next Track
 * controls to the active system music player's MediaController.
 */
interface MediaTransportBridge {
    fun togglePlayPause(): Boolean
    fun skipToPrevious(): Boolean
    fun skipToNext(): Boolean
    fun seekTo(positionMs: Long): Boolean
    fun requestResync(): Boolean = false
    fun activeSessionPackageName(): String? = null
}

data class LyricsPlaybackState(
    val document: LyricsDocument? = null,
    val positionMs: Long = 0L,
    val currentLineIndex: Int = -1,
    val isPlaying: Boolean = false,
    val syncSource: SyncSource = SyncSource.BUILT_IN,
    val systemMediaApp: String? = null,
    val controlledSessionPackage: String? = null,
    val systemMediaConnected: Boolean = false,
    val isFetchingLyrics: Boolean = false,
    val isTranslating: Boolean = false,
    val statusNotice: String? = null,
    val coverArtBitmap: Bitmap? = null,
    val coverTrackKey: String = "",
    val coverVersion: Int = 0,
    val preferences: DisplayPreferences = DisplayPreferences()
) {
    val effectivePositionMs: Long
        get() = (positionMs + (document?.offsetMs ?: 0L) + preferences.lyricOffsetMs + preferences.globalLyricDelayMs).coerceAtLeast(0L)

    val currentLine: LyricLine?
        get() = document?.lines?.getOrNull(currentLineIndex)

    val previousLine: LyricLine?
        get() = if (currentLineIndex > 0) document?.lines?.getOrNull(currentLineIndex - 1) else null

    val nextLine: LyricLine?
        get() = document?.lines?.getOrNull(currentLineIndex + 1)

    val isCurrentInstrumental: Boolean
        get() {
            val line = currentLine
            if (line != null) return line.isInstrumental
            val first = document?.lines?.firstOrNull() ?: return false
            return effectivePositionMs < first.startMs
        }

    val instrumentalProgress: Float
        get() {
            val line = currentLine ?: return 0f
            if (!line.isInstrumental) return 0f
            val span = (line.endMs - line.startMs).coerceAtLeast(1L)
            return ((effectivePositionMs - line.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }

    val displayTitle: String
        get() = ChineseConverter.convert(document?.title ?: "詞韻同步歌詞", preferences.chineseMode)

    val displayArtist: String
        get() = ChineseConverter.convert(document?.artist ?: "選擇歌曲或連結播放器", preferences.chineseMode)

    val displayCurrentLine: String
        get() {
            if (isCurrentInstrumental) return LyricsParser.INSTRUMENTAL_SYMBOL
            val raw = currentLine?.text
                ?: document?.lines?.firstOrNull()?.text
                ?: when {
                    isFetchingLyrics -> "正在搜尋歌詞…"
                    document?.formatLabel == "未找到逐字歌詞" -> "未找到逐字歌詞"
                    document?.formatLabel == "未找到歌詞" -> "未找到同步歌詞"
                    else -> "點擊播放即可在桌面、通知與子母畫面同步歌詞"
                }
            return ChineseConverter.convert(raw, preferences.chineseMode)
        }

    val displayCurrentTranslation: String?
        get() {
            if (isCurrentInstrumental || !preferences.showTranslation) return null
            val line = currentLine ?: return null
            val raw = line.translation ?: return null
            if (com.example.data.model.isRedundantTranslation(line.text, raw, line.pronunciation)) return null
            return ChineseConverter.convert(raw, preferences.chineseMode)
        }

    val hasAnyTranslation: Boolean
        get() = document?.lines?.any {
            !it.isInstrumental &&
                !com.example.data.model.isRedundantTranslation(it.text, it.translation, it.pronunciation)
        } == true

    val displayPreviousLine: String?
        get() {
            val prev = previousLine ?: return null
            if (prev.isInstrumental) return null
            return ChineseConverter.convert(prev.text, preferences.chineseMode)
        }

    val displayNextLine: String?
        get() {
            val next = nextLine ?: return null
            if (next.isInstrumental) return LyricsParser.INSTRUMENTAL_SYMBOL
            return ChineseConverter.convert(next.text, preferences.chineseMode)
        }

    val durationMs: Long
        get() = maxOf(document?.durationMs ?: 0L, document?.lines?.lastOrNull()?.endMs ?: 0L, 1L)

    val progressFraction: Float
        get() = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * Real-time synchronized lyrics engine acting as the single source of truth for:
 * - Main Compose UI
 * - Home Screen App Widget
 * - Live Notification Foreground Service (including album cover Large Icon)
 * - Picture-in-Picture floating window
 */
class LyricsEngine(
    private val appContext: Context,
    val repository: LyricRepository,
    val preferencesRepository: PreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(LyricsPlaybackState())
    val state: StateFlow<LyricsPlaybackState> = _state.asStateFlow()

    val fetchLogs = repository.lastFetchLogs
    val matchedSourceCandidates = repository.matchedSourceCandidates
    val isProbingAllSources = repository.isProbingAllSources

    private var tickerJob: Job? = null
    private var mediaFetchJob: Job? = null
    private var probeSourcesJob: Job? = null
    private var coverFetchJob: Job? = null
    private var translationJob: Job? = null
    private var spotifyPollingJob: Job? = null
    private var mediaRequestGeneration: Long = 0L
    private var coverRequestGeneration: Long = 0L
    private var activeCoverTrackKey: String = ""
    private var activeFallbackCoverBitmap: Bitmap? = null
    private var activeFallbackCoverUri: String? = null
    private var lastEmbeddedCoverFingerprint: Long = 0L
    private var cachedLibraryList: List<CachedLyricEntity> = emptyList()
    private var mediaTransportBridge: MediaTransportBridge? = null

    private var lastSystemMediaKey: String? = null
    private var systemAnchorPosMs: Long = 0L
    private var systemAnchorElapsedMs: Long = 0L
    private var systemPlaybackSpeed: Float = 1f
    private var lastUserSeekElapsedMs: Long = 0L
    private var lastUserSeekTargetMs: Long = 0L
    private var spotifyCommandNoticeCallback: ((String) -> Unit)? = null

    private var onSurfaceSync: ((LyricsPlaybackState) -> Unit)? = null
    private var onNotificationTickSync: ((LyricsPlaybackState) -> Unit)? = null
    private var onWidgetVinylTick: ((LyricsPlaybackState, Float) -> Unit)? = null
    private var autoCloseJob: Job? = null
    private var lastNotifWordTickElapsedMs: Long = 0L
    private var lastNotifProgressTickElapsedMs: Long = 0L
    private var lastWidgetVinylTickElapsedMs: Long = 0L
    private var widgetVinylAngleDeg: Float = 0f
    private var lastNotifiedLineIndex: Int = Int.MIN_VALUE
    private var lastNotifiedTitle: String? = null
    private var lastNotifiedPlaying: Boolean? = null
    private var lastNotifiedCoverVersion: Int = -1
    private var lastNotifiedPrefs: DisplayPreferences? = null

    init {
        scope.launch {
            repository.ensureStarterDataSeeded()
            val initialDocs = repository.cachedLyrics.first()
            cachedLibraryList = initialDocs
            if (_state.value.document == null && initialDocs.isNotEmpty()) {
                val firstDoc = repository.entityToDocument(initialDocs.first())
                loadDocument(firstDoc, autoPlay = false, source = SyncSource.BUILT_IN)
            }
        }

        scope.launch {
            repository.cachedLyrics.collect { list ->
                cachedLibraryList = list
            }
        }

        LiveLyricsNotificationManager.setMediaSessionListener(object : LiveLyricsNotificationManager.MediaSessionListener {
            override fun onPlay() {
                if (!_state.value.isPlaying) togglePlayPause()
            }

            override fun onPause() {
                if (_state.value.isPlaying) togglePlayPause()
            }

            override fun onSkipToPrevious() {
                previousTrack()
            }

            override fun onSkipToNext() {
                nextTrack()
            }

            override fun onSeekTo(posMs: Long) {
                seekTo(posMs)
            }
        })

        scope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                _state.update { current ->
                    val updated = current.copy(preferences = prefs)
                    updated.copy(currentLineIndex = computeLineIndex(updated.document, updated.effectivePositionMs))
                }
                syncSpotifyPollingLifecycle(prefs)
                dispatchSurfaceSyncIfNeeded(force = true)
            }
        }
    }

    fun registerSurfaceSyncCallback(callback: (LyricsPlaybackState) -> Unit) {
        onSurfaceSync = callback
        dispatchSurfaceSyncIfNeeded(force = true)
    }

    fun registerMediaTransportBridge(bridge: MediaTransportBridge?) {
        mediaTransportBridge = bridge
        val pkg = bridge?.activeSessionPackageName()
        if (bridge == null || pkg != null) {
            _state.update { it.copy(controlledSessionPackage = pkg) }
        }
    }

    fun updateControlledSessionPackage(packageName: String?) {
        _state.update { current ->
            if (current.controlledSessionPackage == packageName) current
            else current.copy(controlledSessionPackage = packageName)
        }
    }

    fun registerNoticeCallback(callback: ((String) -> Unit)?) {
        spotifyCommandNoticeCallback = callback
    }

    fun loadDocument(
        document: LyricsDocument,
        autoPlay: Boolean = true,
        source: SyncSource = SyncSource.BUILT_IN,
        initialPositionMs: Long = 0L,
        embeddedCover: Bitmap? = null,
        coverUri: String? = null,
        isFromAutoMediaFetch: Boolean = false
    ) {
        if (!isFromAutoMediaFetch) {
            // Cancel any pending system/Spotify lyrics fetch so it can never overwrite a manual track switch
            mediaRequestGeneration++
            mediaFetchJob?.cancel()
            mediaFetchJob = null
            if (source == SyncSource.BUILT_IN) {
                lastSystemMediaKey = null
            }
        }
        val trackKey = CoverArtFetcher.cacheKeyOf(document.title, document.artist)
        val sameTrack = trackKey == activeCoverTrackKey
        if (!isFromAutoMediaFetch) {
            activeFallbackCoverBitmap = null
            activeFallbackCoverUri = null
            if (!sameTrack) {
                probeSourcesJob?.cancel()
                repository.clearCurrentTrackFetchState()
                MultiSourceLyricsProvider.seedCachedCandidate(document)
            }
        }
        val validEmbedded = embeddedCover?.takeIf { !CoverArtFetcher.isLikelyPlaceholderArtwork(it) }
        val cachedForTrack = CoverArtFetcher.getCached(document.title, document.artist)
        val freshBitmap = validEmbedded ?: cachedForTrack
        activeCoverTrackKey = trackKey

        // NEVER carry over the previous song's cover art when switching to a different song
        val nextCoverBitmap = if (sameTrack) {
            freshBitmap ?: _state.value.coverArtBitmap
        } else {
            lastEmbeddedCoverFingerprint = CoverArtFetcher.computeVisualFingerprint(validEmbedded)
            freshBitmap
        }

        _state.update { current ->
            val coverChanged = nextCoverBitmap != current.coverArtBitmap || (!sameTrack)
            val next = current.copy(
                document = document,
                positionMs = initialPositionMs.coerceAtLeast(0L),
                isPlaying = autoPlay,
                syncSource = source,
                isFetchingLyrics = false,
                isTranslating = false,
                statusNotice = null,
                coverArtBitmap = nextCoverBitmap,
                coverTrackKey = trackKey,
                coverVersion = if (coverChanged) current.coverVersion + 1 else current.coverVersion
            )
            next.copy(currentLineIndex = computeLineIndex(next.document, next.effectivePositionMs))
        }
        if (autoPlay) startTicker() else stopTicker()
        dispatchSurfaceSyncIfNeeded(force = true)

        resolveCoverArtAsync(
            trackKey = trackKey,
            title = document.title,
            artist = document.artist,
            embeddedBitmap = embeddedCover,
            artUri = coverUri,
            fallbackOriginalBitmap = if (isFromAutoMediaFetch) activeFallbackCoverBitmap else null,
            fallbackOriginalUri = if (isFromAutoMediaFetch) activeFallbackCoverUri else null
        )

        // Auto-translate if user enabled it and the loaded document has no translations yet
        val hasTrans = document.lines.any { !it.isInstrumental && !it.translation.isNullOrBlank() }
        if (_state.value.preferences.autoTranslateEnabled && !hasTrans) {
            translateCurrentLyrics(_state.value.preferences.translationTargetLang) { _, _ -> }
        }
    }

    private fun shouldUseSpotifyWebApi(prefs: DisplayPreferences): Boolean =
        prefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API && isSpotifyAuthenticated(prefs)

    private fun syncControlledSessionFromBridge() {
        val pkg = mediaTransportBridge?.activeSessionPackageName()
        updateControlledSessionPackage(pkg)
    }

    fun togglePlayPause() {
        val current = _state.value
        if (shouldUseSpotifyWebApi(current.preferences)) {
            val targetPlaying = !current.isPlaying
            val method = "PUT"
            val path = if (targetPlaying) "/me/player/play" else "/me/player/pause"
            runSpotifyPlaybackCommand(method, path) {
                systemAnchorPosMs = current.positionMs
                systemAnchorElapsedMs = SystemClock.elapsedRealtime()
                _state.update { it.copy(isPlaying = targetPlaying) }
                if (targetPlaying) startTicker() else stopTicker()
                dispatchSurfaceSyncIfNeeded(force = true)
            }
            return
        }
        // Always try active MediaSession bridge first regardless of syncSource; only fall back to local if bridge returns false
        if (mediaTransportBridge?.togglePlayPause() == true) {
            syncControlledSessionFromBridge()
            return
        }

        if (current.document == null) return
        val shouldRestart = !current.isPlaying && current.positionMs >= current.durationMs - 400L
        val nextPos = if (shouldRestart) 0L else current.positionMs
        val nextPlaying = !current.isPlaying

        _state.update {
            val updated = it.copy(
                syncSource = SyncSource.BUILT_IN,
                positionMs = nextPos,
                isPlaying = nextPlaying
            )
            updated.copy(currentLineIndex = computeLineIndex(updated.document, updated.effectivePositionMs))
        }

        if (nextPlaying) startTicker() else stopTicker()
        dispatchSurfaceSyncIfNeeded(force = true)
    }

    /**
     * Switches to the previous track:
     * - Sends command via Spotify Web API ONLY when user manually chose Spotify Web API mode and authenticated
     * - Otherwise forwards to active system MediaSession bridge regardless of syncSource
     * - Falls back to cycling the local library only when bridge is absent or returns false
     */
    fun previousTrack() {
        val current = _state.value
        if (shouldUseSpotifyWebApi(current.preferences)) {
            runSpotifyPlaybackCommand("POST", "/me/player/previous") {
                scope.launch(Dispatchers.IO) {
                    delay(550L)
                    pollSpotifyOnce()
                    delay(750L)
                    pollSpotifyOnce()
                }
            }
            return
        }
        if (mediaTransportBridge?.skipToPrevious() == true) {
            syncControlledSessionFromBridge()
            return
        }
        switchLocalLibraryTrack(step = -1)
    }

    /**
     * Switches to the next track:
     * - Sends command via Spotify Web API ONLY when user manually chose Spotify Web API mode and authenticated
     * - Otherwise forwards to active system MediaSession bridge regardless of syncSource
     * - Falls back to cycling the local library only when bridge is absent or returns false
     */
    fun nextTrack() {
        val current = _state.value
        if (shouldUseSpotifyWebApi(current.preferences)) {
            runSpotifyPlaybackCommand("POST", "/me/player/next") {
                scope.launch(Dispatchers.IO) {
                    delay(550L)
                    pollSpotifyOnce()
                    delay(750L)
                    pollSpotifyOnce()
                }
            }
            return
        }
        if (mediaTransportBridge?.skipToNext() == true) {
            syncControlledSessionFromBridge()
            return
        }
        switchLocalLibraryTrack(step = +1)
    }

    private fun switchLocalLibraryTrack(step: Int) {
        val tracks = cachedLibraryList
        if (tracks.isEmpty()) return
        val currentId = _state.value.document?.id
        val currentIndex = tracks.indexOfFirst { it.id == currentId }
        val nextIndex = if (currentIndex == -1) {
            0
        } else {
            Math.floorMod(currentIndex + step, tracks.size)
        }
        val targetEntity = tracks[nextIndex]
        val doc = repository.entityToDocument(targetEntity)
        loadDocument(
            document = doc,
            autoPlay = true,
            source = SyncSource.BUILT_IN,
            initialPositionMs = 0L
        )
    }

    fun seekTo(positionMs: Long) {
        val current = _state.value
        val clamped = positionMs.coerceIn(0L, current.durationMs)
        val nowElapsed = SystemClock.elapsedRealtime()
        if (shouldUseSpotifyWebApi(current.preferences)) {
            systemAnchorPosMs = clamped
            systemAnchorElapsedMs = nowElapsed
            lastUserSeekElapsedMs = nowElapsed
            lastUserSeekTargetMs = clamped
            runSpotifyPlaybackCommand("PUT", "/me/player/seek?position_ms=$clamped")
        } else {
            val bridge = mediaTransportBridge
            if (bridge != null) {
                val forwarded = bridge.seekTo(clamped)
                syncControlledSessionFromBridge()
                if (forwarded) {
                    systemAnchorPosMs = clamped
                    systemAnchorElapsedMs = nowElapsed
                    lastUserSeekElapsedMs = nowElapsed
                    lastUserSeekTargetMs = clamped
                } else if (current.syncSource == SyncSource.SYSTEM_MEDIA || bridge.activeSessionPackageName() != null) {
                    lastUserSeekElapsedMs = 0L
                    spotifyCommandNoticeCallback?.invoke("目前播放器不支援直接跳轉時間軸")
                    return
                }
            } else if (current.syncSource == SyncSource.SYSTEM_MEDIA) {
                spotifyCommandNoticeCallback?.invoke("通知監聽服務尚未連線，無法跳轉目前播放器")
                return
            }
        }
        _state.update {
            val updated = it.copy(positionMs = clamped)
            updated.copy(currentLineIndex = computeLineIndex(updated.document, updated.effectivePositionMs))
        }
        dispatchSurfaceSyncIfNeeded(force = true)
    }

    fun onTracksDeleted(ids: List<Long>) {
        if (ids.isEmpty()) return
        val current = _state.value
        val activeId = current.document?.id ?: return
        if (current.syncSource == SyncSource.BUILT_IN && activeId in ids) {
            stopTicker()
            val remaining = cachedLibraryList.firstOrNull { it.id !in ids }
            if (remaining != null) {
                loadDocument(
                    document = repository.entityToDocument(remaining),
                    autoPlay = false,
                    source = SyncSource.BUILT_IN,
                    initialPositionMs = 0L
                )
            } else {
                _state.update {
                    it.copy(
                        document = null,
                        currentLineIndex = -1,
                        positionMs = 0L,
                        isPlaying = false,
                        coverArtBitmap = null,
                        coverTrackKey = "",
                        coverVersion = it.coverVersion + 1
                    )
                }
                dispatchSurfaceSyncIfNeeded(force = true)
            }
        }
    }

    fun jumpToLine(index: Int) {
        val cur = _state.value
        val lines = cur.document?.lines ?: return
        val target = lines.getOrNull(index) ?: return
        val rawPos = (target.startMs - (cur.document.offsetMs) - cur.preferences.lyricOffsetMs - cur.preferences.globalLyricDelayMs)
            .coerceAtLeast(0L)
        seekTo(rawPos)
    }

    fun adjustOffset(deltaMs: Long) {
        scope.launch {
            val next = (_state.value.preferences.lyricOffsetMs + deltaMs).coerceIn(-10_000L, 10_000L)
            preferencesRepository.setLyricOffsetMs(next)
        }
    }

    fun setChineseMode(mode: ChineseConversionMode) {
        scope.launch { preferencesRepository.setChineseMode(mode) }
    }

    fun cycleChineseMode() {
        val modes = ChineseConversionMode.entries
        val next = modes[(_state.value.preferences.chineseMode.ordinal + 1) % modes.size]
        setChineseMode(next)
    }

    fun setLiveNotificationEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setLiveNotificationEnabled(enabled) }
    }

    fun setShowTranslation(show: Boolean) {
        scope.launch { preferencesRepository.setShowTranslation(show) }
    }

    fun setShowProgressInNotification(show: Boolean) {
        scope.launch { preferencesRepository.setShowProgressInNotification(show) }
    }

    fun setWordByWordEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setWordByWordEnabled(enabled) }
    }

    fun setPreferWordByWordLyrics(enabled: Boolean) {
        val updatedPrefs = _state.value.preferences.copy(preferWordByWordLyrics = enabled)
        _state.update { it.copy(preferences = updatedPrefs) }
        scope.launch {
            preferencesRepository.setPreferWordByWordLyrics(enabled)
            refetchCurrentTrackForSettingsChange(updatedPrefs)
        }
    }

    fun setSourceConfigs(configs: List<com.example.data.model.LyricSourceConfig>) {
        val updatedPrefs = _state.value.preferences.copy(sourceConfigs = configs)
        _state.update { it.copy(preferences = updatedPrefs) }
        scope.launch {
            preferencesRepository.setSourceConfigs(configs)
            refetchCurrentTrackForSettingsChange(updatedPrefs)
        }
    }

    /**
     * Re-evaluates cache & force-refetches the active track whenever word/line preferences,
     * enabled source toggles, or the user explicitly presses 「重新抓取歌詞」.
     */
    fun forceRefetchCurrentTrack() {
        refetchCurrentTrackForSettingsChange(_state.value.preferences, forceRefetch = true)
    }

    /**
     * Full stage Refresh button handler (PDF Page 8):
     * 1. Re-reads live Media Session / Spotify Web API metadata & playback position.
     * 2. Clears cached lyrics ONLY for the active track.
     * 3. Force-refetches word-synced lyrics and refreshes the source badge.
     */
    fun refreshCurrentPlaybackAndLyrics() {
        val current = _state.value
        val doc = current.document
        val prefs = current.preferences
        _state.update {
            it.copy(
                isFetchingLyrics = true,
                statusNotice = "正在重新讀取播放狀態並抓取逐字歌詞…"
            )
        }
        scope.launch(Dispatchers.IO) {
            if (doc != null && doc.title.isNotBlank() && doc.title != "詞韻同步歌詞") {
                repository.deleteCachedForTrack(doc.title, doc.artist)
            }
            if (prefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API && isSpotifyAuthenticated(prefs)) {
                lastSystemMediaKey = null
                pollSpotifyOnce()
                return@launch
            }
            val resynced = mediaTransportBridge?.requestResync() == true
            if (resynced) {
                lastSystemMediaKey = null
            }
            launchMain {
                refetchCurrentTrackForSettingsChange(_state.value.preferences, forceRefetch = true)
            }
        }
    }

    fun clearLyricsCache(onDone: (() -> Unit)? = null) {
        scope.launch(Dispatchers.IO) {
            repository.deleteAllTracks()
            launchMain {
                _state.update {
                    it.copy(statusNotice = "已清除所有快取歌詞，點擊「重新抓取歌詞」可立即重查")
                }
                onDone?.invoke()
            }
        }
    }

    fun clearAutoCacheOnly(onDone: ((Int) -> Unit)? = null) {
        scope.launch(Dispatchers.IO) {
            val removed = repository.clearAutoCacheOnly()
            launchMain {
                _state.update {
                    it.copy(statusNotice = "已清除 $removed 筆自動快取（保留手動匯入／編輯／選定）")
                }
                onDone?.invoke(removed)
            }
        }
    }

    private fun refetchCurrentTrackForSettingsChange(
        updatedPrefs: DisplayPreferences,
        forceRefetch: Boolean = true
    ) {
        val doc = _state.value.document ?: return
        val title = doc.title.trim()
        val artist = doc.artist.trim()
        if (title.isBlank() || title == "詞韻同步歌詞") return
        val durationMs = doc.durationMs
        val syncSource = _state.value.syncSource
        val requestGen = ++mediaRequestGeneration
        val savedCoverUri = activeFallbackCoverUri
        probeSourcesJob?.cancel()
        repository.clearCurrentTrackFetchState()

        _state.update {
            it.copy(
                isFetchingLyrics = true,
                statusNotice = if (updatedPrefs.preferWordByWordLyrics) {
                    "正在重新尋找「$title」逐字歌詞…"
                } else {
                    "正在重新載入「$title」歌詞…"
                }
            )
        }
        mediaFetchJob?.cancel()
        mediaFetchJob = scope.launch(Dispatchers.IO) {
            val fetchedPair = repository.findOrFetchForMedia(
                title = title,
                artist = artist,
                album = doc.album,
                durationMs = durationMs,
                prefs = updatedPrefs,
                forceRefetch = forceRefetch
            )
            if (!isActive) return@launch
            launch(Dispatchers.Main.immediate) {
                if (!isActive || requestGen != mediaRequestGeneration) return@launch
                if (fetchedPair != null) {
                    val (fetched, _) = fetchedPair
                    val livePos = if (syncSource == SyncSource.BUILT_IN) {
                        _state.value.positionMs
                    } else {
                        computeExtrapolatedSystemPosition()
                    }
                    loadDocument(
                        document = fetched,
                        autoPlay = _state.value.isPlaying,
                        source = syncSource,
                        initialPositionMs = livePos,
                        embeddedCover = null,
                        coverUri = savedCoverUri,
                        isFromAutoMediaFetch = true
                    )
                } else {
                    val missingLabel = if (updatedPrefs.preferWordByWordLyrics && !updatedPrefs.lineSourcesEnabled) {
                        "未找到逐字歌詞"
                    } else {
                        "未找到歌詞"
                    }
                    val notice = if (missingLabel == "未找到逐字歌詞") {
                        "未找到「$title」逐字歌詞（逐行詞源已關閉）"
                    } else {
                        "未找到「$title」同步歌詞，可在「搜尋曲庫」切換來源或匯入 .lrc"
                    }
                    _state.update {
                        it.copy(
                            document = LyricsDocument(
                                id = -1L,
                                title = title,
                                artist = artist,
                                durationMs = durationMs.coerceAtLeast(1L),
                                lines = emptyList(),
                                formatLabel = missingLabel
                            ),
                            currentLineIndex = -1,
                            isFetchingLyrics = false,
                            statusNotice = notice
                        )
                    }
                    dispatchSurfaceSyncIfNeeded(force = true)
                }
            }
        }
    }

    fun probeAllSourcesForCurrentTrack() {
        val doc = _state.value.document ?: return
        val title = doc.title.trim()
        val artist = doc.artist.trim()
        if (title.isBlank() || title == "詞韻同步歌詞") return
        val prefs = _state.value.preferences
        val targetTrackKey = CoverArtFetcher.cacheKeyOf(title, artist)
        probeSourcesJob?.cancel()
        probeSourcesJob = scope.launch(Dispatchers.IO) {
            if (doc.lines.isNotEmpty()) {
                MultiSourceLyricsProvider.seedCachedCandidate(doc)
            }
            val results = repository.probeAllSourcesForTrack(
                title = title,
                artist = artist,
                album = doc.album,
                durationMs = doc.durationMs,
                prefs = prefs
            )
            if (!isActive || activeCoverTrackKey != targetTrackKey) return@launch
            if (results.isEmpty()) return@launch
        }
    }

    fun selectMatchedSourceCandidate(candidate: MatchedSourceCandidate, onDone: (String) -> Unit = {}) {
        val current = _state.value
        val doc = current.document ?: return
        val trackTitle = doc.title
        val trackArtist = doc.artist
        scope.launch(Dispatchers.IO) {
            val savedDoc = repository.saveManualSourceSelection(
                trackTitle = trackTitle,
                trackArtist = trackArtist,
                candidate = candidate
            )
            launchMain {
                _state.update { cur ->
                    val next = cur.copy(
                        document = savedDoc,
                        isFetchingLyrics = false,
                        statusNotice = null
                    )
                    next.copy(currentLineIndex = computeLineIndex(next.document, next.effectivePositionMs))
                }
                dispatchSurfaceSyncIfNeeded(force = true)
                onDone("已切換詞源為「${candidate.sourceLabel}」並保存")
            }
        }
    }

    fun setSelectionStrategy(strategy: com.example.data.model.LyricSelectionStrategy) {
        scope.launch { preferencesRepository.setSelectionStrategy(strategy) }
    }

    fun setMinMatchLevel(level: com.example.data.model.MatchQualityLevel) {
        scope.launch { preferencesRepository.setMinMatchLevel(level) }
    }

    fun setPreferredMatchLevel(level: com.example.data.model.MatchQualityLevel) {
        scope.launch { preferencesRepository.setPreferredMatchLevel(level) }
    }

    fun setUnavailableAction(action: com.example.data.model.UnavailableLyricAction) {
        scope.launch { preferencesRepository.setUnavailableAction(action) }
    }

    fun setAudioPulseEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setAudioPulseEnabled(enabled) }
    }

    fun setAudioPulseIntensity(intensity: Float) {
        scope.launch { preferencesRepository.setAudioPulseIntensity(intensity) }
    }

    fun setFlowStrength(strength: Float) {
        scope.launch { preferencesRepository.setFlowStrength(strength) }
    }

    fun setStageAnchorFraction(fraction: Float) {
        scope.launch { preferencesRepository.setStageAnchorFraction(fraction) }
    }

    fun setTranslationDisplayMode(mode: TranslationDisplayMode) {
        scope.launch { preferencesRepository.setTranslationDisplayMode(mode) }
    }

    fun setStageFontSize(sizeSp: Float) {
        scope.launch { preferencesRepository.setStageFontSize(sizeSp) }
    }

    fun setStageTextAlign(align: StageTextAlignMode) {
        scope.launch { preferencesRepository.setStageTextAlign(align) }
    }

    fun setStageAccentColor(color: WidgetAccentColor) {
        scope.launch { preferencesRepository.setStageAccentColor(color) }
    }

    fun setStageLineSpacing(spacing: StageLineSpacing) {
        scope.launch { preferencesRepository.setStageLineSpacing(spacing) }
    }

    fun setStageShowPronunciation(show: Boolean) {
        scope.launch { preferencesRepository.setStageShowPronunciation(show) }
    }

    fun setStageShowBackgroundVocals(show: Boolean) {
        scope.launch { preferencesRepository.setStageShowBackgroundVocals(show) }
    }

    fun setStageShowActiveCard(show: Boolean) {
        scope.launch { preferencesRepository.setStageShowActiveCard(show) }
    }

    fun setStageBgDimOpacity(dim: Float) {
        scope.launch { preferencesRepository.setStageBgDimOpacity(dim) }
    }

    fun setStageBackgroundStyle(style: com.example.data.model.StageBackgroundStyle) {
        scope.launch { preferencesRepository.setStageBackgroundStyle(style) }
    }

    fun setPipBackgroundStyle(style: com.example.data.model.StageBackgroundStyle) {
        scope.launch { preferencesRepository.setPipBackgroundStyle(style) }
    }

    fun setLiquidGlassStrength(strength: Float) {
        scope.launch { preferencesRepository.setLiquidGlassStrength(strength) }
    }

    fun setHdrGlowIntensity(intensity: Float) {
        scope.launch { preferencesRepository.setHdrGlowIntensity(intensity) }
    }

    fun setBluetoothLyricsEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setBluetoothLyricsEnabled(enabled) }
    }

    fun setPlaybackSourceMode(mode: PlaybackSourceMode) {
        scope.launch { preferencesRepository.setPlaybackSourceMode(mode) }
    }

    fun setSpotifyClientId(clientId: String) {
        scope.launch { preferencesRepository.setSpotifyClientId(clientId) }
    }

    fun saveSpotifyAuth(
        accessToken: String,
        refreshToken: String,
        expiresAtMs: Long,
        userDisplayName: String? = null
    ) {
        scope.launch {
            preferencesRepository.saveSpotifyAuth(accessToken, refreshToken, expiresAtMs, userDisplayName)
        }
    }

    fun disconnectSpotify() {
        stopSpotifyPolling()
        scope.launch {
            preferencesRepository.clearSpotifyAuth()
        }
    }

    fun setWidgetTheme(style: WidgetThemeStyle) {
        scope.launch { preferencesRepository.setWidgetTheme(style) }
    }

    fun setWidgetBgOpacity(opacity: Float) {
        scope.launch { preferencesRepository.setWidgetBgOpacity(opacity) }
    }

    fun setWidgetCornerRadius(radiusDp: Float) {
        scope.launch { preferencesRepository.setWidgetCornerRadius(radiusDp) }
    }

    fun setWidgetFontSize(sizeSp: Float) {
        scope.launch { preferencesRepository.setWidgetFontSize(sizeSp) }
    }

    fun setWidgetTextAlign(align: com.example.data.model.WidgetTextAlign) {
        scope.launch { preferencesRepository.setWidgetTextAlign(align) }
    }

    fun setWidgetAccentColor(color: com.example.data.model.WidgetAccentColor) {
        scope.launch { preferencesRepository.setWidgetAccentColor(color) }
    }

    fun setWidgetShowHeader(show: Boolean) {
        scope.launch { preferencesRepository.setWidgetShowHeader(show) }
    }

    fun setWidgetShowControls(show: Boolean) {
        scope.launch { preferencesRepository.setWidgetShowControls(show) }
    }

    fun setWidgetShowContextLines(show: Boolean) {
        scope.launch { preferencesRepository.setWidgetShowContextLines(show) }
    }

    fun setWidgetLayoutPreset(preset: WidgetLayoutPreset) {
        scope.launch { preferencesRepository.setWidgetLayoutPreset(preset) }
    }

    fun setWidgetShowSecondLine(show: Boolean) {
        scope.launch { preferencesRepository.setWidgetShowSecondLine(show) }
    }

    fun setWidgetShowTranslation(show: Boolean) {
        scope.launch { preferencesRepository.setWidgetShowTranslation(show) }
    }

    fun setNotificationStyleMode(mode: NotificationStyleMode) {
        scope.launch { preferencesRepository.setNotificationStyleMode(mode) }
    }

    fun setAutoTranslateEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setAutoTranslateEnabled(enabled) }
    }

    fun setTranslationTargetLang(lang: TranslationLanguage) {
        scope.launch { preferencesRepository.setTranslationTargetLang(lang) }
    }

    fun setPipAspectMode(mode: PipAspectMode) {
        scope.launch { preferencesRepository.setPipAspectMode(mode) }
    }

    fun setPipStyleMode(mode: PipStyleMode) {
        scope.launch { preferencesRepository.setPipStyleMode(mode) }
    }

    fun setPipSecondLineMode(mode: PipSecondLineMode) {
        scope.launch { preferencesRepository.setPipSecondLineMode(mode) }
    }

    fun setPipCornerRadiusDp(radiusDp: Float) {
        scope.launch { preferencesRepository.setPipCornerRadiusDp(radiusDp) }
    }

    fun setGlobalLyricDelayMs(delayMs: Long) {
        scope.launch { preferencesRepository.setGlobalLyricDelayMs(delayMs) }
    }

    fun adjustGlobalLyricDelayMs(deltaMs: Long) {
        val next = (_state.value.preferences.globalLyricDelayMs + deltaMs).coerceIn(-10_000L, 10_000L)
        scope.launch { preferencesRepository.setGlobalLyricDelayMs(next) }
    }

    fun setFuzzyMatchEnabled(enabled: Boolean) {
        scope.launch { preferencesRepository.setFuzzyMatchEnabled(enabled) }
    }

    fun setLiveActivityAutoStart(enabled: Boolean) {
        scope.launch { preferencesRepository.setLiveActivityAutoStart(enabled) }
    }

    fun setDefaultFullscreenStage(enabled: Boolean) {
        scope.launch { preferencesRepository.setDefaultFullscreenStage(enabled) }
    }

    fun setIslandWidthMode(mode: com.example.data.model.IslandWidthMode) {
        scope.launch { preferencesRepository.setIslandWidthMode(mode) }
    }

    fun setIslandFontSizeMode(mode: com.example.data.model.IslandFontSizeMode) {
        scope.launch { preferencesRepository.setIslandFontSizeMode(mode) }
    }

    fun setIslandUseCoverColor(enabled: Boolean) {
        scope.launch { preferencesRepository.setIslandUseCoverColor(enabled) }
    }

    fun setIslandShowTranslation(enabled: Boolean) {
        scope.launch { preferencesRepository.setIslandShowTranslation(enabled) }
    }

    fun setShowRefreshButtonOnStage(enabled: Boolean) {
        scope.launch { preferencesRepository.setShowRefreshButtonOnStage(enabled) }
    }

    fun setAutoCloseMode(mode: com.example.data.model.AutoCloseDurationMode) {
        scope.launch { preferencesRepository.setAutoCloseMode(mode) }
    }

    fun setStageFontPreset(preset: com.example.data.model.LyricFontPreset) {
        scope.launch { preferencesRepository.setStageFontPreset(preset) }
    }

    fun setStageCustomFont(path: String, displayName: String) {
        scope.launch { preferencesRepository.setStageCustomFont(path, displayName) }
    }

    fun setStageFontWeightValue(weight: Int) {
        scope.launch { preferencesRepository.setStageFontWeightValue(weight) }
    }

    fun setStageLetterSpacingEm(spacingEm: Float) {
        scope.launch { preferencesRepository.setStageLetterSpacingEm(spacingEm) }
    }

    fun setStageLineHeightMultiplier(multiplier: Float) {
        scope.launch { preferencesRepository.setStageLineHeightMultiplier(multiplier) }
    }

    fun setAutoEnterPip(enabled: Boolean) {
        scope.launch { preferencesRepository.setAutoEnterPip(enabled) }
    }

    fun setPipFontSize(sizeSp: Float) {
        scope.launch { preferencesRepository.setPipFontSize(sizeSp) }
    }

    fun setPipTextAlign(align: WidgetTextAlign) {
        scope.launch { preferencesRepository.setPipTextAlign(align) }
    }

    fun setPipAccentColor(color: WidgetAccentColor) {
        scope.launch { preferencesRepository.setPipAccentColor(color) }
    }

    fun setPipShowTranslation(show: Boolean) {
        scope.launch { preferencesRepository.setPipShowTranslation(show) }
    }

    fun setPipShowBackground(show: Boolean) {
        scope.launch { preferencesRepository.setPipShowBackground(show) }
    }

    fun setPipBgDimOpacity(dim: Float) {
        scope.launch { preferencesRepository.setPipBgDimOpacity(dim) }
    }

    fun setPipWordByWord(enabled: Boolean) {
        scope.launch { preferencesRepository.setPipWordByWord(enabled) }
    }

    fun setPipShowTitle(show: Boolean) {
        scope.launch { preferencesRepository.setPipShowTitle(show) }
    }

    fun setPipShowCover(show: Boolean) {
        scope.launch { preferencesRepository.setPipShowCover(show) }
    }

    fun setPipCoverSizeDp(sizeDp: Float) {
        scope.launch { preferencesRepository.setPipCoverSizeDp(sizeDp) }
    }

    fun setRhythmSourceMode(mode: com.example.data.model.RhythmSourceMode) {
        scope.launch { preferencesRepository.setRhythmSourceMode(mode) }
    }

    fun translateCurrentLyrics(
        targetLang: TranslationLanguage,
        onResult: (Boolean, String) -> Unit
    ) {
        val doc = _state.value.document ?: run {
            onResult(false, "目前沒有可翻譯的歌詞")
            return
        }
        val docKey = CoverArtFetcher.cacheKeyOf(doc.title, doc.artist)
        translationJob?.cancel()
        _state.update { it.copy(isTranslating = true) }

        translationJob = scope.launch(Dispatchers.IO) {
            val result = LyricsTranslator.translateDocumentToLrc(doc, targetLang.code)
            val updatedDoc = result.getOrNull()?.let { transLrc ->
                repository.saveTranslationForTrack(doc, transLrc)
            }
            launch(Dispatchers.Main.immediate) {
                val currentDoc = _state.value.document
                val stillSameTrack = currentDoc != null &&
                    CoverArtFetcher.cacheKeyOf(currentDoc.title, currentDoc.artist) == docKey
                if (updatedDoc != null && stillSameTrack) {
                    preferencesRepository.setShowTranslation(true)
                    preferencesRepository.setTranslationTargetLang(targetLang)
                    _state.update { cur ->
                        val updated = cur.copy(
                            document = updatedDoc,
                            isTranslating = false,
                            statusNotice = null
                        )
                        updated.copy(currentLineIndex = computeLineIndex(updated.document, updated.effectivePositionMs))
                    }
                    dispatchSurfaceSyncIfNeeded(force = true)
                    onResult(true, "已翻譯為${targetLang.label}並儲存")
                } else {
                    _state.update { it.copy(isTranslating = false) }
                    val errMsg = result.exceptionOrNull()?.localizedMessage ?: "翻譯失敗，請檢查網路連線"
                    onResult(false, errMsg)
                }
            }
        }
    }

    fun clearCurrentTranslation(onDone: () -> Unit = {}) {
        val doc = _state.value.document ?: return
        translationJob?.cancel()
        scope.launch(Dispatchers.IO) {
            val cleared = repository.saveTranslationForTrack(doc, null)
            launch(Dispatchers.Main.immediate) {
                _state.update { cur ->
                    val updated = cur.copy(document = cleared, isTranslating = false)
                    updated.copy(currentLineIndex = computeLineIndex(updated.document, updated.effectivePositionMs))
                }
                dispatchSurfaceSyncIfNeeded(force = true)
                onDone()
            }
        }
    }

    fun setAppleMusicToken(token: String) {
        scope.launch { preferencesRepository.setAppleMusicToken(token) }
    }

    fun setMusixmatchToken(token: String) {
        scope.launch { preferencesRepository.setMusixmatchToken(token) }
    }

    fun updateSystemMediaConnection(connected: Boolean) {
        _state.update { it.copy(systemMediaConnected = connected) }
    }

    /**
     * Called by LyricsNotificationListenerService whenever Spotify / YouTube Music /
     * Apple Music / system MediaSession changes track, album art, or playback position.
     */
    fun onSystemMediaUpdated(
        packageName: String,
        title: String,
        artist: String,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float,
        coverBitmap: Bitmap? = null,
        coverUri: String? = null,
        fallbackCoverBitmap: Bitmap? = null,
        fallbackCoverUri: String? = null,
        album: String = ""
    ) {
        if (title.isBlank()) return
        // When Spotify Web API mode is explicitly active & authenticated, ignore MediaSession pushes
        val currentPrefs = _state.value.preferences
        if (currentPrefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API && isSpotifyAuthenticated(currentPrefs)) {
            return
        }

        val validCoverBitmap = coverBitmap?.takeIf { !CoverArtFetcher.isLikelyPlaceholderArtwork(it) }
        val validFallbackBitmap = fallbackCoverBitmap?.takeIf {
            !it.isRecycled && !CoverArtFetcher.isLikelyPlaceholderArtwork(it)
        }
        applyExternalMediaSnapshot(
            syncSource = SyncSource.SYSTEM_MEDIA,
            friendlyApp = packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() },
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = isPlaying,
            playbackSpeed = playbackSpeed,
            coverBitmap = validCoverBitmap,
            coverUri = coverUri,
            fallbackCoverBitmap = validFallbackBitmap,
            fallbackCoverUri = fallbackCoverUri?.takeIf { it.isNotBlank() }
        )
    }

    private fun applyExternalMediaSnapshot(
        syncSource: SyncSource,
        friendlyApp: String,
        title: String,
        artist: String,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float,
        coverBitmap: Bitmap?,
        coverUri: String?,
        fallbackCoverBitmap: Bitmap? = null,
        fallbackCoverUri: String? = null,
        album: String = ""
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val mediaKey = "${syncSource.name}|${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val incomingTrackKey = CoverArtFetcher.cacheKeyOf(title, artist)
        val seekAgeMs = if (lastUserSeekElapsedMs > 0L) nowElapsed - lastUserSeekElapsedMs else Long.MAX_VALUE
        val withinSeekGrace = mediaKey == lastSystemMediaKey &&
            seekAgeMs in 0L until 900L &&
            kotlin.math.abs(positionMs - lastUserSeekTargetMs) > 2_000L
        val confirmedUserSeek = mediaKey == lastSystemMediaKey &&
            lastUserSeekElapsedMs > 0L &&
            kotlin.math.abs(positionMs - lastUserSeekTargetMs) <= 2_000L
        if (confirmedUserSeek) {
            lastUserSeekElapsedMs = 0L
        }
        val effectiveIncomingPosMs = if (withinSeekGrace) {
            computeExtrapolatedSystemPosition()
        } else {
            positionMs.coerceAtLeast(0L)
        }
        if (!withinSeekGrace) {
            systemAnchorPosMs = positionMs.coerceAtLeast(0L)
            systemAnchorElapsedMs = nowElapsed
        }
        systemPlaybackSpeed = if (playbackSpeed > 0f) playbackSpeed else 1f

        val safeIncomingCover = coverBitmap?.takeIf {
            !CoverArtFetcher.isLikelyPlaceholderArtwork(it) &&
                !CoverArtFetcher.isSignatureMatchingOtherTrack(incomingTrackKey, it)
        }

        if (mediaKey != lastSystemMediaKey) {
            lastSystemMediaKey = mediaKey
            lastUserSeekElapsedMs = 0L
            val requestGen = ++mediaRequestGeneration
            // Immediately clear previous song's source logs & candidates so they NEVER leak into the new song
            probeSourcesJob?.cancel()
            repository.clearCurrentTrackFetchState()
            activeCoverTrackKey = incomingTrackKey
            activeFallbackCoverBitmap = fallbackCoverBitmap?.takeIf { !it.isRecycled }
            activeFallbackCoverUri = fallbackCoverUri?.takeIf { it.isNotBlank() }
            val cachedForNewTrack = CoverArtFetcher.getCached(title, artist)
            val newTrackCover = safeIncomingCover ?: cachedForNewTrack
            lastEmbeddedCoverFingerprint = CoverArtFetcher.computeVisualFingerprint(safeIncomingCover)
            if (safeIncomingCover != null) {
                CoverArtFetcher.putCached(title, artist, safeIncomingCover)
            }

            // Immediately replace document with an empty placeholder for the incoming track
            // so the previous/next track's lyrics can NEVER linger on screen while fetching or if missing.
            val placeholderDoc = LyricsDocument(
                id = -1L,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(1L),
                lines = emptyList(),
                formatLabel = "搜尋中"
            )

            _state.update {
                it.copy(
                    document = placeholderDoc,
                    currentLineIndex = -1,
                    syncSource = syncSource,
                    systemMediaApp = friendlyApp,
                    systemMediaConnected = true,
                    positionMs = positionMs.coerceAtLeast(0L),
                    isPlaying = isPlaying,
                    isFetchingLyrics = true,
                    statusNotice = "正在從多來源為「$title」搜尋逐字／同步歌詞…",
                    // Immediately drop the previous song's cover art so it never bleeds into the new song
                    coverArtBitmap = newTrackCover,
                    coverTrackKey = incomingTrackKey,
                    coverVersion = it.coverVersion + 1
                )
            }
            if (isPlaying) startTicker() else stopTicker()
            dispatchSurfaceSyncIfNeeded(force = true)

            resolveCoverArtAsync(
                trackKey = incomingTrackKey,
                title = title,
                artist = artist,
                embeddedBitmap = safeIncomingCover,
                artUri = coverUri,
                fallbackOriginalBitmap = activeFallbackCoverBitmap,
                fallbackOriginalUri = activeFallbackCoverUri
            )

            val prefsSnapshot = _state.value.preferences
            mediaFetchJob?.cancel()
            mediaFetchJob = scope.launch(Dispatchers.IO) {
                val fetchedPair = repository.findOrFetchForMedia(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    prefs = prefsSnapshot
                )
                if (!isActive) return@launch
                launch(Dispatchers.Main.immediate) {
                    if (!isActive || requestGen != mediaRequestGeneration || lastSystemMediaKey != mediaKey) {
                        return@launch
                    }
                    if (fetchedPair != null) {
                        val (fetched, _) = fetchedPair
                        val livePos = computeExtrapolatedSystemPosition()
                        loadDocument(
                            document = fetched,
                            autoPlay = _state.value.isPlaying,
                            source = syncSource,
                            initialPositionMs = livePos,
                            embeddedCover = null,
                            coverUri = coverUri,
                            isFromAutoMediaFetch = true
                        )
                    } else {
                        val missingLabel = if (prefsSnapshot.preferWordByWordLyrics && !prefsSnapshot.lineSourcesEnabled) {
                            "未找到逐字歌詞"
                        } else {
                            "未找到歌詞"
                        }
                        val notice = if (missingLabel == "未找到逐字歌詞") {
                            "未找到「$title」逐字歌詞（逐行詞源已關閉）"
                        } else {
                            "未找到「$title」同步歌詞，可在「搜尋曲庫」切換來源或匯入 .lrc"
                        }
                        _state.update {
                            it.copy(
                                document = placeholderDoc.copy(formatLabel = missingLabel),
                                currentLineIndex = -1,
                                isFetchingLyrics = false,
                                statusNotice = notice
                            )
                        }
                        dispatchSurfaceSyncIfNeeded(force = true)
                    }
                }
            }
        } else {
            // Update cover if the media app delivered fresh artwork asynchronously for the SAME track
            if (fallbackCoverBitmap != null && !fallbackCoverBitmap.isRecycled) {
                activeFallbackCoverBitmap = fallbackCoverBitmap
            }
            if (!fallbackCoverUri.isNullOrBlank()) {
                activeFallbackCoverUri = fallbackCoverUri
            }
            val incomingFp = CoverArtFetcher.computeVisualFingerprint(safeIncomingCover)
            val isFreshBitmap = safeIncomingCover != null && !safeIncomingCover.isRecycled &&
                incomingFp != 0L && incomingFp != lastEmbeddedCoverFingerprint

            if (isFreshBitmap && safeIncomingCover != null) {
                lastEmbeddedCoverFingerprint = incomingFp
                CoverArtFetcher.putCached(title, artist, safeIncomingCover)
            }
            _state.update { current ->
                val updatedCover = if (isFreshBitmap) safeIncomingCover else current.coverArtBitmap
                val updated = current.copy(
                    syncSource = syncSource,
                    systemMediaApp = friendlyApp,
                    systemMediaConnected = true,
                    positionMs = effectiveIncomingPosMs,
                    isPlaying = isPlaying,
                    coverArtBitmap = updatedCover,
                    coverTrackKey = incomingTrackKey,
                    coverVersion = if (isFreshBitmap) current.coverVersion + 1 else current.coverVersion
                )
                updated.copy(
                    currentLineIndex = computeLineIndex(
                        document = updated.document,
                        effectivePositionMs = updated.effectivePositionMs,
                        currentIndex = current.currentLineIndex
                    )
                )
            }
            if (isPlaying) startTicker() else stopTicker()
            dispatchSurfaceSyncIfNeeded(force = isFreshBitmap)
        }
    }

    private fun isSpotifyAuthenticated(prefs: DisplayPreferences): Boolean {
        return prefs.spotifyAccessToken.isNotBlank() && prefs.spotifyClientId.isNotBlank()
    }

    private fun syncSpotifyPollingLifecycle(prefs: DisplayPreferences) {
        if (prefs.playbackSourceMode == PlaybackSourceMode.SPOTIFY_WEB_API && isSpotifyAuthenticated(prefs)) {
            if (spotifyPollingJob?.isActive != true) {
                lastSystemMediaKey = null
                startSpotifyPolling()
            }
        } else {
            stopSpotifyPolling()
        }
    }

    private fun startSpotifyPolling() {
        stopSpotifyPolling()
        spotifyPollingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                pollSpotifyOnce()
                delay(1250L)
            }
        }
    }

    private fun stopSpotifyPolling() {
        spotifyPollingJob?.cancel()
        spotifyPollingJob = null
    }

    private suspend fun ensureFreshSpotifyToken(): String? {
        val prefs = _state.value.preferences
        val access = prefs.spotifyAccessToken
        val refresh = prefs.spotifyRefreshToken
        val expiresAt = prefs.spotifyTokenExpiresAtMs
        if (access.isBlank()) return null
        if (expiresAt > 0L && System.currentTimeMillis() > expiresAt - 60_000L && refresh.isNotBlank()) {
            val refreshed = SpotifyWebApiManager.refreshAccessTokenBlocking(prefs.spotifyClientId, refresh)
            return refreshed.fold(
                onSuccess = { tok ->
                    preferencesRepository.saveSpotifyAuth(
                        accessToken = tok.accessToken,
                        refreshToken = tok.refreshToken,
                        expiresAtMs = tok.expiresAtMs
                    )
                    tok.accessToken
                },
                onFailure = { null }
            )
        }
        return access
    }

    private suspend fun pollSpotifyOnce() {
        val token = ensureFreshSpotifyToken() ?: return
        when (val result = SpotifyWebApiManager.fetchCurrentlyPlayingBlocking(token)) {
            is SpotifyApiResult.Success -> {
                val track = result.data
                launchMain {
                    applyExternalMediaSnapshot(
                        syncSource = SyncSource.SPOTIFY_API,
                        friendlyApp = "Spotify API",
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationMs = track.durationMs,
                        positionMs = track.positionMs,
                        isPlaying = track.isPlaying,
                        playbackSpeed = 1f,
                        coverBitmap = null,
                        coverUri = track.coverUrl
                    )
                }
            }
            SpotifyApiResult.NoActivePlayback -> {
                launchMain {
                    if (_state.value.syncSource == SyncSource.SPOTIFY_API && _state.value.isPlaying) {
                        _state.update { it.copy(isPlaying = false) }
                        stopTicker()
                    }
                }
            }
            SpotifyApiResult.Unauthorized -> {
                val prefs = _state.value.preferences
                if (prefs.spotifyRefreshToken.isNotBlank()) {
                    val refreshed = SpotifyWebApiManager.refreshAccessTokenBlocking(prefs.spotifyClientId, prefs.spotifyRefreshToken)
                    if (refreshed.isSuccess) {
                        val tok = refreshed.getOrThrow()
                        preferencesRepository.saveSpotifyAuth(tok.accessToken, tok.refreshToken, tok.expiresAtMs)
                        return
                    }
                }
                preferencesRepository.clearSpotifyAuth()
                launchMain {
                    spotifyCommandNoticeCallback?.invoke("Spotify 登入憑證已失效，請至設定重新登入；目前暫時退回 Media Session")
                }
            }
            is SpotifyApiResult.Error -> {
                // Keep playing state smoothly interpolated on transient errors
            }
        }
    }

    private fun runSpotifyPlaybackCommand(
        method: String,
        pathWithQuery: String,
        onSuccess: (() -> Unit)? = null
    ) {
        scope.launch(Dispatchers.IO) {
            val token = ensureFreshSpotifyToken()
            if (token.isNullOrBlank()) {
                launchMain { spotifyCommandNoticeCallback?.invoke("請先連結 Spotify 帳號") }
                return@launch
            }
            when (val res = SpotifyWebApiManager.sendPlaybackCommandBlocking(token, method, pathWithQuery)) {
                is SpotifyApiResult.Success -> launchMain { onSuccess?.invoke() }
                SpotifyApiResult.Unauthorized -> launchMain {
                    spotifyCommandNoticeCallback?.invoke("Spotify 憑證已失效，請重新授權")
                }
                is SpotifyApiResult.Error -> launchMain {
                    spotifyCommandNoticeCallback?.invoke(res.message)
                }
                SpotifyApiResult.NoActivePlayback -> Unit
            }
        }
    }

    private fun launchMain(block: () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) { block() }
    }

    fun forceSurfaceSync() {
        dispatchSurfaceSyncIfNeeded(force = true)
    }

    private fun resolveCoverArtAsync(
        trackKey: String,
        title: String,
        artist: String,
        embeddedBitmap: Bitmap?,
        artUri: String?,
        fallbackOriginalBitmap: Bitmap? = null,
        fallbackOriginalUri: String? = null
    ) {
        val requestGen = ++coverRequestGeneration
        coverFetchJob?.cancel()
        coverFetchJob = scope.launch(Dispatchers.IO) {
            val resolved = CoverArtFetcher.loadCoverArtBlocking(
                context = appContext,
                title = title,
                artist = artist,
                embeddedBitmap = embeddedBitmap,
                artUriString = artUri,
                fallbackOriginalBitmap = fallbackOriginalBitmap,
                fallbackOriginalUri = fallbackOriginalUri
            )
            launch(Dispatchers.Main.immediate) {
                // Ignore stale late responses from an earlier song
                if (requestGen != coverRequestGeneration || activeCoverTrackKey != trackKey) {
                    return@launch
                }
                _state.update { current ->
                    current.copy(
                        coverArtBitmap = resolved,
                        coverTrackKey = trackKey,
                        coverVersion = current.coverVersion + 1
                    )
                }
                dispatchSurfaceSyncIfNeeded(force = true)
            }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            var lastFrameMs = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(33L)
                val now = SystemClock.elapsedRealtime()
                val delta = (now - lastFrameMs).coerceIn(0L, 500L)
                lastFrameMs = now

                val current = _state.value
                if (!current.isPlaying || current.document == null) {
                    break
                }

                val nextPos = if (current.syncSource == SyncSource.SYSTEM_MEDIA || current.syncSource == SyncSource.SPOTIFY_API) {
                    computeExtrapolatedSystemPosition()
                } else {
                    val advanced = current.positionMs + delta
                    if (advanced >= current.durationMs) {
                        0L
                    } else {
                        advanced
                    }
                }

                val effectivePos = (nextPos + current.document.offsetMs + current.preferences.lyricOffsetMs + current.preferences.globalLyricDelayMs)
                    .coerceAtLeast(0L)
                val nextIndex = computeLineIndex(current.document, effectivePos, current.currentLineIndex)

                _state.update {
                    it.copy(
                        positionMs = nextPos,
                        currentLineIndex = nextIndex
                    )
                }

                dispatchSurfaceSyncIfNeeded(force = false)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun computeExtrapolatedSystemPosition(): Long {
        val elapsed = (SystemClock.elapsedRealtime() - systemAnchorElapsedMs).coerceAtLeast(0L)
        return (systemAnchorPosMs + (elapsed * systemPlaybackSpeed).toLong()).coerceAtLeast(0L)
    }

    private fun computeLineIndex(
        document: LyricsDocument?,
        effectivePositionMs: Long,
        currentIndex: Int = -1
    ): Int {
        val lines = document?.lines ?: return -1
        return resolveLineIndex(lines, effectivePositionMs, currentIndex)
    }

    fun registerNotificationTickCallback(callback: ((LyricsPlaybackState) -> Unit)?) {
        onNotificationTickSync = callback
    }

    fun registerWidgetVinylTickCallback(callback: ((LyricsPlaybackState, Float) -> Unit)?) {
        onWidgetVinylTick = callback
    }

    private fun scheduleOrCancelAutoClose(state: LyricsPlaybackState) {
        if (state.isPlaying) {
            autoCloseJob?.cancel()
            autoCloseJob = null
            if (state.preferences.liveActivityAutoStart && !state.preferences.liveNotificationEnabled) {
                setLiveNotificationEnabled(true)
            }
            return
        }
        val delayMs = state.preferences.autoCloseMode.delayMs
        if (!state.preferences.liveNotificationEnabled || delayMs <= 0L) {
            autoCloseJob?.cancel()
            autoCloseJob = null
            return
        }
        if (autoCloseJob?.isActive == true) return
        autoCloseJob = scope.launch {
            delay(delayMs)
            val latest = _state.value
            if (!latest.isPlaying && latest.preferences.liveNotificationEnabled && latest.preferences.autoCloseMode.delayMs > 0L) {
                setLiveNotificationEnabled(false)
            }
        }
    }

    private fun dispatchSurfaceSyncIfNeeded(force: Boolean) {
        val s = _state.value
        val changed = force ||
            s.currentLineIndex != lastNotifiedLineIndex ||
            s.document?.title != lastNotifiedTitle ||
            s.isPlaying != lastNotifiedPlaying ||
            s.coverVersion != lastNotifiedCoverVersion ||
            s.preferences != lastNotifiedPrefs

        if (changed) {
            lastNotifiedLineIndex = s.currentLineIndex
            lastNotifiedTitle = s.document?.title
            lastNotifiedPlaying = s.isPlaying
            lastNotifiedCoverVersion = s.coverVersion
            lastNotifiedPrefs = s.preferences
            val now = SystemClock.elapsedRealtime()
            lastNotifWordTickElapsedMs = now
            lastNotifProgressTickElapsedMs = now
            lastWidgetVinylTickElapsedMs = now
            scheduleOrCancelAutoClose(s)
            onSurfaceSync?.invoke(s)
        } else if (s.isPlaying) {
            val now = SystemClock.elapsedRealtime()
            if (s.preferences.liveNotificationEnabled) {
                val wordTickReady = s.preferences.wordByWordEnabled &&
                    s.currentLine?.syllables?.isNotEmpty() == true &&
                    now - lastNotifWordTickElapsedMs >= 280L
                val progressTickReady = s.preferences.showProgressInNotification &&
                    now - lastNotifProgressTickElapsedMs >= 1_000L
                if (wordTickReady || progressTickReady) {
                    if (wordTickReady) lastNotifWordTickElapsedMs = now
                    if (progressTickReady) lastNotifProgressTickElapsedMs = now
                    onNotificationTickSync?.invoke(s)
                }
            }
            if (now - lastWidgetVinylTickElapsedMs >= 500L) {
                lastWidgetVinylTickElapsedMs = now
                widgetVinylAngleDeg = (widgetVinylAngleDeg + 15f) % 360f
                onWidgetVinylTick?.invoke(s, widgetVinylAngleDeg)
            }
        }
    }

    companion object {
        /**
         * Returns the true end timestamp of a lyric line, respecting both explicit line endMs
         * and the final syllable's endMs so word-timed lines never cut off before the last word finishes.
         */
        fun effectiveLineEndMs(line: LyricLine): Long {
            val lastSylEnd = line.syllables.lastOrNull()?.endMs ?: 0L
            return maxOf(line.endMs, lastSylEnd)
        }

        /**
         * Strictly resolves the active lyric line index without ever jumping early to the next line:
         * - While the currently active line (including word-timed or instrumental ♪ lines) has not yet
         *   reached its [effectiveLineEndMs], hold [currentIndex] even if the next line's startMs overlaps.
         * - Otherwise binary-search for the latest started line, while also honoring any immediately
         *   preceding line whose vocal duration has not yet finished.
         */
        fun resolveLineIndex(
            lines: List<LyricLine>,
            effectivePositionMs: Long,
            currentIndex: Int = -1
        ): Int {
            if (lines.isEmpty()) return -1

            // 1. Hold current active line until its true effectiveEndMs completes (never jump early!)
            if (currentIndex in lines.indices) {
                val cur = lines[currentIndex]
                val curEnd = effectiveLineEndMs(cur)
                if (curEnd > cur.startMs && effectivePositionMs >= cur.startMs && effectivePositionMs < curEnd) {
                    return currentIndex
                }
            }

            // 2. Binary search for the latest line with startMs <= effectivePositionMs
            var low = 0
            var high = lines.lastIndex
            var result = -1
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lines[mid].startMs <= effectivePositionMs) {
                    result = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            if (result <= 0) return result

            // 3. If an earlier overlapping line hasn't finished yet (and we haven't already left it),
            // stay on the earlier line until its effectiveEndMs passes.
            var candidate = result
            val lowerBound = (result - 3).coerceAtLeast(0)
            for (i in (result - 1) downTo lowerBound) {
                val prev = lines[i]
                val prevEnd = effectiveLineEndMs(prev)
                if (effectivePositionMs >= prev.startMs && effectivePositionMs < prevEnd) {
                    candidate = i
                } else if (effectivePositionMs >= prevEnd) {
                    break
                }
            }
            return candidate
        }
    }
}
