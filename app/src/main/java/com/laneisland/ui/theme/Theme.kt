package com.laneisland.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Фирменные цвета — те же, что в логотипе. */
object Brand {
    /** Чёрный «остров». */
    val Island = Color(0xFF0A0A0E)
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF2EC5FF)
    val Pink = Color(0xFFFF5C8A)
    val Green = Color(0xFF2BB673)
}

@Immutable
data class LaneColors(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val glassTint: Color,
    val glassStroke: Color,
    val success: Color,
    val warning: Color,
    val chip: Color,
    val island: Color = Brand.Island,
    /** Кромка острова: на тёмном фоне иначе чёрная пилюля сливается с ним. */
    val islandRim: Color,
    /** Затемнение под листом. */
    val scrim: Color = Color.Black.copy(alpha = 0.5f),
    /** Фон листа: почти непрозрачный, чтобы текст читался поверх любого фона. */
    val sheet: Color = Color(0xFF15161F).copy(alpha = 0.97f),
    val ambient: List<Color> = listOf(Brand.Violet, Brand.Cyan, Brand.Pink),
)

private val DarkColors = LaneColors(
    isDark = true,
    background = Color(0xFF0B0C14),
    card = Color(0xFF1B1C2A).copy(alpha = 0.74f),
    cardBorder = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFF2F2F8),
    textSecondary = Color(0xFFA5A6BC),
    textTertiary = Color(0xFF6F7088),
    accent = Color(0xFF9B85FF),
    glassTint = Color(0xFF1B1C2A).copy(alpha = 0.35f),
    glassStroke = Color.White.copy(alpha = 0.14f),
    success = Color(0xFF3CCB86),
    warning = Color(0xFFFFB35C),
    chip = Color.White.copy(alpha = 0.08f),
    islandRim = Color.White.copy(alpha = 0.12f),
)

object Shapes {
    val Card = RoundedCornerShape(24.dp)
    val Panel = RoundedCornerShape(32.dp)
    val Pill = RoundedCornerShape(percent = 50)
    val Chip = RoundedCornerShape(16.dp)
    val Tile = RoundedCornerShape(22.dp)
    val Sheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 28.dp, bottomEnd = 28.dp)
}

private val LocalLaneColors = staticCompositionLocalOf { DarkColors }

object LaneTheme {
    val colors: LaneColors
        @Composable @ReadOnlyComposable get() = LocalLaneColors.current
}

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
)

/** Только тёмная тема: чёрный остров на тёмном фоне — как в самой OriginOS. */
@Composable
fun LaneTheme(content: @Composable () -> Unit) {
    val colors = DarkColors
    val scheme = darkColorScheme(
        primary = colors.accent,
        secondary = Brand.Cyan,
        tertiary = Brand.Pink,
        background = colors.background,
        surface = Color(0xFF14151F),
        onSurface = colors.textPrimary,
        onBackground = colors.textPrimary,
    )
    CompositionLocalProvider(LocalLaneColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}
