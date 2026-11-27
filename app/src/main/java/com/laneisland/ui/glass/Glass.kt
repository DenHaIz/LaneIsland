package com.laneisland.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.laneisland.ui.theme.LaneTheme

/** Матовая карточка для элементов списка: дешевле настоящего стекла и хорошо смотрится поверх фона. */
@Composable
fun FrostedCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    color: Color = LaneTheme.colors.card,
    content: @Composable BoxScope.() -> Unit,
) {
    val border = LaneTheme.colors.cardBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(color)
            .border(1.dp, Brush.verticalGradient(listOf(border, border.copy(alpha = border.alpha * 0.2f))), shape),
        content = content,
    )
}
