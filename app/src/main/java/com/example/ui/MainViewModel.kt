package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LyricFlowApp
import com.example.data.local.CachedLyricEntity
import com.example.data.model.ChineseConversionMode
import com.example.data.model.LyricSelectionStrategy
import com.example.data.model.LyricSourceConfig
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.MatchQualityLevel
import com.example.data.model.NotificationStyleMode
import com.example.data.model.PipAspectMode
import com.example.data.model.PipSecondLineMode
import com.example.data.model.PipStyleMode
import com.example.data.model.PlaybackSourceMode
import com.example.data.model.SourceFetchLog
import com.example.data.model.StageLineSpacing
import com.example.data.model.StageTextAlignMode
import com.example.data.model.SyncSource
import com.example.data.model.TranslationDisplayMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.UnavailableLyricAction
import com.example.data.model.WidgetAccentColor
import com.example.data.model.WidgetLayoutPreset
import com.example.data.model.WidgetTextAlign
import com.example.data.model.WidgetThemeStyle
import com.example.data.remote.AppleMusicLyricsProvider
import com.example.data.remote.MatchedSourceCandidate
import com.example.data.remote.OnlineLyricCandidate
import com.example.data.remote.SpotifyWebApiManager
import com.example.engine.AudioBeatPulseDetector
import com.example.engine.LyricsEngine
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsNotificationManager
import com.example.service.LiveLyricsService
import com.example.service.LyricsNotificationListenerService
import com.example.widget.LyricsAppWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Loading : SearchUiState
    data class Results(val query: String, val items: List<OnlineLyricCandidate>) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

