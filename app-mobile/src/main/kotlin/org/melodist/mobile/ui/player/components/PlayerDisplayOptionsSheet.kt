package org.melodist.mobile.ui.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.melodist.data.VisualizerColorPreset

/**
 * 播放页显示选项弹窗：控制封面形状、封面旋转与音频可视化。
 *
 * 可视化位置随封面形状自动切换：
 * - 方形封面：频谱叠在进度条上
 * - 圆形封面：频谱以放射状包围封面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerDisplayOptionsSheet(
    circleCover: Boolean,
    rotateCover: Boolean,
    visualizerEnabled: Boolean,
    progressColor: VisualizerColorPreset,
    circleColor: VisualizerColorPreset,
    onCircleCoverChange: (Boolean) -> Unit,
    onRotateCoverChange: (Boolean) -> Unit,
    onVisualizerChange: (Boolean) -> Unit,
    onProgressColorChange: (VisualizerColorPreset) -> Unit,
    onCircleColorChange: (VisualizerColorPreset) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "播放页显示",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            PlayerDisplayOptionRow(
                title = "圆形封面",
                subtitle = if (circleCover) "封面已裁成圆形" else "封面保持正方形",
                checked = circleCover,
                onCheckedChange = onCircleCoverChange,
            )

            PlayerDisplayOptionRow(
                title = "封面旋转",
                subtitle =
                    if (circleCover) {
                        if (rotateCover) "圆形封面持续旋转中" else "让圆形封面缓慢旋转"
                    } else {
                        "正方形封面不支持旋转"
                    },
                checked = rotateCover,
                enabled = circleCover,
                onCheckedChange = onRotateCoverChange,
            )

            PlayerDisplayOptionRow(
                title = "音频可视化",
                subtitle =
                    when {
                        !visualizerEnabled -> "实时读取音频波形并显示"
                        circleCover -> "放射状波形包围圆形封面"
                        else -> "频谱显示在进度条上"
                    },
                checked = visualizerEnabled,
                onCheckedChange = onVisualizerChange,
            )

            Text(
                text = "可视化位置跟随封面形状：方形在进度条、圆形在封面四周。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )

            PlayerColorPresetRow(
                title = "进度条波浪颜色",
                selected = progressColor,
                onSelect = onProgressColorChange,
            )

            PlayerColorPresetRow(
                title = "圆形波浪环颜色",
                selected = circleColor,
                onSelect = onCircleColorChange,
            )
        }
    }
}

@Composable
private fun PlayerColorPresetRow(
    title: String,
    selected: VisualizerColorPreset,
    onSelect: (VisualizerColorPreset) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = "当前：${selected.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VisualizerColorPreset.entries.forEach { preset ->
                val swatchColor =
                    when (preset) {
                        VisualizerColorPreset.Album -> MaterialTheme.colorScheme.tertiary
                        VisualizerColorPreset.Theme -> MaterialTheme.colorScheme.primary
                        else -> preset.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
                    }
                Box(
                    modifier =
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (preset == selected) 2.dp else 1.dp,
                                color =
                                    if (preset == selected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                shape = CircleShape,
                            )
                            .clickable { onSelect(preset) },
                )
            }
        }
    }
}

@Composable
private fun PlayerDisplayOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
