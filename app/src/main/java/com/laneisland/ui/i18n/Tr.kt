package com.laneisland.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Строка на языке системы: русский и английский варианты стоят рядом, прямо в месте использования.
 * Русский — для русской локали, английский — для всех остальных.
 */
@Composable
@ReadOnlyComposable
fun tr(ru: String, en: String): String =
    if (LocalConfiguration.current.locales[0].language == "ru") ru else en
