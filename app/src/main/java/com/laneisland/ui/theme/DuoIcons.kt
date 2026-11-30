package com.laneisland.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Двухцветная иконка в сетке 24×24: залитая подложка [back] цвета акцента и контур [line]
 * основного цвета поверх. Все иконки приложения рисуются одинаково — одна толщина линии,
 * скруглённые концы, подложка всегда под смысловой частью.
 */
@Immutable
class DuoIcon internal constructor(val name: String, internal val back: String, internal val line: String)

object DuoIcons {
    val Bell = DuoIcon(
        "Bell",
        "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z",
        "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15zM10 20.5a2 2 0 0 0 4 0",
    )
    val Battery = DuoIcon(
        "Battery",
        "M6 9.5h8v5H6z",
        "M5 7h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2zM21.5 10.5v3",
    )
    val Eye = DuoIcon(
        "Eye",
        "M2.5 12c2.2-4 5.6-6 9.5-6s7.3 2 9.5 6c-2.2 4-5.6 6-9.5 6s-7.3-2-9.5-6z",
        "M2.5 12c2.2-4 5.6-6 9.5-6s7.3 2 9.5 6c-2.2 4-5.6 6-9.5 6s-7.3-2-9.5-6zM12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z",
    )
    val Power = DuoIcon(
        "Power",
        "M12 4a8 8 0 1 0 0.01 0z",
        "M12 3v8M7.5 6.2a7 7 0 1 0 9 0",
    )
    val Note = DuoIcon(
        "Note",
        "M6 15a3 3 0 1 0 0.01 0zM16 13a3 3 0 1 0 0.01 0z",
        "M9 18V6l10-2v12M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0zM19 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
    )
    val Apps = DuoIcon(
        "Apps",
        "M6 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM15 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z",
        "M6 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z" +
            "M15 4h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z" +
            "M6 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z" +
            "M15 13h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z",
    )
    val PauseCircle = DuoIcon(
        "PauseCircle",
        "M12 3a9 9 0 1 0 0.01 0z",
        "M12 3a9 9 0 1 0 0.01 0zM10 9v6M14 9v6",
    )
    val Anchor = DuoIcon(
        "Anchor",
        "M5 13a7 7 0 0 0 14 0z",
        "M12 3a2.5 2.5 0 1 0 0.01 0zM12 8v13M5 13a7 7 0 0 0 14 0M8.5 11h7",
    )
    val Phone = DuoIcon(
        "Phone",
        "M5 4h3l2 5-2.5 1.5a11 11 0 0 0 6 6L15 14l5 2v3a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z",
        "M5 4h3l2 5-2.5 1.5a11 11 0 0 0 6 6L15 14l5 2v3a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z",
    )
    val Timer = DuoIcon(
        "Timer",
        "M12 6a7.5 7.5 0 1 0 0.01 0z",
        "M12 6a7.5 7.5 0 1 0 0.01 0zM12 10v3.5l2.5 1.5M10 2.5h4",
    )
    val Car = DuoIcon(
        "Car",
        "M4 11h16a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z",
        "M5 11l1.6-4.2A2 2 0 0 1 8.5 5.5h7a2 2 0 0 1 1.9 1.3L19 11M4 11h16a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1zM6 17v2M18 17v2M7 14h1M16 14h1",
    )
    val Pin = DuoIcon(
        "Pin",
        "M9 3h6l-1 6 3 3H7l3-3z",
        "M9 3h6l-1 6 3 3H7l3-3zM12 12v9",
    )
    val Bluetooth = DuoIcon(
        "Bluetooth",
        "M8 2h8a4 4 0 0 1 4 4v12a4 4 0 0 1-4 4H8a4 4 0 0 1-4-4V6a4 4 0 0 1 4-4z",
        "M8 8l8 8-4 3.5V4.5L16 8l-8 8",
    )
    val Auto = DuoIcon(
        "Auto",
        "M12 4a8 8 0 1 0 0.01 0z",
        "M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 3.5v4h-4M10.5 9.5v5l4-2.5z",
    )
    val Share = DuoIcon(
        "Share",
        "M5 13v5a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-5z",
        "M12 3v12M8 7l4-4 4 4M5 13v5a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-5",
    )
    val Shield = DuoIcon(
        "Shield",
        "M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z",
        "M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6zM9 12l2 2 4-4",
    )
    val Warning = DuoIcon(
        "Warning",
        "M10.3 4.2a2 2 0 0 1 3.4 0l7.5 13A2 2 0 0 1 19.5 20h-15a2 2 0 0 1-1.7-2.8z",
        "M10.3 4.2a2 2 0 0 1 3.4 0l7.5 13A2 2 0 0 1 19.5 20h-15a2 2 0 0 1-1.7-2.8zM12 9.5v4M12 17h0.01",
    )
    val Volume = DuoIcon(
        "Volume",
        "M4 9h4l5-4v14l-5-4H4z",
        "M4 9h4l5-4v14l-5-4H4zM16.5 9a4 4 0 0 1 0 6M19 6.5a7.5 7.5 0 0 1 0 11",
    )
    val Layers = DuoIcon(
        "Layers",
        "M12 3l9 5-9 5-9-5z",
        "M12 3l9 5-9 5-9-5zM3 12.5l9 5 9-5M3 16.5l9 5 9-5",
    )
    val Link = DuoIcon(
        "Link",
        "M7 8h3v8H7a4 4 0 0 1 0-8zM14 8h3a4 4 0 0 1 0 8h-3z",
        "M10 8H7a4 4 0 0 0 0 8h3M14 8h3a4 4 0 0 1 0 8h-3M8.5 12h7",
    )
}

/**
 * [color] — контур, [accent] — подложка. По умолчанию подложка — тот же цвет, приглушённый:
 * так иконка остаётся двухцветной и на нейтральных местах.
 */
@Composable
fun DuoIcon(
    icon: DuoIcon,
    color: Color,
    modifier: Modifier = Modifier,
    accent: Color = color.copy(alpha = 0.3f),
    size: Dp = 24.dp,
) {
    val paths = remember(icon) {
        PathParser().parsePathString(icon.back).toPath() to PathParser().parsePathString(icon.line).toPath()
    }
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(paths.first, accent)
            drawPath(paths.second, color, style = stroke)
        }
    }
}
