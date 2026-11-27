package com.laneisland.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.laneisland.ui.glass.FrostedCard
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion
import com.laneisland.ui.theme.Shapes
import kotlin.math.abs
import kotlin.math.roundToInt

/** Карточка-секция с подписью заглавными буквами. */
@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FrostedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = LaneTheme.colors.textSecondary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            content()
        }
    }
}

enum class Readiness { Ok, Needed, Optional }

/** Строка готовности: цветная точка, текст и — пока не готово — одна кнопка действия. */
@Composable
fun StatusRow(title: String, status: String, readiness: Readiness, action: String?, onAction: () -> Unit) {
    val colors = LaneTheme.colors
    val dot by animateColorAsState(
        when (readiness) {
            Readiness.Ok -> colors.success
            Readiness.Needed -> colors.warning
            Readiness.Optional -> colors.textTertiary
        },
        Motion.snappy(),
        label = "dot",
    )
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(dot, Shapes.Pill))
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.balanced(), color = colors.textPrimary, maxLines = 2)
            Text(status, style = MaterialTheme.typography.labelMedium.balanced(), color = colors.textSecondary)
        }
        if (readiness != Readiness.Ok && action != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .bouncyClickable(glowColor = colors.accent, glowShape = Shapes.Pill, onClick = onAction)
                    .clip(Shapes.Pill)
                    .background(colors.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Строка с переключателем: капля-бегунок перетекает пружиной. */
@Composable
fun ToggleRow(title: String, status: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LaneTheme.colors
    val track by animateColorAsState(if (checked) colors.accent else colors.chip, Motion.snappy(), label = "track")
    val dot by animateColorAsState(if (checked) colors.accent else colors.textTertiary, Motion.snappy(), label = "dot")
    val knob by animateFloatAsState(if (checked) 1f else 0f, Motion.bouncy(), label = "knob")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 4.dp)
            .bouncyClickable(pressedScale = 0.98f, role = Role.Switch) { onChange(!checked) }
            .semantics(mergeDescendants = true) { toggleableState = ToggleableState(checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(dot, Shapes.Pill))
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.balanced(), color = colors.textPrimary, maxLines = 2)
            Text(status, style = MaterialTheme.typography.labelMedium.balanced(), color = colors.textSecondary)
        }
        Box(
            Modifier
                .padding(start = 12.dp)
                .size(width = 52.dp, height = 32.dp)
                .clip(Shapes.Pill)
                .background(track)
                .padding(3.dp),
        ) {
            Box(
                Modifier
                    .offset { IntOffset((20.dp.toPx() * knob).roundToInt(), 0) }
                    .size(26.dp)
                    .graphicsLayer {
                        // Бегунок слегка растягивается в движении — как капля.
                        scaleX = 1f + 0.25f * (1f - abs(knob * 2f - 1f))
                    }
                    .background(Color.White, CircleShape),
            )
        }
    }
}

/** Строка с выбором одного из вариантов: «пилюли» в ряд, выбранная подсвечена акцентом. */
@Composable
fun <T> ChoiceRow(title: String, status: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val colors = LaneTheme.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(colors.accent, Shapes.Pill))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.balanced(), color = colors.textPrimary, maxLines = 2)
                Text(status, style = MaterialTheme.typography.labelMedium.balanced(), color = colors.textSecondary)
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(Modifier.fillMaxWidth().padding(start = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                val active = value == selected
                val bg by animateColorAsState(if (active) colors.accent else colors.chip, Motion.snappy(), label = "chip")
                val fg by animateColorAsState(if (active) Color.White else colors.textPrimary, Motion.snappy(), label = "chipText")
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .bouncyClickable(pressedScale = 0.92f, role = Role.RadioButton) { onSelect(value) }
                        .clip(Shapes.Pill)
                        .background(bg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
                }
            }
        }
    }
}
