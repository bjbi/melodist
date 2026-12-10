package org.melodist.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 从播放 PCM 中实时提取频谱的音频处理器。
 *
 * 挂在 ExoPlayer 的 audio processors 链上，边透传边分析：对 1024 点窗口做 Hann 加窗 + 基-2 FFT，
 * 再按对数频率划分成 [AudioVisualizerController.BAND_COUNT] 个频段，推给可视化 UI。
 *
 * 只有在 [AudioVisualizerController.captureEnabled] 打开时才做分析，其余时间纯透传。
 */
class AudioSpectrumAudioProcessor : BaseAudioProcessor() {
    private companion object {
        const val FFT_SIZE = 1024
        const val HOP_SIZE = FFT_SIZE / 2
        const val MIN_FREQ_HZ = 55f
        const val MAX_FREQ_HZ = 14_000f
        // 上升用缓入、下降用慢衰减，避免波形随每帧数据突变
        const val ATTACK_FACTOR = 0.42f
        const val SMOOTH_DECAY = 0.90f
        const val PEAK_DECAY = 0.96f
        const val MIN_PEAK = 0.0008f
        const val ANALYSIS_INTERVAL_MS = 16L
    }

    private var channelCount = 2
    private var sampleRate = 44_100
    private var supportedEncoding = C.ENCODING_INVALID

    private val window = FloatArray(FFT_SIZE)
    private var windowFill = 0
    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (FFT_SIZE - 1))).toFloat()
    }
    private val bandEdges = FloatArray(AudioVisualizerController.BAND_COUNT + 1) { i ->
        val ratio = MAX_FREQ_HZ / MIN_FREQ_HZ
        MIN_FREQ_HZ * ratio.toDouble().pow(i.toDouble() / AudioVisualizerController.BAND_COUNT).toFloat()
    }
    private val smoothed = FloatArray(AudioVisualizerController.BAND_COUNT)
    private var peakMagnitude = MIN_PEAK
    private var lastAnalysisMs = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        supportedEncoding =
            when (inputAudioFormat.encoding) {
                C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat.encoding
                else -> C.ENCODING_INVALID
            }
        windowFill = 0
        peakMagnitude = MIN_PEAK
        java.util.Arrays.fill(smoothed, 0f)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        if (AudioVisualizerController.captureEnabled && supportedEncoding != C.ENCODING_INVALID) {
            try {
                analyze(inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN))
            } catch (_: Throwable) {
                // 分析失败不影响音频输出
            }
        }

        val outputBuffer = replaceOutputBuffer(remaining)
        outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    private fun analyze(buffer: ByteBuffer) {
        val bytesPerSample = if (supportedEncoding == C.ENCODING_PCM_16BIT) 2 else 4
        val frameSize = bytesPerSample * channelCount
        if (frameSize <= 0) return

        while (buffer.remaining() >= frameSize) {
            val sample =
                if (supportedEncoding == C.ENCODING_PCM_16BIT) {
                    buffer.short.toFloat() / 32_768f
                } else {
                    buffer.float
                }
            // 其余声道直接丢弃
            for (c in 1 until channelCount) {
                if (buffer.remaining() < bytesPerSample) return
                if (supportedEncoding == C.ENCODING_PCM_16BIT) buffer.short else buffer.float
            }
            window[windowFill++] = sample
            if (windowFill >= FFT_SIZE) {
                val now = SystemClock.elapsedRealtime()
                // 限制 FFT 频率，避免 192kHz 输出下每个 hop 都算一次
                if (now - lastAnalysisMs >= ANALYSIS_INTERVAL_MS) {
                    lastAnalysisMs = now
                    emitSpectrum()
                }
                // 半窗重叠
                System.arraycopy(window, HOP_SIZE, window, 0, FFT_SIZE - HOP_SIZE)
                windowFill = HOP_SIZE
            }
        }
    }

    private fun emitSpectrum() {
        for (i in 0 until FFT_SIZE) {
            fftRe[i] = window[i] * hannWindow[i]
            fftIm[i] = 0f
        }
        fft(fftRe, fftIm)

        val binHz = sampleRate.toFloat() / FFT_SIZE
        val bands = FloatArray(AudioVisualizerController.BAND_COUNT)
        var framePeak = 0f

        for (b in 0 until AudioVisualizerController.BAND_COUNT) {
            val startBin = (bandEdges[b] / binHz).toInt().coerceIn(1, FFT_SIZE / 2 - 1)
            val endBin = (bandEdges[b + 1] / binHz).toInt().coerceIn(startBin + 1, FFT_SIZE / 2)
            var magnitude = 0f
            for (k in startBin until endBin) {
                val value = sqrt(fftRe[k] * fftRe[k] + fftIm[k] * fftIm[k])
                if (value > magnitude) magnitude = value
            }
            bands[b] = magnitude
            if (magnitude > framePeak) framePeak = magnitude
        }

        // 自适应归一化，避免不同音量下条形高度失控
        peakMagnitude = max(framePeak, peakMagnitude * PEAK_DECAY).coerceAtLeast(MIN_PEAK)

        for (b in bands.indices) {
            val normalized = sqrt((bands[b] / peakMagnitude).coerceIn(0f, 1f))
            val previous = smoothed[b]
            smoothed[b] =
                if (normalized > previous) {
                    previous + (normalized - previous) * ATTACK_FACTOR
                } else {
                    previous * SMOOTH_DECAY
                }
        }

        AudioVisualizerController.submit(smoothed.copyOf(), SystemClock.elapsedRealtime())
    }

    /** 原地基-2 FFT。 */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wRe = cos(angle).toFloat()
            val wIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f
                var curIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val evenIdx = i + k
                    val oddIdx = evenIdx + half
                    val oddRe = re[oddIdx] * curRe - im[oddIdx] * curIm
                    val oddIm = re[oddIdx] * curIm + im[oddIdx] * curRe
                    re[oddIdx] = re[evenIdx] - oddRe
                    im[oddIdx] = im[evenIdx] - oddIm
                    re[evenIdx] += oddRe
                    im[evenIdx] += oddIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
