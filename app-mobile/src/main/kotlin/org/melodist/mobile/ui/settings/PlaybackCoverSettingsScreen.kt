package org.melodist.mobile.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.melodist.data.AppSettingsManager
import org.melodist.data.VisualizerColorPreset

/**
 * 播放封面与音频可视化的二级设置页（入口在「外观与显示」）。
 *
 * 可视化位置随封面形状自动切换：
 * - 方形封面：频谱叠在进度条上
 * - 圆形封面：频谱以放射状包围封面
 */
@Composable
fun PlaybackCoverSettingsScreen(
    onBack: () -> Unit,
    isBackHandlerEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val settings by AppSettingsManager.settings.collectAsState()

    BackHandler(enabled = isBackHandlerEnabled, onBack = onBack)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "播放封面",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsGroupTitle(title = "封面与可视化")
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Album,
                            title = "圆形封面",
                            subtitle = if (settings.coverShapeCircle) "封面已裁成圆形" else "封面保持正方形",
                            checked = settings.coverShapeCircle,
                            onCheckedChange = { AppSettingsManager.setCoverShapeCircle(it) },
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.RotateRight,
                            title = "封面旋转",
                            subtitle =
                                if (settings.coverShapeCircle) {
                                    if (settings.coverRotation) "圆形封面持续旋转中" else "让圆形封面缓慢旋转"
                                } else {
                                    "正方形封面不支持旋转"
                                },
                            checked = settings.coverRotation,
                            enabled = settings.coverShapeCircle,
                            onCheckedChange = { AppSettingsManager.setCoverRotation(it) },
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "音频可视化",
                            subtitle =
                                when {
                                    !settings.enableAudioVisualizer -> "实时读取音频波形并显示"
                                    settings.coverShapeCircle -> "放射状波形包围圆形封面"
                                    else -> "频谱显示在进度条上"
                                },
                            checked = settings.enableAudioVisualizer,
                            onCheckedChange = { AppSettingsManager.setEnableAudioVisualizer(it) },
                        )
                    }
                }

                item {
                    SettingsGroupTitle(title = "可视化配色")
                    SettingsGroupCard {
                        VisualizerColorRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "进度条波浪颜色",
                            selected = settings.visualizerProgressColor,
                            onSelect = { AppSettingsManager.setVisualizerProgressColor(it) },
                        )
                        VisualizerColorRow(
                            icon = Icons.Rounded.Palette,
                            title = "圆形波浪环颜色",
                            selected = settings.visualizerCircleColor,
                            onSelect = { AppSettingsManager.setVisualizerCircleColor(it) },
                        )
                    }
                }

                item {
                    Text(
                        text = "可视化位置跟随封面形状：方形在进度条、圆形在封面四周；" +
                            "「跟随专辑」会取当前封面配色，「跟随主题」取应用主题色。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VisualizerColorRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    selected: VisualizerColorPreset,
    onSelect: (VisualizerColorPreset) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "当前：${selected.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
