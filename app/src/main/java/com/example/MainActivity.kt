package com.example

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PipStyleMode
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsControlReceiver
import com.example.service.LiveLyricsNotificationManager
import com.example.ui.MainViewModel
import com.example.ui.components.AppleMusicIosClassicBackground
import com.example.ui.components.NowPlayingMiniBar
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibrarySearchScreen
import com.example.ui.screens.LiveActivityDetailScreen
import com.example.ui.screens.LyricsStageScreen
import com.example.ui.screens.PipDetailScreen
import com.example.ui.screens.PipLyricsScreen
import com.example.ui.screens.WidgetDetailScreen
import com.example.ui.theme.LyricFlowTheme
import com.example.widget.LyricsAppWidgetProvider
import com.example.widget.WidgetSizeTemplate

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val inPipModeState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        inPipModeState.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPictureInPictureMode
        } else {
            false
        }

        setContent {
            LyricFlowTheme(darkTheme = true) {
                val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
                val beatEnergy by viewModel.beatEnergy.collectAsStateWithLifecycle()
                val beatValue by viewModel.beatValue.collectAsStateWithLifecycle()
                val bassEnergy by viewModel.bassEnergy.collectAsStateWithLifecycle()
                val hasLiveMicSignal by viewModel.hasLiveMicSignal.collectAsStateWithLifecycle()
                val isAudioPulseListening by viewModel.isAudioPulseListening.collectAsStateWithLifecycle()
                val captureStatusText by viewModel.captureStatusText.collectAsStateWithLifecycle()
                val outputDeviceLabel by viewModel.outputDeviceLabel.collectAsStateWithLifecycle()
                val activeRhythmSourceLabel by viewModel.activeRhythmSourceLabel.collectAsStateWithLifecycle()
                val fetchLogs by viewModel.fetchLogs.collectAsStateWithLifecycle()
                val matchedSourceCandidates by viewModel.matchedSourceCandidates.collectAsStateWithLifecycle()
                val isProbingAllSources by viewModel.isProbingAllSources.collectAsStateWithLifecycle()
                val libraryTracks by viewModel.libraryTracks.collectAsStateWithLifecycle()
                val selectedProvider by viewModel.selectedProvider.collectAsStateWithLifecycle()
                val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                val downloadingId by viewModel.downloadingCandidateId.collectAsStateWithLifecycle()
                val surfaceStatus by viewModel.surfaceStatus.collectAsStateWithLifecycle()
                val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
                val isInPip by inPipModeState

                LaunchedEffect(
                    playbackState.isPlaying,
                    playbackState.preferences.pipAspectMode,
                    playbackState.preferences.pipStyleMode,
                    playbackState.preferences.pipShowTitle,
                    playbackState.preferences.pipShowCover,
                    playbackState.preferences.autoEnterPip
                ) {
                    updatePipParams(playbackState)
                }

                LaunchedEffect(
                    playbackState.preferences.audioPulseEnabled,
                    playbackState.preferences.rhythmSourceMode
                ) {
                    viewModel.syncAudioPulseLifecycle(isVisibleOrPip = true)
                }

                if (isInPip) {
                    PipLyricsScreen(
                        state = playbackState,
                        beatEnergy = beatEnergy
                    )
                } else {
                    MainAppShell(
                        viewModel = viewModel,
                        playbackState = playbackState,
                        beatEnergy = beatEnergy,
                        beatValue = beatValue,
                        bassEnergy = bassEnergy,
                        hasLiveMicSignal = hasLiveMicSignal,
                        isAudioPulseListening = isAudioPulseListening,
                        captureStatusText = captureStatusText,
                        outputDeviceLabel = outputDeviceLabel,
                        activeRhythmSourceLabel = activeRhythmSourceLabel,
                        fetchLogs = fetchLogs,
                        matchedSourceCandidates = matchedSourceCandidates,
                        isProbingAllSources = isProbingAllSources,
                        libraryTracks = libraryTracks,
                        selectedProvider = selectedProvider,
                        searchState = searchState,
                        downloadingCandidateId = downloadingId,
                        surfaceStatus = surfaceStatus,
                        snackbarMessage = snackbarMessage,
                        onLaunchPip = { enterLyricsPipMode(playbackState) },
                        onPinWidget = { template -> handlePinWidget(template) },
                        onOpenListenerSettings = { openNotificationListenerSettings() },
                        onOpenPromotionSettings = { openPromotionSettings() },
                        onLaunchSpotifyAuth = { clientId -> launchSpotifyOAuth(clientId) }
                    )
                }
            }
        }

        handleLaunchIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.syncAudioPulseLifecycle(isVisibleOrPip = true)
    }

    override fun onResume() {
        super.onResume()
        if (!viewModel.playbackState.value.systemMediaConnected) {
            com.example.service.LyricsNotificationListenerService.requestRebindIfEnabled(this)
        }
        viewModel.refreshSystemSurfaceStatus()
        viewModel.syncAudioPulseLifecycle(isVisibleOrPip = true)
    }

    override fun onStop() {
        super.onStop()
        viewModel.syncAudioPulseLifecycle(isVisibleOrPip = false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipModeState.value = isInPictureInPictureMode
        viewModel.syncAudioPulseLifecycle(isVisibleOrPip = true)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = viewModel.playbackState.value
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            state.preferences.autoEnterPip &&
            state.isPlaying
        ) {
            enterLyricsPipMode(state)
        }
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val data = intent?.data
        if (data != null && data.scheme == "lyricflow" && data.host == "spotify-callback") {
            intent.data = null
            viewModel.handleSpotifyRedirect(data)
            return
        }
        if (intent?.getBooleanExtra(EXTRA_ENTER_PIP, false) == true) {
            intent.removeExtra(EXTRA_ENTER_PIP)
            window.decorView.post {
                enterLyricsPipMode(viewModel.playbackState.value)
            }
        }
    }

    private fun launchSpotifyOAuth(clientId: String) {
        val authUri = viewModel.buildSpotifyAuthUri(clientId) ?: return
        runCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, authUri)
            startActivity(browserIntent)
        }.onFailure {
            viewModel.showMessage("無法開啟瀏覽器進行 Spotify 授權，請確認裝置已安裝瀏覽器")
        }
    }

    private fun handlePinWidget(template: WidgetSizeTemplate = WidgetSizeTemplate.VINYL_WIDGET) {
        val pinned = LyricsAppWidgetProvider.requestPinWidget(this, template)
        if (pinned) {
            viewModel.showMessage(getString(R.string.widget_pin_success))
        } else {
            viewModel.showMessage(getString(R.string.widget_pin_unsupported))
        }
        viewModel.refreshSystemSurfaceStatus()
    }

    private fun openNotificationListenerSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }.onFailure {
            viewModel.showMessage("無法直接開啟通知存取設定，請至系統設定中搜尋「通知存取權」")
        }
    }

    private fun openPromotionSettings() {
        runCatching {
            startActivity(LiveLyricsNotificationManager.createPromotionSettingsIntent(this))
        }.onFailure {
            viewModel.showMessage("無法開啟 Live Updates 設定，請至系統設定 → 應用程式 → 詞韻 → 通知")
        }
    }

    private fun enterLyricsPipMode(state: LyricsPlaybackState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            viewModel.showMessage(getString(R.string.pip_unsupported))
            return
        }
        val params = buildPipParams(state) ?: return
        runCatching {
            enterPictureInPictureMode(params)
        }.onFailure {
            viewModel.showMessage("無法進入子母畫面，請確認系統未停用本應用程式的子母畫面權限")
        }
    }

    private fun updatePipParams(state: LyricsPlaybackState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) return
        buildPipParams(state)?.let { params ->
            runCatching { setPictureInPictureParams(params) }
        }
    }

    private fun buildPipParams(state: LyricsPlaybackState): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null

        val styleMode = state.preferences.pipStyleMode
        val ratio = Rational(styleMode.ratioWidth, styleMode.ratioHeight)

        val prevAction = RemoteAction(
            Icon.createWithResource(this, R.drawable.ic_prev_line),
            getString(R.string.notif_action_prev),
            getString(R.string.cd_prev_track),
            controlBroadcast(401, LiveLyricsControlReceiver.ACTION_PREV_TRACK)
        )
        val playPauseAction = RemoteAction(
            Icon.createWithResource(
                this,
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            ),
            getString(if (state.isPlaying) R.string.notif_action_pause else R.string.notif_action_play),
            getString(R.string.cd_play_pause),
            controlBroadcast(402, LiveLyricsControlReceiver.ACTION_PLAY_PAUSE)
        )
        val nextAction = RemoteAction(
            Icon.createWithResource(this, R.drawable.ic_next_line),
            getString(R.string.notif_action_next),
            getString(R.string.cd_next_track),
            controlBroadcast(403, LiveLyricsControlReceiver.ACTION_NEXT_TRACK)
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(listOf(prevAction, playPauseAction, nextAction))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder
                .setAutoEnterEnabled(state.preferences.autoEnterPip && state.isPlaying)
                .setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun controlBroadcast(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, LiveLyricsControlReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val EXTRA_ENTER_PIP = "extra_enter_pip"
    }
}

