package org.melodist.mobile.ui.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.melodist.mobile.ui.components.AlbumArtImage
import org.melodist.mobile.ui.theme.isAppInDarkTheme
import org.melodist.mobile.util.MobileCoverCacheResolver
import org.melodist.model.Song
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerCoverCarousel(
    currentSong: Song?,
    prevSong: Song?,
    nextSong: Song?,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    shadowTint: Color = Color(0xFF0D1016),
    isDark: Boolean = isAppInDarkTheme(),
    circleCover: Boolean = false,
    rotateCover: Boolean = false,
    visualizerBars: FloatArray? = null,
    visualizerColor: Color = Color.White,
    bottomOverlay: (@Composable BoxScope.(dragFraction: Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val dragOffsetX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isSettling by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var settleGeneration by remember { mutableIntStateOf(0) }

    val currentSongState by rememberUpdatedState(currentSong)
    val currentPrevSong by rememberUpdatedState(prevSong)
    val currentNextSong by rememberUpdatedState(nextSong)
    val currentOnPlayNext by rememberUpdatedState(onPlayNext)
    val currentOnPlayPrevious by rememberUpdatedState(onPlayPrevious)

    var centerSlotIndex by remember { mutableIntStateOf(0) }
    var slotSongs by remember {
        mutableStateOf(listOf(currentSong, nextSong, prevSong))
    }
    var pendingTargetSongMid by remember { mutableStateOf<String?>(null) }
    var dragStartSongMid by remember { mutableStateOf<String?>(null) }
    var dragPrevSongMid by remember { mutableStateOf<String?>(null) }
    var dragNextSongMid by remember { mutableStateOf<String?>(null) }

    fun syncSlotsToCurrent() {
        val prevSlot = (centerSlotIndex - 1).floorMod(3)
        val nextSlot = (centerSlotIndex + 1).floorMod(3)
        val updated = slotSongs.toMutableList()
        updated[centerSlotIndex] = currentSongState
        updated[nextSlot] = currentNextSong
        updated[prevSlot] = currentPrevSong
        slotSongs = updated
    }

    LaunchedEffect(currentSong, prevSong, nextSong, centerSlotIndex, isDragging, isSettling) {
        if (isDragging || isSettling) return@LaunchedEffect
        val target = pendingTargetSongMid
        if (target != null) {
            if (currentSong?.songMid == target) {
                pendingTargetSongMid = null
                syncSlotsToCurrent()
            }
        } else {
            syncSlotsToCurrent()
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val coverFraction = if (maxHeight < maxWidth) 0.96f else 0.92f
        // 圆形封面等比缩小，给四周的波浪环留出空间
        val effectiveFraction = if (circleCover) minOf(coverFraction, 0.82f) else coverFraction
        val coverWidthDp = minOf(maxWidth, maxHeight) * effectiveFraction
        val coverWidthPx = with(density) { coverWidthDp.toPx() }
        val spacingPx = maxOf(with(density) { 24.dp.toPx() }, coverWidthPx * 0.09f)
        val fullStepPx = coverWidthPx + spacingPx

        val dragThresholdPx = coverWidthPx * 0.45f
        val minFlingDistancePx = with(density) { 72.dp.toPx() }
        val flingVelocityThreshold = 1000f

        val velocityTracker = remember { VelocityTracker() }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (!isDragging && abs(dragOffsetX.value) < 10f) {
                                onClick()
                            }
                        },
                        onLongClick = {
                            if (!isDragging && abs(dragOffsetX.value) < 10f) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongClick?.invoke()
                            }
                        },
                    ).pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                if (settleJob?.isActive == true) {
                                    settleGeneration++
                                    settleJob?.cancel()
                                    settleJob = null
                                    isSettling = false
                                    pendingTargetSongMid = null
                                    syncSlotsToCurrent()
                                    coroutineScope.launch {
                                        dragOffsetX.snapTo(0f)
                                    }
                                }
                                isDragging = true
                                dragStartSongMid = currentSongState?.songMid
                                dragPrevSongMid = currentPrevSong?.songMid
                                dragNextSongMid = currentNextSong?.songMid
                                velocityTracker.resetTracking()
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val currentVal = dragOffsetX.value
                                val prospectiveOffset = currentVal + dragAmount
                                val isBlocked =
                                    (prospectiveOffset > 0f && dragPrevSongMid == null) ||
                                        (prospectiveOffset < 0f && dragNextSongMid == null)
                                val factor = if (isBlocked) 0.25f else 1.0f
                                val newOffset = currentVal + dragAmount * factor
                                org.melodist.mobile.connect.MobileConnectManager.sendGestureSwipe(
                                    state = org.melodist.connect.model.GestureSwipeState.DRAGGING,
                                    fraction = (newOffset / fullStepPx).coerceIn(-1f, 1f),
                                )
                                coroutineScope.launch {
                                    dragOffsetX.snapTo(newOffset)
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                val currentOffset = dragOffsetX.value
                                val velocityX = velocityTracker.calculateVelocity().x
                                val startSongMid = dragStartSongMid
                                val targetNextMid = dragNextSongMid
                                val targetPrevMid = dragPrevSongMid
                                val liveSongMid = currentSongState?.songMid

                                val shouldPlayNext =
                                    targetNextMid != null &&
                                        (
                                            (velocityX < -flingVelocityThreshold && currentOffset < -minFlingDistancePx) ||
                                                (currentOffset <= -dragThresholdPx)
                                        )

                                val shouldPlayPrevious =
                                    targetPrevMid != null &&
                                        (
                                            (velocityX > flingVelocityThreshold && currentOffset > minFlingDistancePx) ||
                                                (currentOffset >= dragThresholdPx)
                                        )

                                val canTriggerNext = shouldPlayNext && liveSongMid == startSongMid
                                val alreadyAtNext = shouldPlayNext && liveSongMid != startSongMid && liveSongMid == targetNextMid
                                val canTriggerPrevious = shouldPlayPrevious && liveSongMid == startSongMid
                                val alreadyAtPrevious = shouldPlayPrevious && liveSongMid != startSongMid && liveSongMid == targetPrevMid

                                val myGen = ++settleGeneration
                                settleJob?.cancel()
                                isSettling = true
                                if (canTriggerNext) {
                                    pendingTargetSongMid = targetNextMid
                                    currentOnPlayNext()
                                } else if (canTriggerPrevious) {
                                    pendingTargetSongMid = targetPrevMid
                                    currentOnPlayPrevious()
                                }

                                settleJob =
                                    coroutineScope.launch {
                                        try {
                                            if (canTriggerNext || alreadyAtNext) {
                                                org.melodist.mobile.connect.MobileConnectManager.sendGestureSwipe(
                                                    state = org.melodist.connect.model.GestureSwipeState.SETTLING,
                                                    fraction = (currentOffset / fullStepPx).coerceIn(-1f, 1f),
                                                    targetFraction = -1f,
                                                    durationMs = 180L,
                                                )
                                                dragOffsetX.animateTo(
                                                    targetValue = -fullStepPx,
                                                    animationSpec = tween(durationMillis = 180, easing = LinearEasing),
                                                )
                                                centerSlotIndex = (centerSlotIndex + 1).floorMod(3)
                                                dragOffsetX.snapTo(0f)
                                            } else if (canTriggerPrevious || alreadyAtPrevious) {
                                                org.melodist.mobile.connect.MobileConnectManager.sendGestureSwipe(
                                                    state = org.melodist.connect.model.GestureSwipeState.SETTLING,
                                                    fraction = (currentOffset / fullStepPx).coerceIn(-1f, 1f),
                                                    targetFraction = 1f,
                                                    durationMs = 180L,
                                                )
                                                dragOffsetX.animateTo(
                                                    targetValue = fullStepPx,
                                                    animationSpec = tween(durationMillis = 180, easing = LinearEasing),
                                                )
                                                centerSlotIndex = (centerSlotIndex - 1).floorMod(3)
                                                dragOffsetX.snapTo(0f)
                                            } else {
                                                org.melodist.mobile.connect.MobileConnectManager.sendGestureSwipe(
                                                    state = org.melodist.connect.model.GestureSwipeState.CANCEL,
                                                    fraction = (currentOffset / fullStepPx).coerceIn(-1f, 1f),
                                                    targetFraction = 0f,
                                                    durationMs = 200L,
                                                )
                                                dragOffsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec =
                                                        spring(
                                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                                            stiffness = Spring.StiffnessMediumLow,
                                                        ),
                                                )
                                            }
                                        } finally {
                                            if (settleGeneration == myGen) {
                                                isSettling = false
                                            }
                                        }
                                    }
                            },
                            onDragCancel = {
                                isDragging = false
                                org.melodist.mobile.connect.MobileConnectManager.sendGestureSwipe(
                                    state = org.melodist.connect.model.GestureSwipeState.CANCEL,
                                    fraction = (dragOffsetX.value / fullStepPx).coerceIn(-1f, 1f),
                                    targetFraction = 0f,
                                    durationMs = 200L,
                                )
                                val myGen = ++settleGeneration
                                settleJob?.cancel()
                                isSettling = true
                                settleJob =
                                    coroutineScope.launch {
                                        try {
                                            dragOffsetX.animateTo(
                                                targetValue = 0f,
                                                animationSpec =
                                                    spring(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Spring.StiffnessMediumLow,
                                                    ),
                                            )
                                        } finally {
                                            if (settleGeneration == myGen) {
                                                isSettling = false
                                            }
                                        }
                                    }
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            val offsetVal = dragOffsetX.value

            val prevSlot = (centerSlotIndex - 1).floorMod(3)
            val nextSlot = (centerSlotIndex + 1).floorMod(3)
            val renderOrder = listOf(prevSlot, nextSlot, centerSlotIndex)

            for (slotIndex in renderOrder) {
                key(slotIndex) {
                    val relativeStep =
                        when (slotIndex) {
                            centerSlotIndex -> 0
                            nextSlot -> 1
                            else -> -1
                        }

                    val slotSong = slotSongs.getOrNull(slotIndex)

                    if (slotSong != null) {
                        val baseX = relativeStep * fullStepPx
                        val cardX = baseX + offsetVal

                        val isCenter = relativeStep == 0
                        val isPrev = relativeStep == -1
                        val isNext = relativeStep == 1

                        val scale =
                            if (isCenter) {
                                1f - 0.08f * (abs(offsetVal) / fullStepPx).coerceIn(0f, 1f)
                            } else {
                                val progress =
                                    if (isPrev) {
                                        (offsetVal / fullStepPx).coerceIn(0f, 1f)
                                    } else {
                                        (-offsetVal / fullStepPx).coerceIn(0f, 1f)
                                    }
                                0.92f + 0.08f * progress
                            }

                        val dragFraction = (abs(offsetVal) / fullStepPx).coerceIn(0f, 1f)
                        val cardAlpha =
                            when {
                                isCenter -> 1f - ((dragFraction - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                isPrev -> if (offsetVal > 0f) (offsetVal / (fullStepPx * 0.45f)).coerceIn(0f, 1f) else 0f
                                isNext -> if (offsetVal < 0f) (-offsetVal / (fullStepPx * 0.45f)).coerceIn(0f, 1f) else 0f
                                else -> 0f
                            }

                        val overlayComposable: (@Composable BoxScope.() -> Unit)? =
                            if (isCenter && bottomOverlay != null) {
                                {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = (1f - dragFraction * 2.5f).coerceIn(0f, 1f)
                                                },
                                    ) {
                                        bottomOverlay(dragFraction)
                                    }
                                }
                            } else {
                                null
                            }

                        CoverCard(
                            song = slotSong,
                            coverWidthDp = coverWidthDp,
                            translationX = cardX,
                            scale = scale,
                            shadowTint = shadowTint,
                            isDark = isDark,
                            circleCover = circleCover,
                            rotateCover = rotateCover && isCenter,
                            visualizerBars = if (isCenter) visualizerBars else null,
                            visualizerColor = visualizerColor,
                            overlay = overlayComposable,
                            modifier =
                                Modifier.graphicsLayer {
                                    alpha = cardAlpha
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverCard(
    song: Song?,
    coverWidthDp: androidx.compose.ui.unit.Dp,
    translationX: Float,
    scale: Float,
    shadowTint: Color,
    isDark: Boolean,
    circleCover: Boolean = false,
    rotateCover: Boolean = false,
    visualizerBars: FloatArray? = null,
    visualizerColor: Color = Color.White,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val candidates =
        remember(song?.songMid, song?.coverUrl) {
            MobileCoverCacheResolver.resolveCandidates(song)
        }

    val cardShape = if (circleCover) CircleShape else RoundedCornerShape(8.dp)

    val animatedBars = rememberSmoothedBands(visualizerBars)
    val fillBands = rememberThrottledBands(animatedBars, intervalMs = 100L)

    // 细线纹理用实体描边（Path + Stroke），保证线条清晰不发虚

    val rotationDegrees =
        if (rotateCover && circleCover) {
            val rotation = rememberInfiniteTransition(label = "cover_rotation")
            val angle by
                rotation.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 24_000, easing = LinearEasing),
                        ),
                    label = "cover_rotation_angle",
                )
            angle
        } else {
            0f
        }

    // 封面投影层
    val spotColor =
        if (isDark) {
            shadowTint.copy(alpha = 0.55f)
        } else {
            shadowTint.copy(alpha = 0.30f)
        }
    val ambientColor =
        if (isDark) {
            shadowTint.copy(alpha = 0.30f)
        } else {
            shadowTint.copy(alpha = 0.14f)
        }

    val borderModifier =
        if (isDark) {
            Modifier.border(
                width = 0.8.dp,
                brush =
                    Brush.verticalGradient(
                        colors =
                            listOf(
                                Color.White.copy(alpha = 0.18f),
                                Color.White.copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                    ),
                shape = cardShape,
            )
        } else {
            Modifier.border(
                width = 0.8.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f),
                shape = cardShape,
            )
        }

    Box(
        modifier =
            Modifier
                .offset { IntOffset(x = translationX.roundToInt(), y = 0) }
                .size(coverWidthDp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        // 圆形封面 + 可视化：细线填充层（30Hz 重建）与波浪环层（逐帧）分开，各自独立失效
        if (circleCover) {
            Canvas(modifier = Modifier.matchParentSize().graphicsLayer()) {
                val fillBars = fillBands.value
                if (fillBars.size < 2) return@Canvas
                var fillMax = 0f
                for (value in fillBars) {
                    if (value > fillMax) fillMax = value
                }
                if (fillMax <= 0.02f) return@Canvas

                val bandCount = fillBars.size
                val center = Offset(size.width / 2f, size.height / 2f)
                val coverRadius = size.minDimension / 2f
                val baseRadius = coverRadius + 4.dp.toPx()
                val maxWave = size.minDimension * 0.10f
                // 实体描边细线：按"缝隙≈一条线宽"排布，线条清晰不发虚
                val lineWidth = 0.8.dp.toPx()
                val startRadius = coverRadius + 1.2.dp.toPx()
                val circumference = 2f * PI.toFloat() * baseRadius
                val lineCount = (circumference / (lineWidth * 2f)).toInt().coerceIn(200, 760)
                val combPath = Path()
                for (fi in 0 until lineCount) {
                    val t = fi.toFloat() / lineCount
                    val scaled = t * bandCount
                    val band0 = scaled.toInt() % bandCount
                    val band1 = (band0 + 1) % bandCount
                    val frac = scaled - scaled.toInt()
                    val blend = ((1f - cos(frac * PI.toFloat())) / 2f).coerceIn(0f, 1f)
                    val amplitude = (fillBars[band0] * (1f - blend) + fillBars[band1] * blend).coerceIn(0f, 1f)
                    val outer = baseRadius + amplitude * maxWave
                    val angle = t * 2f * PI.toFloat() - (PI / 2f).toFloat()
                    val dx = cos(angle)
                    val dy = sin(angle)
                    combPath.moveTo(center.x + dx * startRadius, center.y + dy * startRadius)
                    combPath.lineTo(center.x + dx * outer, center.y + dy * outer)
                }
                drawPath(
                    path = combPath,
                    color = visualizerColor.copy(alpha = 0.22f),
                    style = Stroke(width = lineWidth),
                )
            }

            Canvas(modifier = Modifier.matchParentSize().graphicsLayer()) {
                val bars = animatedBars.value
                if (bars.size < 2) return@Canvas
                var maxAmplitude = 0f
                for (value in bars) {
                    if (value > maxAmplitude) maxAmplitude = value
                }
                // 静音/无数据时整圈不画，避免一圈 0 振幅的小点
                if (maxAmplitude <= 0.02f) return@Canvas

                val count = bars.size
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.minDimension / 2f + 4.dp.toPx()
                val maxWave = size.minDimension * 0.10f
                val steps = 200
                val wavePath = Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val scaled = t * count
                    val i0 = scaled.toInt() % count
                    val i1 = (i0 + 1) % count
                    val frac = scaled - scaled.toInt()
                    val blend = ((1f - cos(frac * PI.toFloat())) / 2f).coerceIn(0f, 1f)
                    val amplitude = (bars[i0] * (1f - blend) + bars[i1] * blend).coerceIn(0f, 1f)
                    val radius = baseRadius + amplitude * maxWave
                    val angle = t * 2f * PI.toFloat() - (PI / 2f).toFloat()
                    val x = center.x + cos(angle) * radius
                    val y = center.y + sin(angle) * radius
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                wavePath.close()
                drawPath(
                    path = wavePath,
                    color = visualizerColor.copy(alpha = 0.62f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
        }

        // 阴影层
        Spacer(
            modifier =
                Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isDark) 16.dp else 12.dp,
                        shape = cardShape,
                        spotColor = spotColor,
                        ambientColor = ambientColor,
                        clip = false,
                    ).background(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = cardShape,
                    ),
        )

        // 封面卡片容器
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(borderModifier)
                    .clip(cardShape),
            contentAlignment = Alignment.Center,
        ) {
            AlbumArtImage(
                coverUrl = song?.coverUrl,
                candidates = candidates,
                songMid = song?.songMid,
                contentDescription = song?.name ?: "封面",
                shape = cardShape,
                elevation = 0.dp,
                border = null,
                crossfade = false,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotationDegrees },
            )
            overlay?.invoke(this)
        }
    }
}

private fun Int.floorMod(mod: Int): Int = ((this % mod) + mod) % mod
