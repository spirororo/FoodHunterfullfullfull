package com.example.foodhunter.ui

import androidx.compose.ui.graphics.Color

/** Палитра, из которой можно выбрать цвет аватара профиля или коллекции. */
object AvatarColors {
    val palette = listOf(
        "#FFB74D", // amber
        "#81C784", // green
        "#64B5F6", // blue
        "#BA68C8", // purple
        "#E57373", // red
        "#4DB6AC", // teal
        "#A1887F", // brown
        "#7986CB"  // indigo
    )

    fun parseHex(hex: String): Color =
        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrElse { Color(0xFFFFB74D) }

    fun default(): String = palette.first()
}
