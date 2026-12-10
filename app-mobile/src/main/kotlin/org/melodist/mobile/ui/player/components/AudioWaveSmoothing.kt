package org.melodist.mobile.ui.player.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlin.math.exp

/**
 * 把按音频帧率推来的频段数组，逐显示帧插值成连续波形。
 *
 * 返回 [State]，调用方应在 Canvas 的 draw lambda 里读取 `.value`：
 * 这样每帧只会触发重绘（draw 阶段），不会触发整棵播放页重组。
 */
@Composable
fun rememberSmoothedBands(
    target: FloatArray?,
    tauMs: Float = 40f,
    maxUpdatesPerSecond: Int = 60,
): State<FloatArray> {
    val targetState by rememberUpdatedState(target)
    val bandCount = target?.size ?: 0
    val smoothed = remember(bandCount) { mutableStateOf(FloatArray(bandCount)) }
    val frameIntervalNs = 1_000_000_000L / maxUpdatesPerSecond.coerceAtLeast(1)

    LaunchedEffect(bandCount, maxUpdatesPerSecond) {
        if (bandCount == 0) {
            smoothed.value = FloatArray(0)
            return@LaunchedEffect
        }
        var lastFrameNs = 0L
        var lastUpdateNs = 0L
        // 双缓冲，避免每帧分配新数组
        var backBuffer = FloatArray(bandCount)
        while (true) {
            withFrameNanos { frameNs ->
                if (lastUpdateNs != 0L && frameNs - lastUpdateNs < frameIntervalNs) {
                    return@withFrameNanos
                }
                val dtMs =
                    if (lastFrameNs == 0L) {
                        16f
                    } else {
                        ((frameNs - lastFrameNs) / 1_000_000f).coerceIn(1f, 64f)
                    }
                lastFrameNs = frameNs
                lastUpdateNs = frameNs

                val source = targetState
                if (source == null || source.isEmpty()) {
                    if (smoothed.value.any { it != 0f }) smoothed.value = FloatArray(bandCount)
                } else {
                    val factor = 1f - exp(-dtMs / tauMs)
                    val current = smoothed.value
                    if (backBuffer === current) backBuffer = FloatArray(bandCount)
                    for (i in 0 until bandCount) {
                        val goal = if (i < source.size) source[i].coerceIn(0f, 1f) else 0f
                        backBuffer[i] = current[i] + (goal - current[i]) * factor
                    }
                    val next = backBuffer
                    backBuffer = current
                    smoothed.value = next
                }
            }
        }
    }

    return smoothed
}

/**
 * 低频重建的频段快照：细线填充这类绘制成本高的图层用它，避免每帧重建上千段 Path。
 * 30Hz 对肉眼几乎无感，但把绘制成本降到 1/4。
 */
@Composable
fun rememberThrottledBands(
    source: State<FloatArray>,
    intervalMs: Long = 50L,
): MutableState<FloatArray> {
    val snapshot = remember { mutableStateOf(FloatArray(0)) }
    // source 可能是不同实例（开关可视化会换 State），必须每轮读最新引用
    val currentSource by rememberUpdatedState(source)
    LaunchedEffect(intervalMs) {
        while (true) {
            delay(intervalMs)
            val current = currentSource.value
            // 数据源变空（关闭可视化 / 静音归零）时必须清空快照，
            // 否则会保留最后一帧，表现为"关了可视化细线还在"
            snapshot.value = if (current.isEmpty()) FloatArray(0) else current.copyOf()
        }
    }
    return snapshot
}
