package com.laneisland.bridge

import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

/** Подготовка обложек: программный битмап разумного размера и дешёвый «отпечаток» для сравнения. */
object Artwork {
    /** Для системной сессии: крупнее не нужно, а большой битмап может не пролезть через binder. */
    const val SESSION_MAX = 720

    /** Для экрана приложения. */
    const val UI_MAX = 256

    /** Аппаратные битмапы нельзя ни масштабировать, ни читать по пикселям — переводим в обычные. */
    fun software(bitmap: Bitmap): Bitmap =
        if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap else bitmap

    fun fit(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val k = maxSide.toFloat() / longest
        return bitmap.scale((bitmap.width * k).roundToInt().coerceAtLeast(1), (bitmap.height * k).roundToInt().coerceAtLeast(1))
    }

    /**
     * Отпечаток по сетке 8×8 пикселей. Источник присылает обложку заново при каждом изменении
     * метаданных (новый объект), поэтому сравнивать ссылки бесполезно, а полный хеш — дорого.
     */
    fun fingerprint(bitmap: Bitmap): Long {
        var h = 31L * bitmap.width + bitmap.height
        if (bitmap.config == Bitmap.Config.HARDWARE) return h
        val stepX = (bitmap.width / 8).coerceAtLeast(1)
        val stepY = (bitmap.height / 8).coerceAtLeast(1)
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                h = h * 31 + bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return h
    }
}
