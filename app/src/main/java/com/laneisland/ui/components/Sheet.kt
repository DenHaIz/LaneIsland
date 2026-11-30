package com.laneisland.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.laneisland.ui.theme.DuoIcon
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion
import com.laneisland.ui.theme.Shapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val SheetExitMs = 380
private val SheetExitEasing = CubicBezierEasing(0.35f, 0f, 0.65f, 1f)

/**
 * Лист поверх экрана (как в Woody): вырастает снизу, закрывается свайпом вниз, тапом по фону
 * или жестом «назад» с предпросмотром. Содержимое прокручивается, только если не влезло.
 */
@Composable
fun Sheet(
    visible: Boolean,
    title: String,
    icon: DuoIcon,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LaneTheme.colors
    AnimatedVisibility(visible, enter = fadeIn(Motion.snappy()), exit = fadeOut(tween(SheetExitMs))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.scrim)
                .then(if (visible) Modifier.clickable(interactionSource = null, indication = null, onClick = onDismiss) else Modifier),
        )
    }
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxSize(),
        enter = slideInVertically(Motion.soft()) { it / 3 } +
            scaleIn(Motion.soft(), initialScale = 0.86f, transformOrigin = TransformOrigin(0.5f, 1f)) +
            fadeIn(Motion.snappy()),
        exit = slideOutVertically(tween(SheetExitMs, easing = SheetExitEasing)) { it } +
            scaleOut(tween(SheetExitMs, easing = SheetExitEasing), targetScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) +
            fadeOut(tween(SheetExitMs - 120, delayMillis = 120)),
    ) {
        var drag by remember { mutableFloatStateOf(0f) }
        var backProgress by remember { mutableFloatStateOf(0f) }
        val scope = rememberCoroutineScope()
        val dismissDistance = with(LocalDensity.current) { 110.dp.toPx() }
        val flingDistance = with(LocalDensity.current) { 28.dp.toPx() }
        val currentDismiss by rememberUpdatedState(onDismiss)

        fun settle(velocity: Float) {
            if (drag > dismissDistance || (velocity > 1600f && drag > flingDistance)) {
                currentDismiss()
            } else {
                scope.launch { animate(drag, 0f, animationSpec = Motion.bouncy()) { v, _ -> drag = v } }
            }
        }

        // Пока содержимое не у верха — оно прокручивается, дальше жест тянет весь лист.
        val nestedScroll = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y < 0f && drag > 0f) {
                        val used = maxOf(available.y, -drag)
                        drag += used
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y > 0f && source == NestedScrollSource.UserInput) {
                        drag += available.y
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (drag > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        PredictiveBackHandler(enabled = visible) { events ->
            try {
                events.collect { backProgress = it.progress }
                onDismiss()
            } catch (e: CancellationException) {
                backProgress = 0f
                throw e
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            val maxSheetHeight = maxHeight - 12.dp
            Column(
                Modifier
                    .padding(horizontal = 8.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
                    .graphicsLayer {
                        translationY = drag
                        val s = 1f - backProgress * 0.08f
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .heightIn(max = maxSheetHeight)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(Shapes.Sheet)
                    .background(colors.sheet)
                    .border(1.dp, colors.glassStroke, Shapes.Sheet)
                    .then(
                        if (visible) Modifier.clickable(interactionSource = null, indication = null) { } else Modifier,
                    )
                    .nestedScroll(nestedScroll)
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragEnd = { settle(tracker.calculateVelocity().y) },
                            onDragCancel = { settle(0f) },
                        ) { change, dy ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                            drag = (drag + dy).coerceAtLeast(0f)
                        }
                    },
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(width = 40.dp, height = 5.dp)
                            .background(colors.textTertiary.copy(alpha = 0.5f), RoundedCornerShape(50)),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DuoIcon(icon, colors.textPrimary, accent = colors.accent.copy(alpha = 0.55f), size = 26.dp)
                    Text(title, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}
