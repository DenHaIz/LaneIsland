package com.laneisland.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak

/** Стиль для заголовков в 2 строки: строки выравниваются по длине, слова не рвутся. */
fun TextStyle.balanced(): TextStyle = copy(lineBreak = LineBreak.Heading)
