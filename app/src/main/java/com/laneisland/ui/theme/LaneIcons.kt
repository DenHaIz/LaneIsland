package com.laneisland.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Минималистичный набор иконок: линейные (толщина 2) и залитые для кнопок плеера. */
object LaneIcons {
    val Play by lazy { filled("Play", "M8 5.5v13a1 1 0 0 0 1.5 .86l10.5-6.5a1 1 0 0 0 0-1.72L9.5 4.64A1 1 0 0 0 8 5.5z") }
    val Pause by lazy { filled("Pause", "M7 5h3a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM14 5h3a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z") }
    val Next by lazy { filled("Next", "M5 6.3v11.4a1 1 0 0 0 1.55 .83L15 12.83a1 1 0 0 0 0-1.66L6.55 5.47A1 1 0 0 0 5 6.3zM17 5h1.5a.5 .5 0 0 1 .5 .5v13a.5 .5 0 0 1-.5 .5H17a.5 .5 0 0 1-.5-.5v-13A.5 .5 0 0 1 17 5z") }
    val Prev by lazy { filled("Prev", "M19 6.3v11.4a1 1 0 0 1-1.55 .83L9 12.83a1 1 0 0 1 0-1.66l8.45-5.7A1 1 0 0 1 19 6.3zM7 5H5.5a.5 .5 0 0 0-.5 .5v13a.5 .5 0 0 0 .5 .5H7a.5 .5 0 0 0 .5-.5v-13A.5 .5 0 0 0 7 5z") }
    val Note by lazy { stroked("Note", "M9 18V6l10-2v12M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0zM19 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0z") }
    val ArrowRight by lazy { stroked("ArrowRight", "M5 12h14M13 6l6 6-6 6") }

    private fun filled(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black))
            .build()

    private fun stroked(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}
