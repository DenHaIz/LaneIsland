package com.laneisland.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.laneisland.ui.theme.DuoIcon
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion
import com.laneisland.ui.theme.Shapes
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Readiness { Ok, Needed, Optional }

/** Цвет подложки иконки по готовности: зелёная — готово, янтарная — нужно, акцентная — по желанию. */
@Composable
fun readinessColor(readiness: Readiness): Color {
    val colors = LaneTheme.colors
    return when (readiness) {
        Readiness.Ok -> colors.success
        Readiness.Needed -> colors.warning
        Readiness.Optional -> colors.accent
    }
}

/**
 * Плитка-переключатель: иконка, название и состояние одной строкой. Включённая подсвечена
 * акцентом. Вся плитка — одна большая цель для пальца.
 */
@Composable
fun ToggleTile(
    icon: DuoIcon,
    title: String,
    state: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val colors = LaneTheme.colors
    val haptics = LocalHapticFeedback.current
    val bg by animateColorAsState(if (checked) colors.accent.copy(alpha = 0.22f) else colors.card, Motion.snappy(), label = "tileBg")
    val rim by animateColorAsState(if (checked) colors.accent.copy(alpha = 0.55f) else colors.cardBorder, Motion.snappy(), label = "tileRim")
    val fill by animateColorAsState(if (checked) colors.accent else colors.textTertiary.copy(alpha = 0.45f), Motion.snappy(), label = "tileFill")
    val line by animateColorAsState(if (checked) colors.textPrimary else colors.textSecondary, Motion.snappy(), label = "tileLine")
    Column(
        modifier
            .heightIn(min = 84.dp)
            .bouncyClickable(pressedScale = 0.95f, enabled = enabled, role = Role.Switch, glowColor = colors.accent, glowShape = Shapes.Tile) {
                haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onChange(!checked)
            }
            .clip(Shapes.Tile)
            .background(bg)
            .border(1.dp, rim, Shapes.Tile)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { toggleableState = ToggleableState(checked) },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DuoIcon(icon, line, accent = fill, size = 26.dp)
            Spacer(Modifier.weight(1f))
            Switchlet(checked)
        }
        Text(title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(state, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Маленький индикатор-«капля» в углу плитки: видно состояние, не читая текст. */
@Composable
private fun Switchlet(checked: Boolean) {
    val colors = LaneTheme.colors
    val knob by animateFloatAsState(if (checked) 1f else 0f, Motion.bouncy(), label = "knob")
    val track by animateColorAsState(if (checked) colors.accent else colors.chip, Motion.snappy(), label = "track")
    Box(
        Modifier
            .size(width = 30.dp, height = 18.dp)
            .clip(Shapes.Pill)
            .background(track)
            .drawBehind {
                val r = size.height / 2 - 2.dp.toPx()
                val x = r + 2.dp.toPx() + (size.width - 2 * (r + 2.dp.toPx())) * knob
                drawCircle(Color.White, r, Offset(x, size.height / 2))
            },
    )
}

/**
 * «Жидкий» сегментированный выбор (из Woody): капля под выбранным значением перетекает,
 * растягиваясь в движении. Используется как ступенчатый слайдер.
 */
@Composable
fun <T> LiquidSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
) {
    val colors = LaneTheme.colors
    val haptics = LocalHapticFeedback.current
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val lead = animateFloatAsState(index.toFloat(), Motion.leading(), label = "lead")
    val lag = animateFloatAsState(index.toFloat(), Motion.lagging(), label = "lag")
    val count = options.size
    Row(
        modifier
            .height(height)
            .clip(Shapes.Pill)
            .background(colors.chip)
            .drawBehind {
                val inset = 3.dp.toPx()
                val cell = size.width / count
                val a = lead.value
                val b = lag.value
                val left = min(a, b) * cell + inset
                val right = (max(a, b) + 1f) * cell - inset
                val h = size.height - inset * 2
                val stretch = ((right - left) / (cell - inset * 2) - 1f).coerceIn(0f, 2f)
                val squeeze = h * 0.08f * stretch
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(left, inset + squeeze / 2),
                    size = Size(right - left, h - squeeze),
                    cornerRadius = CornerRadius((h - squeeze) / 2),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { i, (value, label) ->
            val active = i == index
            val fg by animateColorAsState(if (active) Color.White else colors.textSecondary, Motion.snappy(), label = "segText")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(interactionSource = null, indication = null, role = Role.Tab) {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(value)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
            }
        }
    }
}

/**
 * Ползунок значения 0..[max] во всю ширину: тянуть или тапнуть. Значение уходит в [onChange]
 * на каждом шаге — громкость магнитолы меняется прямо под пальцем.
 */
@Composable
fun ValueSlider(
    icon: DuoIcon,
    value: Int,
    max: Int,
    label: String,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    val colors = LaneTheme.colors
    val haptics = LocalHapticFeedback.current
    // Пока палец на ползунке, показываем своё значение, а не эхо от магнитолы.
    var dragging by remember { mutableIntStateOf(-1) }
    val shown = if (dragging >= 0) dragging else value.coerceIn(0, max)
    val fraction by animateFloatAsState(if (max > 0) shown / max.toFloat() else 0f, Motion.snappy(), label = "slider")
    val onChangeNow by rememberUpdatedState(onChange)
    val maxNow by rememberUpdatedState(max)

    fun at(x: Float, width: Int): Int = ((x / width).coerceIn(0f, 1f) * maxNow).roundToInt()
    fun set(v: Int) {
        if (v != dragging) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            dragging = v
            onChangeNow(v)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(Shapes.Pill)
            .background(colors.chip)
            .drawBehind {
                val w = size.width * fraction
                if (w > 0f) drawRoundRect(colors.accent.copy(alpha = 0.85f), size = Size(max(w, size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
            }
            .pointerInputs(
                onPosition = { x, w -> set(at(x, w)) },
                onEnd = { dragging = -1 },
            )
            .semantics {
                contentDescription = label
                stateDescription = "$shown / $max"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            DuoIcon(icon, Color.White, accent = Color.White.copy(alpha = 0.35f), size = 22.dp)
            Spacer(Modifier.size(10.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
            Text("$shown", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
        }
    }
}

private fun Modifier.pointerInputs(onPosition: (Float, Int) -> Unit, onEnd: () -> Unit): Modifier = this
    .then(
        Modifier.pointerInput(Unit) {
            detectTapGestures(onPress = { offset ->
                onPosition(offset.x, size.width)
                tryAwaitRelease()
                onEnd()
            })
        },
    )
    .then(
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = onEnd,
                onDragCancel = onEnd,
            ) { change, _ ->
                change.consume()
                onPosition(change.position.x, size.width)
            }
        },
    )

/**
 * Строка в листе: иконка с подложкой цвета готовности, текст и одна кнопка действия, пока не готово.
 */
@Composable
fun ActionRow(
    icon: DuoIcon,
    title: String,
    status: String,
    readiness: Readiness,
    action: String?,
    onAction: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LaneTheme.colors
    val fill by animateColorAsState(readinessColor(readiness), Motion.snappy(), label = "rowFill")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Shapes.Chip)
            .background(colors.card)
            .heightIn(min = 60.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DuoIcon(icon, colors.textPrimary, accent = fill.copy(alpha = 0.6f), size = 26.dp)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.balanced(), color = colors.textPrimary, maxLines = 2)
            Text(status, style = MaterialTheme.typography.labelMedium.balanced(), color = colors.textSecondary)
        }
        if (trailing != null) {
            trailing()
        } else if (readiness != Readiness.Ok && action != null) {
            PillButton(action, onClick = onAction, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Небольшая кнопка-пилюля с акцентным текстом. */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val colors = LaneTheme.colors
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (filled) Color.White else colors.accent,
        maxLines = 1,
        modifier = modifier
            .bouncyClickable(glowColor = colors.accent, glowShape = Shapes.Pill, onClick = onClick)
            .clip(Shapes.Pill)
            .background(if (filled) colors.accent else colors.accent.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Круглая кнопка-иконка: включённая — с акцентной подложкой. */
@Composable
fun IconToggle(icon: DuoIcon, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LaneTheme.colors
    val bg by animateColorAsState(if (checked) colors.accent.copy(alpha = 0.22f) else Color.Transparent, Motion.snappy(), label = "iconBg")
    Box(
        Modifier
            .size(44.dp)
            .bouncyClickable(pressedScale = 0.88f, role = Role.Switch) { onChange(!checked) }
            .clip(Shapes.Pill)
            .background(bg)
            .semantics {
                contentDescription = description
                toggleableState = ToggleableState(checked)
            },
        contentAlignment = Alignment.Center,
    ) {
        DuoIcon(
            icon,
            if (checked) colors.textPrimary else colors.textTertiary,
            accent = if (checked) colors.accent else colors.textTertiary.copy(alpha = 0.3f),
            size = 22.dp,
        )
    }
}
