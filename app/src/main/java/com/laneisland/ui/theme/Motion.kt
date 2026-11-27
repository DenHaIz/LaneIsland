package com.laneisland.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Единые пружины приложения. Все анимации — физические (spring), без жёстких длительностей:
 * так движение естественно подхватывает прерывания жестом.
 */
object Motion {
    /** Плавные перемещения панелей и контента. */
    fun <T> soft(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 320f)

    /** Упругий отклик на касание. */
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.58f, stiffness = 520f)

    /** Быстрые мелкие изменения: цвет, прозрачность. */
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f)

    /** Раскрытие острова: чуть упругое, как у системного. */
    fun <T> island(): SpringSpec<T> = spring(dampingRatio = 0.74f, stiffness = 380f)
}
