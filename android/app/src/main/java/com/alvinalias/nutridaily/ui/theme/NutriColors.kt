package com.alvinalias.nutridaily.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Theme-adaptive semantic colors that maintain accessible contrast across both Light and Dark Material 3 surfaces.
 */
object NutriColors {
    @Composable
    fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    @Composable
    fun okColor(): Color = if (isDarkTheme()) Color(0xFF81C784) else Color(0xFF2E7D32)

    @Composable
    fun amberColor(): Color = if (isDarkTheme()) Color(0xFFFFB74D) else Color(0xFFB26A00)

    @Composable
    fun alertColor(): Color = if (isDarkTheme()) Color(0xFFFF8A80) else Color(0xFFC62828)

    @Composable
    fun amberContainer(): Color = if (isDarkTheme()) Color(0xFF4E3400) else Color(0xFFFFF3E0)

    @Composable
    fun alertContainer(): Color = if (isDarkTheme()) Color(0xFF5D1B1B) else Color(0xFFFFEBEE)

    @Composable
    fun starColor(): Color = if (isDarkTheme()) Color(0xFFFFD54F) else Color(0xFFF9A825)

    @Composable
    fun proteinBar(): Color = if (isDarkTheme()) Color(0xFF7FB2F0) else Color(0xFF4A7DBD)

    @Composable
    fun carbsBar(): Color = if (isDarkTheme()) Color(0xFFFFD166) else Color(0xFFC99A3A)

    @Composable
    fun fatBar(): Color = if (isDarkTheme()) Color(0xFFDF8ACA) else Color(0xFFB56AA2)

    @Composable
    fun fiberBar(): Color = if (isDarkTheme()) Color(0xFF8FD16A) else Color(0xFF6A9E48)

    @Composable
    fun sodiumBar(): Color = if (isDarkTheme()) Color(0xFFC4B293) else Color(0xFF8A7A5C)
}