data class SystemSurfaceStatus(
    val activeWidgetCount: Int = 0,
    val notificationPermissionGranted: Boolean = false,
    val promotedNotificationsAllowed: Boolean = false,
    val liveNotificationRunning: Boolean = false,
    val mediaListenerEnabled: Boolean = false,
    val audioRecordPermissionGranted: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: LyricFlowApp = application as LyricFlowApp
    val engine: LyricsEngine = app.lyricsEngine
    val beatDetector: AudioBeatPulseDetector = app.audioBeatPulseDetector

    val playbackState: StateFlow<LyricsPlaybackState> = engine.state
    val beatEnergy: StateFlow<Float> = beatDetector.beatEnergy
    val beatValue: StateFlow<Float> = beatDetector.beatValue
    val bassEnergy: StateFlow<Float> = beatDetector.bassEnergy
    val hasLiveMicSignal: StateFlow<Boolean> = beatDetector.hasLiveSignal
    val isAudioPulseListening: StateFlow<Boolean> = beatDetector.isListening
    val captureStatusText: StateFlow<String> = beatDetector.captureStatusText
    val outputDeviceLabel: StateFlow<String> = beatDetector.outputDeviceLabel
    val activeRhythmSourceLabel: StateFlow<String> = beatDetector.activeSourceLabel
    val fetchLogs: StateFlow<List<SourceFetchLog>> = engine.fetchLogs
    val matchedSourceCandidates: StateFlow<List<MatchedSourceCandidate>> = engine.matchedSourceCandidates
    val isProbingAllSources: StateFlow<Boolean> = engine.isProbingAllSources

    val libraryTracks: StateFlow<List<CachedLyricEntity>> = engine.repository.cachedLyrics
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _selectedProvider = MutableStateFlow(LyricsProviderFilter.ALL)
    val selectedProvider: StateFlow<LyricsProviderFilter> = _selectedProvider.asStateFlow()

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _downloadingCandidateId = MutableStateFlow<String?>(null)
    val downloadingCandidateId: StateFlow<String?> = _downloadingCandidateId.asStateFlow()

    private val _surfaceStatus = MutableStateFlow(SystemSurfaceStatus())
    val surfaceStatus: StateFlow<SystemSurfaceStatus> = _surfaceStatus.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        refreshSystemSurfaceStatus()
        engine.registerNoticeCallback { msg -> showMessage(msg) }
        viewModelScope.launch {
            LiveLyricsService.runningFlow.collect { running ->
                _surfaceStatus.value = _surfaceStatus.value.copy(liveNotificationRunning = running)
            }
        }
    }

    override fun onCleared() {
        engine.registerNoticeCallback(null)
        super.onCleared()
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshSystemSurfaceStatus() {
        val ctx = getApplication<Application>()
        val listenerEnabled = LyricsNotificationListenerService.isEnabled(ctx)
        engine.updateSystemMediaConnection(listenerEnabled)
        _surfaceStatus.value = SystemSurfaceStatus(
            activeWidgetCount = LyricsAppWidgetProvider.getActiveWidgetCount(ctx),
            notificationPermissionGranted = LiveLyricsNotificationManager.hasNotificationPermission(ctx),
            promotedNotificationsAllowed = LiveLyricsNotificationManager.canPostPromotedNotifications(ctx),
            liveNotificationRunning = LiveLyricsService.isRunning,
            mediaListenerEnabled = listenerEnabled,
            audioRecordPermissionGranted = beatDetector.hasRecordPermission()
        )
    }

    fun syncAudioPulseLifecycle(isVisibleOrPip: Boolean) {
        val prefs = playbackState.value.preferences
        if (isVisibleOrPip && prefs.audioPulseEnabled) {
            beatDetector.startForMode(prefs.rhythmSourceMode)
        } else {
            beatDetector.stop()
        }
    }

    fun setAudioPulseActive(enabled: Boolean) {
        engine.setAudioPulseEnabled(enabled)
        if (enabled) {
            val mode = playbackState.value.preferences.rhythmSourceMode
            beatDetector.startForMode(mode)
            showMessage("已開啟背景律動（模式：${mode.label}）")
        } else {
            beatDetector.stop()
            showMessage("已關閉背景律動")
        }
        refreshSystemSurfaceStatus()
    }

    fun enableVisualizerRhythm() {
        engine.setAudioPulseEnabled(true)
        engine.setRhythmSourceMode(com.example.data.model.RhythmSourceMode.VISUALIZER)
        beatDetector.startForMode(com.example.data.model.RhythmSourceMode.VISUALIZER)
        refreshSystemSurfaceStatus()
    }

    fun stopVisualizerRhythm() {
        engine.setRhythmSourceMode(com.example.data.model.RhythmSourceMode.LYRIC_TIMING)
        beatDetector.startForMode(com.example.data.model.RhythmSourceMode.LYRIC_TIMING)
        showMessage("已停止 Visualizer 輸出混音，改回逐字時間推估")
        refreshSystemSurfaceStatus()
    }

    fun setAudioPulseIntensity(intensity: Float) = engine.setAudioPulseIntensity(intensity)
    fun setFlowStrength(strength: Float) = engine.setFlowStrength(strength)
    fun setStageAnchorFraction(fraction: Float) = engine.setStageAnchorFraction(fraction)
    fun setTranslationDisplayMode(mode: TranslationDisplayMode) = engine.setTranslationDisplayMode(mode)
    fun forceRefetchCurrentTrack() {
        engine.forceRefetchCurrentTrack()
        showMessage("正在重新抓取目前歌曲歌詞…")
    }
    fun probeAllSourcesForCurrentTrack() {
        engine.probeAllSourcesForCurrentTrack()
    }
    fun selectMatchedSourceCandidate(candidate: MatchedSourceCandidate) {
        engine.selectMatchedSourceCandidate(candidate) { msg ->
            showMessage(msg)
        }
    }
    fun refreshCurrentPlaybackAndLyrics() {
        engine.refreshCurrentPlaybackAndLyrics()
        showMessage("正在重新同步播放資訊並重抓逐字歌詞…")
    }
    fun clearLyricsCache() {
        engine.clearLyricsCache {
            showMessage("已清除所有歌詞快取")
        }
    }
    fun clearAutoCacheOnly() {
        engine.clearAutoCacheOnly { removed ->
            showMessage("已清除 $removed 筆自動快取（保留手動匯入／編輯／選定）")
        }
    }

    fun selectProviderFilter(filter: LyricsProviderFilter, currentQuery: String) {
        _selectedProvider.value = filter
        if (currentQuery.isNotBlank()) {
            searchOnlineLyrics(currentQuery)
        }
    }

    fun playCachedTrack(entity: CachedLyricEntity) {
        val doc = engine.repository.entityToDocument(entity)
        engine.loadDocument(doc, autoPlay = true, source = SyncSource.BUILT_IN, initialPositionMs = 0L)
        showMessage("已載入「${doc.title}」並同步至多端顯示")
    }

    fun deleteTrack(id: Long) {
        viewModelScope.launch {
            engine.repository.deleteTrack(id)
            engine.onTracksDeleted(listOf(id))
            showMessage("已從本機曲庫移除")
        }
    }

    fun deleteTracks(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            engine.repository.deleteTracks(ids)
            engine.onTracksDeleted(ids)
            showMessage("已批量刪除 ${ids.size} 首快取歌詞")
        }
    }

    fun searchOnlineLyrics(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchState.value = SearchUiState.Idle
            return
        }
        val filter = _selectedProvider.value
        val prefs = playbackState.value.preferences
        viewModelScope.launch {
            _searchState.value = SearchUiState.Loading
            val result = withContext(Dispatchers.IO) {
                engine.repository.searchOnline(
                    query = trimmed,
                    filter = filter,
                    appleMusicToken = prefs.appleMusicToken,
                    musixmatchToken = prefs.musixmatchToken,
                    sourceConfigs = prefs.sourceConfigs
                )
            }
            _searchState.value = result.fold(
                onSuccess = { list -> SearchUiState.Results(trimmed, list) },
                onFailure = { err ->
                    SearchUiState.Error("搜尋歌詞失敗：${err.localizedMessage ?: "請檢查網路連線"}")
                }
            )
        }
    }

    fun clearSearch() {
        _searchState.value = SearchUiState.Idle
    }

    fun downloadAndPlayCandidate(candidate: OnlineLyricCandidate, onSuccess: () -> Unit) {
        if (_downloadingCandidateId.value != null) return
        val prefs = playbackState.value.preferences
        if (candidate.provider == LyricsProviderFilter.APPLE_MUSIC && prefs.appleMusicToken.isBlank()) {
            showMessage("請先點上方「來源與策略」輸入 Apple Music Media User Token")
            return
        }
        val allowWord = prefs.preferWordByWordLyrics && prefs.configFor(candidate.provider).wordByWordEnabled
        viewModelScope.launch {
            _downloadingCandidateId.value = candidate.uid
            val pair = withContext(Dispatchers.IO) {
                engine.repository.saveOnlineCandidate(
                    candidate = candidate,
                    appleMusicToken = prefs.appleMusicToken,
                    musixmatchToken = prefs.musixmatchToken,
                    allowWordByWord = allowWord
                )
            }
            _downloadingCandidateId.value = null
            if (pair != null) {
                val (doc, coverUrl) = pair
                engine.loadDocument(
                    document = doc,
                    autoPlay = true,
                    source = SyncSource.BUILT_IN,
                    initialPositionMs = 0L,
                    coverUri = coverUrl
                )
                showMessage("已從 ${candidate.provider.label} 載入「${doc.title}」(${doc.formatLabel})")
                onSuccess()
            } else {
                val hint = if (candidate.provider == LyricsProviderFilter.APPLE_MUSIC) {
                    "無法從 Apple Music 取得此曲歌詞，請確認 Media User Token 是否有效或改選其他來源"
                } else {
                    "此來源暫無該曲目歌詞，請改選其他來源結果"
                }
                showMessage(hint)
            }
        }
    }

    fun importLrcFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("無法讀取檔案")
                    val fallbackName = uri.lastPathSegment
                        ?.substringAfterLast('/')
                        ?.substringBeforeLast('.')
                        ?.ifBlank { "匯入歌詞" }
                        ?: "匯入歌詞"
                    fallbackName to text
                }
            }
            readResult.fold(
                onSuccess = { (name, content) ->
                    val doc = withContext(Dispatchers.IO) {
                        engine.repository.saveCustomLrc(
                            title = name,
                            artist = "本機歌詞檔案",
                            rawLrc = content,
                            source = "檔案匯入"
                        )
                    }
                    engine.loadDocument(doc, autoPlay = true, source = SyncSource.BUILT_IN, initialPositionMs = 0L)
                    showMessage("成功匯入「${doc.title}」(${doc.formatLabel}，共 ${doc.lines.size} 句)")
                },
                onFailure = {
                    showMessage("匯入失敗，請確認檔案格式為 UTF-8 的 .lrc / .yrc / .ttml")
                }
            )
        }
    }

    fun saveCustomLrc(id: Long = 0L, title: String, artist: String, rawLrc: String) {
        if (rawLrc.isBlank()) {
            showMessage("請輸入歌詞內容")
            return
        }
        viewModelScope.launch {
            val doc = withContext(Dispatchers.IO) {
                engine.repository.saveCustomLrc(
                    id = id,
                    title = title,
                    artist = artist,
                    rawLrc = rawLrc,
                    source = "自訂編輯"
                )
            }
            engine.loadDocument(doc, autoPlay = true, source = SyncSource.BUILT_IN, initialPositionMs = 0L)
            showMessage("已儲存並套用「${doc.title}」")
        }
    }

    fun setLiveNotificationActive(enabled: Boolean) {
        val ctx = getApplication<Application>()
        engine.setLiveNotificationEnabled(enabled)
        if (enabled) {
            if (LiveLyricsNotificationManager.hasNotificationPermission(ctx)) {
                val updatedState = playbackState.value.copy(
                    preferences = playbackState.value.preferences.copy(liveNotificationEnabled = true)
                )
                LiveLyricsService.start(ctx, fallbackState = updatedState)
                showMessage("即時通知歌詞已啟動，下拉通知欄即可查看")
            }
        } else {
            LiveLyricsService.stop(ctx)
            showMessage("已關閉即時通知歌詞")
        }
        refreshSystemSurfaceStatus()
    }

    fun saveProviderTokens(appleMusicToken: String, musixmatchToken: String) {
        engine.setAppleMusicToken(appleMusicToken)
        engine.setMusixmatchToken(musixmatchToken)
        showMessage(
            if (appleMusicToken.isNotBlank()) {
                "已儲存歌詞來源憑證，現在可從 Apple Music 與 Musixmatch 搜尋逐字歌詞"
            } else {
                "已更新歌詞來源憑證設定"
            }
        )
    }

    fun verifyAppleMusicToken(token: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                AppleMusicLyricsProvider.verifyMediaUserToken(token)
            }
            res.fold(
                onSuccess = { region -> onResult(true, "驗證成功！已連線至 Apple Music ($region)") },
                onFailure = { err -> onResult(false, err.localizedMessage ?: "驗證失敗，請檢查 Token") }
            )
        }
    }

    fun togglePlayPause() = engine.togglePlayPause()
    fun previousTrack() = engine.previousTrack()
    fun nextTrack() = engine.nextTrack()
    fun jumpToLine(index: Int) = engine.jumpToLine(index)
    fun seekTo(ms: Long) = engine.seekTo(ms)
    fun adjustOffset(deltaMs: Long) = engine.adjustOffset(deltaMs)
    fun setChineseMode(mode: ChineseConversionMode) = engine.setChineseMode(mode)
    fun cycleChineseMode() = engine.cycleChineseMode()
    fun setShowTranslation(show: Boolean) = engine.setShowTranslation(show)
    fun setShowProgressInNotification(show: Boolean) = engine.setShowProgressInNotification(show)
    fun setWordByWordEnabled(enabled: Boolean) = engine.setWordByWordEnabled(enabled)
    fun setPreferWordByWordLyrics(enabled: Boolean) = engine.setPreferWordByWordLyrics(enabled)
    fun setSourceConfigs(configs: List<LyricSourceConfig>) = engine.setSourceConfigs(configs)
    fun setSelectionStrategy(strategy: LyricSelectionStrategy) = engine.setSelectionStrategy(strategy)
    fun setMinMatchLevel(level: MatchQualityLevel) = engine.setMinMatchLevel(level)
    fun setPreferredMatchLevel(level: MatchQualityLevel) = engine.setPreferredMatchLevel(level)
    fun setUnavailableAction(action: UnavailableLyricAction) = engine.setUnavailableAction(action)
    fun setStageFontSize(sizeSp: Float) = engine.setStageFontSize(sizeSp)
    fun setStageTextAlign(align: StageTextAlignMode) = engine.setStageTextAlign(align)
    fun setStageAccentColor(color: WidgetAccentColor) = engine.setStageAccentColor(color)
    fun setStageLineSpacing(spacing: StageLineSpacing) = engine.setStageLineSpacing(spacing)
    fun setStageShowPronunciation(show: Boolean) = engine.setStageShowPronunciation(show)
    fun setStageShowBackgroundVocals(show: Boolean) = engine.setStageShowBackgroundVocals(show)
    fun setStageShowActiveCard(show: Boolean) = engine.setStageShowActiveCard(show)
    fun setStageBgDimOpacity(dim: Float) = engine.setStageBgDimOpacity(dim)
    fun setStageBackgroundStyle(style: com.example.data.model.StageBackgroundStyle) = engine.setStageBackgroundStyle(style)
    fun setPipBackgroundStyle(style: com.example.data.model.StageBackgroundStyle) = engine.setPipBackgroundStyle(style)
    fun setLiquidGlassStrength(strength: Float) = engine.setLiquidGlassStrength(strength)
    fun setHdrGlowIntensity(intensity: Float) = engine.setHdrGlowIntensity(intensity)
    fun setBluetoothLyricsEnabled(enabled: Boolean) = engine.setBluetoothLyricsEnabled(enabled)

    fun setPlaybackSourceMode(mode: PlaybackSourceMode) {
        engine.setPlaybackSourceMode(mode)
        if (mode == PlaybackSourceMode.SPOTIFY_WEB_API && playbackState.value.preferences.spotifyAccessToken.isBlank()) {
            showMessage("請輸入 Spotify Client ID 並點選「連結 Spotify 帳號」完成登入")
        }
    }

    fun setSpotifyClientId(clientId: String) = engine.setSpotifyClientId(clientId)

    fun buildSpotifyAuthUri(clientId: String): Uri? {
        val trimmed = clientId.trim()
        engine.setSpotifyClientId(trimmed)
        return SpotifyWebApiManager.buildAuthorizationUri(getApplication(), trimmed)
            .onFailure { err -> showMessage(err.localizedMessage ?: "無法產生 Spotify 授權網址") }
            .getOrNull()
    }

    fun handleSpotifyRedirect(callbackUri: Uri) {
        val fallbackClientId = playbackState.value.preferences.spotifyClientId
        viewModelScope.launch {
            showMessage("正在驗證 Spotify 授權…")
            val result = withContext(Dispatchers.IO) {
                SpotifyWebApiManager.exchangeAuthorizationCodeBlocking(
                    context = getApplication(),
                    callbackUri = callbackUri,
                    fallbackClientId = fallbackClientId
                )
            }
            result.fold(
                onSuccess = { tok ->
                    engine.saveSpotifyAuth(
                        accessToken = tok.accessToken,
                        refreshToken = tok.refreshToken,
                        expiresAtMs = tok.expiresAtMs,
                        userDisplayName = tok.userDisplayName
                    )
                    val label = if (tok.userDisplayName.isNotBlank()) tok.userDisplayName else "Spotify 帳號"
                    showMessage("已成功連結 $label，已切換至 Spotify Web API 模式")
                },
                onFailure = { err ->
                    showMessage(err.localizedMessage ?: "Spotify 授權失敗，請重試")
                }
            )
        }
    }

    fun disconnectSpotify() {
        engine.disconnectSpotify()
        showMessage("已中斷 Spotify Web API 連結並切回 Media Session")
    }

    fun setWidgetTheme(style: WidgetThemeStyle) = engine.setWidgetTheme(style)
    fun setWidgetBgOpacity(opacity: Float) = engine.setWidgetBgOpacity(opacity)
    fun setWidgetCornerRadius(radiusDp: Float) = engine.setWidgetCornerRadius(radiusDp)
    fun setWidgetFontSize(sizeSp: Float) = engine.setWidgetFontSize(sizeSp)
    fun setWidgetTextAlign(align: WidgetTextAlign) = engine.setWidgetTextAlign(align)
    fun setWidgetAccentColor(color: WidgetAccentColor) = engine.setWidgetAccentColor(color)
    fun setWidgetShowHeader(show: Boolean) = engine.setWidgetShowHeader(show)
    fun setWidgetShowControls(show: Boolean) = engine.setWidgetShowControls(show)
    fun setWidgetShowContextLines(show: Boolean) = engine.setWidgetShowContextLines(show)
    fun setWidgetLayoutPreset(preset: WidgetLayoutPreset) = engine.setWidgetLayoutPreset(preset)
    fun setWidgetShowSecondLine(show: Boolean) = engine.setWidgetShowSecondLine(show)
    fun setWidgetShowTranslation(show: Boolean) = engine.setWidgetShowTranslation(show)
    fun setNotificationStyleMode(mode: NotificationStyleMode) = engine.setNotificationStyleMode(mode)
    fun setAutoTranslateEnabled(enabled: Boolean) = engine.setAutoTranslateEnabled(enabled)
    fun setTranslationTargetLang(lang: TranslationLanguage) = engine.setTranslationTargetLang(lang)
    fun setPipAspectMode(mode: PipAspectMode) = engine.setPipAspectMode(mode)
    fun setPipStyleMode(mode: PipStyleMode) = engine.setPipStyleMode(mode)
    fun setPipSecondLineMode(mode: PipSecondLineMode) = engine.setPipSecondLineMode(mode)
    fun setPipCornerRadiusDp(radiusDp: Float) = engine.setPipCornerRadiusDp(radiusDp)
    fun setAutoEnterPip(enabled: Boolean) = engine.setAutoEnterPip(enabled)
    fun setPipFontSize(sizeSp: Float) = engine.setPipFontSize(sizeSp)
    fun setPipTextAlign(align: WidgetTextAlign) = engine.setPipTextAlign(align)
    fun setPipAccentColor(color: WidgetAccentColor) = engine.setPipAccentColor(color)
    fun setPipShowTranslation(show: Boolean) = engine.setPipShowTranslation(show)
    fun setPipShowBackground(show: Boolean) = engine.setPipShowBackground(show)
    fun setPipBgDimOpacity(dim: Float) = engine.setPipBgDimOpacity(dim)
    fun setPipWordByWord(enabled: Boolean) = engine.setPipWordByWord(enabled)
    fun setPipShowTitle(show: Boolean) = engine.setPipShowTitle(show)
    fun setPipShowCover(show: Boolean) = engine.setPipShowCover(show)
    fun setPipCoverSizeDp(sizeDp: Float) = engine.setPipCoverSizeDp(sizeDp)
    fun setRhythmSourceMode(mode: com.example.data.model.RhythmSourceMode) {
        engine.setRhythmSourceMode(mode)
        if (playbackState.value.preferences.audioPulseEnabled) {
            beatDetector.startForMode(mode)
        }
    }
    fun adjustGlobalLyricDelayMs(deltaMs: Long) = engine.adjustGlobalLyricDelayMs(deltaMs)
    fun setFuzzyMatchEnabled(enabled: Boolean) = engine.setFuzzyMatchEnabled(enabled)
    fun setLiveActivityAutoStart(enabled: Boolean) = engine.setLiveActivityAutoStart(enabled)
    fun setDefaultFullscreenStage(enabled: Boolean) = engine.setDefaultFullscreenStage(enabled)
    fun setIslandWidthMode(mode: com.example.data.model.IslandWidthMode) = engine.setIslandWidthMode(mode)
    fun setIslandFontSizeMode(mode: com.example.data.model.IslandFontSizeMode) = engine.setIslandFontSizeMode(mode)
    fun setIslandUseCoverColor(enabled: Boolean) = engine.setIslandUseCoverColor(enabled)
    fun setIslandShowTranslation(enabled: Boolean) = engine.setIslandShowTranslation(enabled)
    fun setShowRefreshButtonOnStage(enabled: Boolean) = engine.setShowRefreshButtonOnStage(enabled)
    fun setAutoCloseMode(mode: com.example.data.model.AutoCloseDurationMode) = engine.setAutoCloseMode(mode)
    fun setStageFontPreset(preset: com.example.data.model.LyricFontPreset) = engine.setStageFontPreset(preset)
    fun setStageFontWeightValue(weight: Int) = engine.setStageFontWeightValue(weight)
    fun setStageLetterSpacingEm(spacingEm: Float) = engine.setStageLetterSpacingEm(spacingEm)
    fun setStageLineHeightMultiplier(multiplier: Float) = engine.setStageLineHeightMultiplier(multiplier)

    fun importCustomFont(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                com.example.ui.theme.LyricFontResolver.importCustomFontFromUri(context, uri)
            }
            result.fold(
                onSuccess = { (path, name) ->
                    engine.setStageCustomFont(path, name)
                    showMessage("已套用自訂歌詞字體：$name")
                },
                onFailure = { err ->
                    engine.setStageFontPreset(com.example.data.model.LyricFontPreset.DEFAULT)
                    showMessage(err.localizedMessage ?: "字體匯入失敗，已退回系統預設字體")
                }
            )
        }
    }

    fun clearCustomFont() {
        engine.setStageCustomFont("", "")
        showMessage("已切回系統預設字體")
    }

    fun translateCurrentLyrics(targetLang: TranslationLanguage) {
        engine.translateCurrentLyrics(targetLang) { _, message ->
            showMessage(message)
        }
    }

    fun clearCurrentTranslation() {
        engine.clearCurrentTranslation {
            showMessage("已移除目前歌曲的翻譯")
        }
    }

    fun syncWidgetNow() {
        engine.forceSurfaceSync()
        refreshSystemSurfaceStatus()
        showMessage("已立即重新整理桌面小工具與即時通知")
    }
}
