package com.example.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.data.model.RhythmSourceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Real-time low-frequency kick/bass beat detector using Android `Visualizer(0)`
 * attached to the system audio output mix (no screen-share consent dialog, no mic capture).
 *
 * - Captures BOTH waveform and FFT streams.
 * - Waveform samples are unsigned bytes centered at 128 -> subtract 128 before computing RMS.
 * - Applies Automatic Gain Control (AGC) + volume compensation so even quiet media playback
 *   drives a clear, visible background rhythm.
 * - If permission is missing, init fails, or energy stays near zero for 2 seconds continuously,
 *   immediately falls back to deterministic BPM / lyric-onset Beat Grid and updates status text.
 */
class AudioBeatPulseDetector(private val context: Context) {

    companion object {
        const val ROLLING_WINDOW_FRAMES = 40
        const val BEAT_THRESHOLD_RATIO = 1.24f
        const val BEAT_COOLDOWN_MS = 180L
        const val BEAT_HOLD_MS = 115L
        const val ATTACK_TIME_MS = 65f
        const val RELEASE_TIME_MS = 250f
        const val NOISE_FLOOR_RMS = 0.85f
        const val MIN_DYNAMIC_PEAK = 4.5f
        const val SIGNAL_ACTIVE_RMS = 1.35f
        const val SILENCE_FALLBACK_MS = 2_000L
    }

    private val _beatValue = MutableStateFlow(0f)
    val beatValue: StateFlow<Float> = _beatValue.asStateFlow()

    private val _bassEnergy = MutableStateFlow(0f)
    val bassEnergy: StateFlow<Float> = _bassEnergy.asStateFlow()

    private val _beatEnergy = MutableStateFlow(0f)
    val beatEnergy: StateFlow<Float> = _beatEnergy.asStateFlow()

    private val _hasLiveSignal = MutableStateFlow(false)
    val hasLiveSignal: StateFlow<Boolean> = _hasLiveSignal.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _captureStatusText = MutableStateFlow("節拍推估（尚未啟用 Visualizer 輸出混音）")
    val captureStatusText: StateFlow<String> = _captureStatusText.asStateFlow()

    private val _outputDeviceLabel = MutableStateFlow("系統預設輸出")
    val outputDeviceLabel: StateFlow<String> = _outputDeviceLabel.asStateFlow()

    private val _activeSourceLabel = MutableStateFlow("自動")
    val activeSourceLabel: StateFlow<String> = _activeSourceLabel.asStateFlow()

    private var currentMode: RhythmSourceMode = RhythmSourceMode.AUTO
    private var outputDeviceGain: Float = 1.0f

    private var visualizer: Visualizer? = null

    private val rollingBass = FloatArray(ROLLING_WINDOW_FRAMES)
    private var rollingIdx = 0
    private var rollingCount = 0
    private var rollingSum = 0f
    private var dynamicPeak = 8.0f
    private var agcGain = 1.0f
    private var smoothBass = 0f
    private var smoothBeat = 0f
    private var lastBeatMs = 0L
    private var beatHoldUntilMs = 0L
    private var heldBeatStrength = 0f
    private var lastFrameMs = 0L
    private var lastSignalMs = 0L
    private var startWallMs = 0L
    private var prevBassRms = 0f
    @Volatile
    private var latestWaveRms = 0f

