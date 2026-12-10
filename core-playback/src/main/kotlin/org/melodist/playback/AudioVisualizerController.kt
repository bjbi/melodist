package org.melodist.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 音频可视化数据中枢。
 *
 * 数据来源不再依赖系统 [android.media.audiofx.Visualizer]（部分 ROM 会直接拒绝，
 * 报 `Cannot initialize Visualizer engine, error: -3`），而是由 [AudioSpectrumAudioProcessor]
 * 在播放器的 PCM 处理链里实时做 FFT，把结果推送到这里。
 *
 * UI 只消费 [bands]：36 个 0f~1f 的频段强度。
 */
object AudioVisualizerController {
    /** 频段数量，UI 直接按此长度绘制。 */
    const val BAND_COUNT = 48

    /** UI 刷新节流，交给生成端控制 60fps，这里只做兜底。 */
    private const val MIN_SUBMIT_INTERVAL_MS = 8L

    private val _bands = MutableStateFlow(FloatArray(BAND_COUNT))

    /** 当前频谱，值域 0f~1f。 */
    val bands: StateFlow<FloatArray> = _bands.asStateFlow()

    /** 采集开关：关闭时音频处理器直接跳过分析，零额外开销。 */
    @Volatile
    var captureEnabled: Boolean = false
        private set

    private var lastSubmitMs: Long = 0L

    /** 由 UI 在进入/离开播放页时切换。 */
    fun setEnabled(enabled: Boolean) {
        captureEnabled = enabled
        if (!enabled) {
            _bands.value = FloatArray(BAND_COUNT)
            lastSubmitMs = 0L
        }
    }

    /** 音频线程调用：推送一帧频谱。 */
    fun submit(bands: FloatArray, nowMs: Long) {
        if (!captureEnabled) return
        if (nowMs - lastSubmitMs < MIN_SUBMIT_INTERVAL_MS) return
        lastSubmitMs = nowMs
        _bands.value = bands
    }
}