@Composable
private fun MainAppShell(
    viewModel: MainViewModel,
    playbackState: LyricsPlaybackState,
    beatEnergy: Float,
    beatValue: Float,
    bassEnergy: Float,
    hasLiveMicSignal: Boolean,
    isAudioPulseListening: Boolean,
    captureStatusText: String,
    outputDeviceLabel: String,
    activeRhythmSourceLabel: String,
    fetchLogs: List<com.example.data.model.SourceFetchLog>,
    matchedSourceCandidates: List<com.example.data.remote.MatchedSourceCandidate>,
    isProbingAllSources: Boolean,
    libraryTracks: List<com.example.data.local.CachedLyricEntity>,
    selectedProvider: com.example.data.model.LyricsProviderFilter,
    searchState: com.example.ui.SearchUiState,
    downloadingCandidateId: String?,
    surfaceStatus: com.example.ui.SystemSurfaceStatus,
    snackbarMessage: String?,
    onLaunchPip: () -> Unit,
    onPinWidget: (WidgetSizeTemplate) -> Unit,
    onOpenListenerSettings: () -> Unit,
    onOpenPromotionSettings: () -> Unit,
    onLaunchSpotifyAuth: (String) -> Unit
) {
    val context = LocalContext.current
    // subScreen: "home" | "library" (bottom 3-tab nav bar and Surfaces page removed)
    var subScreen by rememberSaveable { mutableStateOf("home") }
    var showLyricsStage by rememberSaveable { mutableStateOf(false) }
    var appliedInitialFullscreen by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var liveRenderedBeatValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(playbackState.preferences.defaultFullscreenStage) {
        if (!appliedInitialFullscreen && playbackState.preferences.defaultFullscreenStage) {
            appliedInitialFullscreen = true
            showLyricsStage = true
        }
    }

    // Back gesture/button closes Lyrics Stage first, returning to previous screen without stopping playback
    BackHandler(enabled = showLyricsStage) {
        showLyricsStage = false
    }
    BackHandler(enabled = !showLyricsStage && subScreen != "home") {
        subScreen = "home"
    }

    // Runtime notification permission launcher (Android 13+)
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setLiveNotificationActive(true)
        } else {
            viewModel.setLiveNotificationActive(false)
            viewModel.showMessage(context.getString(R.string.notif_permission_needed))
        }
    }

    // Runtime permission launcher for Visualizer(0) output-mix rhythm (NO screen-share dialog, NO mic!)
    val visualizerPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.enableVisualizerRhythm()
        } else {
            viewModel.showMessage("未授予音訊分析權限，背景律動維持節拍推估（不會使用麥克風或分享畫面）")
        }
    }

    // Zero-permission SAF LRC/TTML file picker
    val lrcFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLrcFromUri(context, uri)
            showLyricsStage = true
        }
    }

    // Zero-permission SAF custom TTF/OTF font picker
    val customFontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomFont(context, uri)
        }
    }

    val launchFontPicker: () -> Unit = {
        customFontPickerLauncher.launch(
            arrayOf(
                "font/*",
                "application/x-font-ttf",
                "application/x-font-otf",
                "application/octet-stream"
            )
        )
    }

    fun requestToggleLiveNotification(targetEnabled: Boolean) {
        if (!targetEnabled) {
            viewModel.setLiveNotificationActive(false)
            return
        }
        if (LiveLyricsNotificationManager.hasNotificationPermission(context)) {
            viewModel.setLiveNotificationActive(true)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setLiveNotificationActive(true)
        }
    }

    fun requestVisualizerRhythm() {
        if (viewModel.beatDetector.hasRecordPermission()) {
            viewModel.enableVisualizerRhythm()
        } else {
            visualizerPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun requestToggleAudioPulse(targetEnabled: Boolean) {
        viewModel.setAudioPulseActive(targetEnabled)
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val doc = playbackState.document
    var stageDragReveal by remember { mutableFloatStateOf(0f) }
    val stageProgress by animateFloatAsState(
        targetValue = if (showLyricsStage) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "stage_progress"
    )
    val isStageTransitioning = stageProgress > 0.005f && stageProgress < 0.995f
    val showBaseLayer = !showLyricsStage || stageProgress < 0.99f || stageDragReveal > 0.01f
    val showStageLayer = showLyricsStage || stageProgress > 0.005f

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val stageSlideOffsetPx = with(density) { (maxHeight * 0.24f).toPx() }

        // Base layer: Pure-black Home / Library / Feature Detail screens with persistent NowPlayingMiniBar
        if (showBaseLayer) {
            val baseAlpha = when {
                !showLyricsStage -> (1f - stageProgress * 1.45f).coerceIn(0f, 1f)
                stageDragReveal > 0.01f -> stageDragReveal.coerceIn(0f, 1f)
                else -> (1f - stageProgress * 1.45f).coerceIn(0f, 1f)
            }
            val baseScale = 1f - ((1f - baseAlpha) * 0.04f)
            Scaffold(
                containerColor = Color.Black,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.navigationBarsPadding()
                    )
                },
                bottomBar = {
                    NowPlayingMiniBar(
                        state = playbackState,
                        onOpenStage = {
                            stageDragReveal = 0f
                            showLyricsStage = true
                        },
                        onPrevTrack = viewModel::previousTrack,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNextTrack = viewModel::nextTrack,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = baseAlpha
                        scaleX = baseScale
                        scaleY = baseScale
                    }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(innerPadding)
                ) {
                    when (subScreen) {
                        "library" -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                SubScreenTopBar(
                                    title = "線上搜尋歌詞",
                                    onBack = { subScreen = "home" },
                                    testTag = "library_back_button"
                                )
                                LibrarySearchScreen(
                                    selectedProvider = selectedProvider,
                                    searchState = searchState,
                                    downloadingCandidateId = downloadingCandidateId,
                                    prefs = playbackState.preferences,
                                    fetchLogs = fetchLogs,
                                    onSelectProvider = viewModel::selectProviderFilter,
                                    onSearch = viewModel::searchOnlineLyrics,
                                    onClearSearch = viewModel::clearSearch,
                                    onSelectOnlineCandidate = { candidate ->
                                        viewModel.downloadAndPlayCandidate(candidate) {
                                            stageDragReveal = 0f
                                            showLyricsStage = true
                                        }
                                    },
                                    onPickLrcFile = {
                                        lrcFilePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "application/xml"))
                                    },
                                    onSaveCustomLrc = { id, title, artist, raw ->
                                        viewModel.saveCustomLrc(id, title, artist, raw)
                                        stageDragReveal = 0f
                                        showLyricsStage = true
                                    },
                                    onSaveProviderTokens = viewModel::saveProviderTokens,
                                    onVerifyAppleMusicToken = viewModel::verifyAppleMusicToken,
                                    onSourceConfigsChange = viewModel::setSourceConfigs,
                                    onSelectionStrategyChange = viewModel::setSelectionStrategy,
                                    onMinMatchLevelChange = viewModel::setMinMatchLevel,
                                    onPreferredMatchLevelChange = viewModel::setPreferredMatchLevel,
                                    onUnavailableActionChange = viewModel::setUnavailableAction,
                                    onPreferWordByWordChange = viewModel::setPreferWordByWordLyrics,
                                    onWordByWordDisplayChange = viewModel::setWordByWordEnabled,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        "detail_live" -> {
                            LiveActivityDetailScreen(
                                state = playbackState,
                                onBack = { subScreen = "home" },
                                onToggleLiveNotification = { enabled -> requestToggleLiveNotification(enabled) },
                                onNotificationStyleModeChange = viewModel::setNotificationStyleMode,
                                onShowTranslationChange = viewModel::setShowTranslation,
                                onIslandShowTranslationChange = viewModel::setIslandShowTranslation,
                                onShowProgressInNotifChange = viewModel::setShowProgressInNotification,
                                onLiveActivityAutoStartChange = viewModel::setLiveActivityAutoStart,
                                onAutoCloseModeChange = viewModel::setAutoCloseMode
                            )
                        }

                        "detail_widget" -> {
                            WidgetDetailScreen(
                                state = playbackState,
                                activeWidgetCount = surfaceStatus.activeWidgetCount,
                                onBack = { subScreen = "home" },
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onPrevTrack = viewModel::previousTrack,
                                onNextTrack = viewModel::nextTrack,
                                onSyncWidgetNow = viewModel::syncWidgetNow,
                                onPinWidget = onPinWidget,
                                onWidgetLayoutPresetChange = viewModel::setWidgetLayoutPreset,
                                onWidgetThemeChange = viewModel::setWidgetTheme,
                                onWidgetShowHeaderChange = viewModel::setWidgetShowHeader,
                                onWidgetShowControlsChange = viewModel::setWidgetShowControls,
                                onWidgetShowSecondLineChange = viewModel::setWidgetShowSecondLine,
                                onWidgetShowTranslationChange = viewModel::setWidgetShowTranslation,
                                onWidgetFontSizeChange = viewModel::setWidgetFontSize,
                                onWidgetTextAlignChange = viewModel::setWidgetTextAlign,
                                onWidgetBgOpacityChange = viewModel::setWidgetBgOpacity,
                                onWidgetCornerRadiusChange = viewModel::setWidgetCornerRadius,
                                onWidgetAccentColorChange = viewModel::setWidgetAccentColor
                            )
                        }

                        "detail_pip" -> {
                            PipDetailScreen(
                                state = playbackState,
                                beatEnergy = beatEnergy,
                                onBack = { subScreen = "home" },
                                onEnterPip = onLaunchPip,
                                onPipStyleModeChange = viewModel::setPipStyleMode,
                                onPipSecondLineModeChange = viewModel::setPipSecondLineMode,
                                onPipTextAlignChange = viewModel::setPipTextAlign,
                                onPipFontSizeChange = viewModel::setPipFontSize,
                                onPipCoverSizeChange = viewModel::setPipCoverSizeDp,
                                onPipBgDimOpacityChange = viewModel::setPipBgDimOpacity,
                                onPipCornerRadiusChange = viewModel::setPipCornerRadiusDp,
                                onPipAccentColorChange = viewModel::setPipAccentColor,
                                onPipWordByWordChange = viewModel::setPipWordByWord,
                                onPipShowTitleChange = viewModel::setPipShowTitle,
                                onPipShowCoverChange = viewModel::setPipShowCover,
                                onAutoEnterPipChange = viewModel::setAutoEnterPip,
                                onPipShowBackgroundChange = viewModel::setPipShowBackground,
                                onPipBackgroundStyleChange = viewModel::setPipBackgroundStyle
                            )
                        }

                        else -> {
                            HomeScreen(
                                state = playbackState,
                                beatEnergy = beatEnergy,
                                surfaceStatus = surfaceStatus,
                                isAudioPulseListening = isAudioPulseListening,
                                hasLiveMicSignal = hasLiveMicSignal,
                                captureStatusText = captureStatusText,
                                fetchLogs = fetchLogs,
                                isVisualizerActive = isAudioPulseListening,
                                onRefreshPlaybackAndLyrics = viewModel::refreshCurrentPlaybackAndLyrics,
                                onToggleLiveNotification = { enabled -> requestToggleLiveNotification(enabled) },
                                onEnterPip = onLaunchPip,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onPrevTrack = viewModel::previousTrack,
                                onNextTrack = viewModel::nextTrack,
                                onSyncWidgetNow = viewModel::syncWidgetNow,
                                onOpenListenerSettings = onOpenListenerSettings,
                                onOpenLiveActivityDetail = { subScreen = "detail_live" },
                                onOpenWidgetDetail = { subScreen = "detail_widget" },
                                onOpenPipDetail = { subScreen = "detail_pip" },
                                onOpenLibrary = { subScreen = "library" },
                                onToggleAudioPulse = {
                                    requestToggleAudioPulse(!playbackState.preferences.audioPulseEnabled)
                                },
                                onAudioPulseIntensityChange = viewModel::setAudioPulseIntensity,
                                onFlowStrengthChange = viewModel::setFlowStrength,
                                onStageAnchorChange = viewModel::setStageAnchorFraction,
                                onChineseModeChange = viewModel::setChineseMode,
                                onTranslationDisplayModeChange = viewModel::setTranslationDisplayMode,
                                onTranslationTargetLangChange = viewModel::setTranslationTargetLang,
                                onToggleShowTranslation = viewModel::setShowTranslation,
                                onPlaybackSourceModeChange = viewModel::setPlaybackSourceMode,
                                onSourceConfigsChange = viewModel::setSourceConfigs,
                                onPreferWordByWordChange = viewModel::setPreferWordByWordLyrics,
                                onWordByWordDisplayChange = viewModel::setWordByWordEnabled,
                                onStageFontSizeChange = viewModel::setStageFontSize,
                                onStageTextAlignChange = viewModel::setStageTextAlign,
                                onStageLineSpacingChange = viewModel::setStageLineSpacing,
                                onStageBgDimOpacityChange = viewModel::setStageBgDimOpacity,
                                onStageBackgroundStyleChange = viewModel::setStageBackgroundStyle,
                                onStageShowPronunciationChange = viewModel::setStageShowPronunciation,
                                onForceRefetch = viewModel::forceRefetchCurrentTrack,
                                onClearCache = viewModel::clearLyricsCache,
                                onClearAutoCacheOnly = viewModel::clearAutoCacheOnly,
                                onRequestMediaAudioCapture = { requestVisualizerRhythm() },
                                onStopMediaAudioCapture = { viewModel.stopVisualizerRhythm() },
                                onAdjustGlobalLyricDelayMs = viewModel::adjustGlobalLyricDelayMs,
                                onFuzzyMatchChange = viewModel::setFuzzyMatchEnabled,
                                onLiveActivityAutoStartChange = viewModel::setLiveActivityAutoStart,
                                onDefaultFullscreenStageChange = viewModel::setDefaultFullscreenStage,
                                onIslandWidthModeChange = viewModel::setIslandWidthMode,
                                onIslandFontSizeModeChange = viewModel::setIslandFontSizeMode,
                                onIslandUseCoverColorChange = viewModel::setIslandUseCoverColor,
                                onIslandShowTranslationChange = viewModel::setIslandShowTranslation,
                                onShowRefreshButtonOnStageChange = viewModel::setShowRefreshButtonOnStage,
                                onAutoCloseModeChange = viewModel::setAutoCloseMode,
                                onStageFontPresetChange = viewModel::setStageFontPreset,
                                onImportCustomFont = launchFontPicker,
                                onClearCustomFont = viewModel::clearCustomFont,
                                onStageFontWeightChange = viewModel::setStageFontWeightValue,
                                onStageLetterSpacingChange = viewModel::setStageLetterSpacingEm,
                                onStageLineHeightChange = viewModel::setStageLineHeightMultiplier,
                                onSpotifyClientIdChange = viewModel::setSpotifyClientId,
                                onConnectSpotify = onLaunchSpotifyAuth,
                                onDisconnectSpotify = viewModel::disconnectSpotify,
                                onCopyTextMessage = viewModel::showMessage,
                                liveBeatValue = liveRenderedBeatValue,
                                outputDeviceLabel = outputDeviceLabel,
                                activeRhythmSourceLabel = activeRhythmSourceLabel,
                                onRhythmSourceModeChange = { mode ->
                                    if (mode == com.example.data.model.RhythmSourceMode.VISUALIZER &&
                                        !viewModel.beatDetector.hasRecordPermission()
                                    ) {
                                        viewModel.setRhythmSourceMode(mode)
                                        requestVisualizerRhythm()
                                    } else {
                                        viewModel.setRhythmSourceMode(mode)
                                    }
                                },
                                libraryTracks = libraryTracks,
                                onSelectCachedTrack = { entity ->
                                    viewModel.playCachedTrack(entity)
                                    stageDragReveal = 0f
                                    showLyricsStage = true
                                },
                                onDeleteCachedTrack = viewModel::deleteTrack,
                                onDeleteCachedTracks = viewModel::deleteTracks,
                                onSaveCustomLrc = { id, title, artist, raw ->
                                    viewModel.saveCustomLrc(id, title, artist, raw)
                                    stageDragReveal = 0f
                                    showLyricsStage = true
                                },
                                onAdjustOffset = viewModel::adjustOffset
                            )
                        }
                    }
                }
            }
        }

        // Single-layer GPU-accelerated Lyrics Stage with vivid full-bleed album cover backdrop
        if (showStageLayer) {
            LyricsStageScreen(
                state = playbackState,
                beatEnergy = beatEnergy,
                isAudioPulseListening = isAudioPulseListening,
                surfaceStatus = surfaceStatus,
                hasLiveMicSignal = hasLiveMicSignal,
                captureStatusText = captureStatusText,
                outputDeviceLabel = outputDeviceLabel,
                activeRhythmSourceLabel = activeRhythmSourceLabel,
                onRhythmSourceModeChange = { mode ->
                    if (mode == com.example.data.model.RhythmSourceMode.VISUALIZER &&
                        !viewModel.beatDetector.hasRecordPermission()
                    ) {
                        viewModel.setRhythmSourceMode(mode)
                        requestVisualizerRhythm()
                    } else {
                        viewModel.setRhythmSourceMode(mode)
                    }
                },
                fetchLogs = fetchLogs,
                matchedSourceCandidates = matchedSourceCandidates,
                isProbingAllSources = isProbingAllSources,
                onProbeAllSources = viewModel::probeAllSourcesForCurrentTrack,
                onSelectMatchedSource = viewModel::selectMatchedSourceCandidate,
                libraryTracks = libraryTracks,
                onSelectCachedTrack = { entity ->
                    viewModel.playCachedTrack(entity)
                },
                onDeleteCachedTrack = viewModel::deleteTrack,
                onDeleteCachedTracks = viewModel::deleteTracks,
                onSaveCustomLrc = { id, title, artist, raw ->
                    viewModel.saveCustomLrc(id, title, artist, raw)
                },
                isVisualizerActive = isAudioPulseListening,
                onTogglePlayPause = viewModel::togglePlayPause,
                onPrevTrack = viewModel::previousTrack,
                onNextTrack = viewModel::nextTrack,
                onJumpToLine = viewModel::jumpToLine,
                onSeekTo = viewModel::seekTo,
                onAdjustOffset = viewModel::adjustOffset,
                onCycleChineseMode = viewModel::cycleChineseMode,
                onChineseModeChange = viewModel::setChineseMode,
                onTranslateLyrics = viewModel::translateCurrentLyrics,
                onClearTranslation = viewModel::clearCurrentTranslation,
                onToggleAudioPulse = {
                    requestToggleAudioPulse(!playbackState.preferences.audioPulseEnabled)
                },
                onAudioPulseIntensityChange = viewModel::setAudioPulseIntensity,
                onFlowStrengthChange = viewModel::setFlowStrength,
                onStageAnchorChange = viewModel::setStageAnchorFraction,
                onTranslationDisplayModeChange = viewModel::setTranslationDisplayMode,
                onTranslationTargetLangChange = viewModel::setTranslationTargetLang,
                onShowTranslationChange = viewModel::setShowTranslation,
                onPlaybackSourceModeChange = viewModel::setPlaybackSourceMode,
                onSourceConfigsChange = viewModel::setSourceConfigs,
                onPreferWordByWordChange = viewModel::setPreferWordByWordLyrics,
                onWordByWordDisplayChange = viewModel::setWordByWordEnabled,
                onStageFontSizeChange = viewModel::setStageFontSize,
                onStageTextAlignChange = viewModel::setStageTextAlign,
                onStageLineSpacingChange = viewModel::setStageLineSpacing,
                onStageBgDimOpacityChange = viewModel::setStageBgDimOpacity,
                onStageBackgroundStyleChange = viewModel::setStageBackgroundStyle,
                onStageShowPronunciationChange = viewModel::setStageShowPronunciation,
                onRefreshPlaybackAndLyrics = viewModel::refreshCurrentPlaybackAndLyrics,
                onForceRefetch = viewModel::forceRefetchCurrentTrack,
                onClearCache = viewModel::clearLyricsCache,
                onClearAutoCacheOnly = viewModel::clearAutoCacheOnly,
                onRequestMediaAudioCapture = { requestVisualizerRhythm() },
                onStopMediaAudioCapture = { viewModel.stopVisualizerRhythm() },
                onPinWidget = { onPinWidget(WidgetSizeTemplate.VINYL_WIDGET) },
                onToggleLiveNotification = {
                    requestToggleLiveNotification(!playbackState.preferences.liveNotificationEnabled)
                },
                onEnterPip = onLaunchPip,
                onBack = {
                    stageDragReveal = 0f
                    showLyricsStage = false
                },
                onOpenLibrary = {
                    stageDragReveal = 0f
                    showLyricsStage = false
                    subScreen = "library"
                },
                onAdjustGlobalLyricDelayMs = viewModel::adjustGlobalLyricDelayMs,
                onFuzzyMatchChange = viewModel::setFuzzyMatchEnabled,
                onLiveActivityAutoStartChange = viewModel::setLiveActivityAutoStart,
                onDefaultFullscreenStageChange = viewModel::setDefaultFullscreenStage,
                onIslandWidthModeChange = viewModel::setIslandWidthMode,
                onIslandFontSizeModeChange = viewModel::setIslandFontSizeMode,
                onIslandUseCoverColorChange = viewModel::setIslandUseCoverColor,
                onIslandShowTranslationChange = viewModel::setIslandShowTranslation,
                onShowRefreshButtonOnStageChange = viewModel::setShowRefreshButtonOnStage,
                onAutoCloseModeChange = viewModel::setAutoCloseMode,
                onStageFontPresetChange = viewModel::setStageFontPreset,
                onImportCustomFont = launchFontPicker,
                onClearCustomFont = viewModel::clearCustomFont,
                onStageFontWeightChange = viewModel::setStageFontWeightValue,
                onStageLetterSpacingChange = viewModel::setStageLetterSpacingEm,
                onStageLineHeightChange = viewModel::setStageLineHeightMultiplier,
                onSpotifyClientIdChange = viewModel::setSpotifyClientId,
                onConnectSpotify = onLaunchSpotifyAuth,
                onDisconnectSpotify = viewModel::disconnectSpotify,
                onCopyTextMessage = viewModel::showMessage,
                liveBeatValue = liveRenderedBeatValue,
                onDragProgressChanged = { stageDragReveal = it },
                backdrop = {
                    AppleMusicIosClassicBackground(
                        coverBitmap = playbackState.coverArtBitmap,
                        coverVersion = playbackState.coverVersion,
                        isPlaying = playbackState.isPlaying,
                        isCompactPip = false,
                        beatEnergy = beatEnergy,
                        beatValue = beatValue,
                        bassEnergy = bassEnergy,
                        pulseEnabled = playbackState.preferences.audioPulseEnabled,
                        pulseIntensity = playbackState.preferences.audioPulseIntensity,
                        flowStrength = playbackState.preferences.flowStrength,
                        hasLiveMicSignal = hasLiveMicSignal,
                        playbackPositionMs = playbackState.effectivePositionMs,
                        lyricLines = doc?.lines.orEmpty(),
                        trackKey = "${doc?.id}_${doc?.title}_${doc?.artist}",
                        backgroundStyle = playbackState.preferences.stageBackgroundStyle,
                        isTransitioning = isStageTransitioning,
                        onBeatValueUpdated = { liveRenderedBeatValue = it },
                        modifier = Modifier.fillMaxSize()
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - stageProgress) * stageSlideOffsetPx
                        alpha = ((stageProgress - 0.14f) / 0.86f).coerceIn(0f, 1f)
                    }
            )
        }
    }
}

@Composable
private fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回首頁",
                tint = Color.White
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = Color(0xFFFFF1E0)
        )
    }
}