    fun detectOutputDeviceLabel(): Pair<String, Float> {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return@runCatching "系統預設輸出" to 1.0f
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val btDevice = devices.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET || d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
            if (btDevice != null) {
                val name = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "藍牙音訊"
                return@runCatching "藍牙 · $name" to 1.12f
            }
            val wired = devices.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            if (wired != null) {
                val name = wired.productName?.toString()?.takeIf { it.isNotBlank() } ?: "有線／USB 耳機"
                return@runCatching "耳機 · $name" to 1.06f
            }
            val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (speaker != null) {
                return@runCatching "裝置揚聲器" to 0.96f
            }
            "系統預設輸出" to 1.0f
        }.getOrDefault("系統預設輸出" to 1.0f)
    }

    fun startForMode(mode: RhythmSourceMode) {
        currentMode = mode
        val (devLabel, devGain) = detectOutputDeviceLabel()
        _outputDeviceLabel.value = devLabel
        outputDeviceGain = devGain
        when (mode) {
            RhythmSourceMode.AUTO -> {
                if (hasRecordPermission()) {
                    _activeSourceLabel.value = "Visualizer 輸出混音（自動）"
                    start()
                } else {
                    stopVisualizerOnly()
                    _activeSourceLabel.value = "逐字時間／輸出裝置（自動退回）"
                    _captureStatusText.value = "自動模式：未授權 Visualizer，使用逐字時間＋$devLabel 推估"
                }
            }
            RhythmSourceMode.VISUALIZER -> {
                _activeSourceLabel.value = "Visualizer 輸出混音"
                start()
            }
            RhythmSourceMode.LYRIC_TIMING -> {
                stopVisualizerOnly()
                _activeSourceLabel.value = "逐字時間推估"
                _captureStatusText.value = "依 Media Session 播放位置與歌詞起始點觸發節拍（不需麥克風／權限）"
            }
            RhythmSourceMode.AUDIO_DEVICE -> {
                stopVisualizerOnly()
                _activeSourceLabel.value = "輸出裝置輔助 ($devLabel)"
                _captureStatusText.value = "偵測輸出裝置「$devLabel」（增益 ${"%.2f".format(devGain)}x）結合節拍推估"
            }
            RhythmSourceMode.BPM_GRID -> {
                stopVisualizerOnly()
                _activeSourceLabel.value = "BPM 節拍網格"
                _captureStatusText.value = "使用穩定內建 BPM 節拍網格（完全不存取音訊）"
            }
        }
    }

    private fun stopVisualizerOnly() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        _isListening.value = false
        resetOutputs()
    }

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun start() {
        val (devLabel, devGain) = detectOutputDeviceLabel()
        _outputDeviceLabel.value = devLabel
        outputDeviceGain = devGain
        if (!hasRecordPermission()) {
            _isListening.value = false
            _activeSourceLabel.value = "節拍推估（未授權 Visualizer）"
            _captureStatusText.value = "節拍推估（未授予 Visualizer 系統權限）"
            resetOutputs()
            return
        }
        if (visualizer != null && _isListening.value) return
        stop()

        runCatching {
            val v = Visualizer(0)
            val sizeRange = Visualizer.getCaptureSizeRange()
            val captureSize = if (sizeRange.size >= 2) {
                sizeRange[1].coerceAtMost(1024)
            } else {
                256
            }
            v.captureSize = captureSize
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            resetAnalysisState()
            startWallMs = SystemClock.elapsedRealtime()
            lastFrameMs = startWallMs

            val listener = object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(
                    visualizer: Visualizer?,
                    waveform: ByteArray?,
                    samplingRate: Int
                ) {
                    if (waveform == null || waveform.isEmpty()) return
                    // Unsigned PCM centered at 128 -> subtract 128 before computing RMS energy
                    var sumSq = 0.0
                    for (b in waveform) {
                        val centered = ((b.toInt() and 0xFF) - 128).toDouble()
                        sumSq += centered * centered
                    }
                    latestWaveRms = sqrt(sumSq / waveform.size).toFloat()
                    checkSilenceTimeout(SystemClock.elapsedRealtime())
                }

                override fun onFftDataCapture(
                    visualizer: Visualizer?,
                    fft: ByteArray?,
                    samplingRate: Int
                ) {
                    if (fft == null || fft.size < 16) return
                    processFftFrame(fft)
                }
            }

            val rate = (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(10_000)
            // Capture BOTH waveform (128-centered) and FFT low-frequency bins
            val status = v.setDataCaptureListener(listener, rate, true, true)
            if (status != Visualizer.SUCCESS) {
                v.release()
                _isListening.value = false
                _captureStatusText.value = "節拍推估（Visualizer 輸出混音初始化失敗，已立即退回）"
                return
            }
            v.enabled = true
            visualizer = v
            _isListening.value = true
            _captureStatusText.value = "等待 Visualizer 輸出混音訊號…"
        }.onFailure { err ->
            _isListening.value = false
            _captureStatusText.value = when (err) {
                is SecurityException -> "節拍推估（系統拒絕存取 Visualizer，已立即退回）"
                else -> "節拍推估（此播放器不支援輸出混音，已立即退回）"
            }
            resetOutputs()
        }
    }

    private fun checkSilenceTimeout(nowMs: Long) {
        val elapsedSinceStart = nowMs - startWallMs
        val elapsedSinceSignal = if (lastSignalMs > 0L) nowMs - lastSignalMs else elapsedSinceStart
        if (elapsedSinceSignal >= SILENCE_FALLBACK_MS) {
            if (_hasLiveSignal.value) {
                _hasLiveSignal.value = false
                _beatValue.value = 0f
                _bassEnergy.value = 0f
                _beatEnergy.value = 0f
            }
            _captureStatusText.value = "節拍推估（連續 2 秒無音訊能量，已自動退回）"
        }
    }

    private fun processFftFrame(fft: ByteArray) {
        val nowMs = SystemClock.elapsedRealtime()
        val dtMs = (nowMs - lastFrameMs).coerceIn(10L, 120L).toFloat()
        lastFrameMs = nowMs

        // Low-frequency kick/bass bins (skip DC at index 0,1; inspect bins 1..10)
        val maxIdx = minOf(fft.size - 1, 22)
        var bassSumSq = 0.0
        var binCount = 0
        var i = 2
        while (i + 1 <= maxIdx) {
            val r = fft[i].toFloat()
            val im = fft[i + 1].toFloat()
            bassSumSq += (r * r + im * im).toDouble()
            binCount++
            i += 2
        }
        val rawBassRms = if (binCount > 0) sqrt(bassSumSq / binCount).toFloat() else 0f
        val combinedRaw = maxOf(rawBassRms, latestWaveRms * 0.65f)

        if (combinedRaw >= SIGNAL_ACTIVE_RMS) {
            lastSignalMs = nowMs
        }
        val live = lastSignalMs > 0L && (nowMs - lastSignalMs) < SILENCE_FALLBACK_MS
        _hasLiveSignal.value = live
        if (!live) {
            checkSilenceTimeout(nowMs)
            // Drain smoothed outputs cleanly so fallback beat grid owns the motion
            smoothBass = 0f
            smoothBeat = 0f
            _bassEnergy.value = 0f
            _beatValue.value = 0f
            _beatEnergy.value = 0f
            return
        }
        _captureStatusText.value = "Visualizer 輸出混音（低頻 FFT + 128 中心波形 AGC）"

        // Automatic Gain Control (AGC) + volume compensation so quiet playback still pulses visibly
        dynamicPeak = maxOf(dynamicPeak * 0.985f, combinedRaw, MIN_DYNAMIC_PEAK)
        val desiredGain = (26.0f / dynamicPeak.coerceAtLeast(MIN_DYNAMIC_PEAK)).coerceIn(0.6f, 6.5f)
        agcGain += (desiredGain - agcGain) * 0.14f
        val compensatedBass = (combinedRaw * agcGain).coerceAtLeast(0f)

        if (rollingCount >= ROLLING_WINDOW_FRAMES) {
            rollingSum -= rollingBass[rollingIdx]
        } else {
            rollingCount++
        }
        rollingBass[rollingIdx] = compensatedBass
        rollingSum += compensatedBass
        rollingIdx = (rollingIdx + 1) % ROLLING_WINDOW_FRAMES
        val rollingAvg = (rollingSum / rollingCount.coerceAtLeast(1)).coerceAtLeast(NOISE_FLOOR_RMS)

        val normBass = ((compensatedBass - NOISE_FLOOR_RMS) / 28f).coerceIn(0f, 1f)
        val targetBass = (normBass.let { sqrt(it.toDouble()).toFloat() } * 1.15f).coerceIn(0f, 1f)

        val isRisingEdge = compensatedBass > prevBassRms * 1.04f
        val isOverThreshold = compensatedBass > rollingAvg * BEAT_THRESHOLD_RATIO &&
            compensatedBass > NOISE_FLOOR_RMS * 1.8f
        val cooldownReady = (nowMs - lastBeatMs) >= BEAT_COOLDOWN_MS
        prevBassRms = compensatedBass

        if (isRisingEdge && isOverThreshold && cooldownReady) {
            lastBeatMs = nowMs
            beatHoldUntilMs = nowMs + BEAT_HOLD_MS
            heldBeatStrength = ((compensatedBass / rollingAvg - 1f) / 0.52f).coerceIn(0.62f, 1f)
        }
        val targetBeat = if (nowMs <= beatHoldUntilMs) heldBeatStrength else 0f

        val bassAlpha = if (targetBass > smoothBass) {
            1f - exp(-dtMs / ATTACK_TIME_MS)
        } else {
            1f - exp(-dtMs / RELEASE_TIME_MS)
        }
        smoothBass += (targetBass - smoothBass) * bassAlpha

        val beatAlpha = if (targetBeat > smoothBeat) {
            1f - exp(-dtMs / ATTACK_TIME_MS)
        } else {
            1f - exp(-dtMs / RELEASE_TIME_MS)
        }
        smoothBeat += (targetBeat - smoothBeat) * beatAlpha

        _bassEnergy.value = smoothBass.coerceIn(0f, 1f)
        _beatValue.value = smoothBeat.coerceIn(0f, 1f)
        _beatEnergy.value = maxOf(smoothBeat, smoothBass * 0.88f).coerceIn(0f, 1f)
    }

    fun resetMotion() {
        resetAnalysisState()
        _beatValue.value = 0f
        _bassEnergy.value = 0f
        _beatEnergy.value = 0f
    }

    fun stop() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        _isListening.value = false
        resetOutputs()
    }

    private fun resetAnalysisState() {
        rollingBass.fill(0f)
        rollingIdx = 0
        rollingCount = 0
        rollingSum = 0f
        dynamicPeak = 8.0f
        agcGain = 1.0f
        smoothBass = 0f
        smoothBeat = 0f
        lastBeatMs = 0L
        beatHoldUntilMs = 0L
        heldBeatStrength = 0f
        lastSignalMs = 0L
        prevBassRms = 0f
        latestWaveRms = 0f
    }

    private fun resetOutputs() {
        resetAnalysisState()
        _hasLiveSignal.value = false
        _beatValue.value = 0f
        _bassEnergy.value = 0f
        _beatEnergy.value = 0f
    }
}
