package com.incometracker.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

object AppColors {
    val TextPrimary = Color(0xFF111827)
    val TextSecondary = Color(0xFF334155)
    val Background = Color(0xFFF5F7F6)
    val Card = Color.White
    val Panel = Color(0xFFF6F9F8)
    val Border = Color(0xFFE2E8E5)
    val Emerald = Color(0xFF0B6E4F)
    val EmeraldDark = Color(0xFF07543C)
    val Mint = Color(0xFFE8F8F1)
    val MintStrong = Color(0xFFC9EEDD)
    val Gold = Color(0xFFF59E0B)
    val Orange = Color(0xFFD97706)
    val RestText = Color(0xFFB45309)
    val RestTint = Color(0xFFFFF3E4)
    val AmberTint = Color(0xFFFEF3C7)
    val AmberBorder = Color(0xFFF5D06B)
    val AmberText = Color(0xFF854D0E)
    val Danger = Color(0xFFB91C1C)
}

private val colorScheme = lightColorScheme(
    primary = AppColors.Emerald,
    onPrimary = Color.White,
    primaryContainer = AppColors.MintStrong,
    onPrimaryContainer = AppColors.EmeraldDark,
    secondary = AppColors.Emerald,
    onSecondary = Color.White,
    secondaryContainer = AppColors.Mint,
    onSecondaryContainer = AppColors.EmeraldDark,
    tertiary = AppColors.Emerald,
    tertiaryContainer = AppColors.MintStrong,
    onTertiaryContainer = AppColors.EmeraldDark,
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = Color.White,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.Panel,
    onSurfaceVariant = AppColors.TextSecondary,
    surfaceTint = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = AppColors.Panel,
    outline = Color(0xFF94A3B8),
    outlineVariant = AppColors.Border,
    error = AppColors.Danger,
)

/** Material defaults with nothing lighter than Medium. */
private val typography = Typography().run {
    fun TextStyle.medium() = copy(fontWeight = FontWeight.Medium)
    fun TextStyle.semiBold() = copy(fontWeight = FontWeight.SemiBold)
    Typography(
        displayLarge = displayLarge.semiBold(),
        displayMedium = displayMedium.semiBold(),
        displaySmall = displaySmall.semiBold(),
        headlineLarge = headlineLarge.semiBold(),
        headlineMedium = headlineMedium.semiBold(),
        headlineSmall = headlineSmall.semiBold(),
        titleLarge = titleLarge.semiBold(),
        titleMedium = titleMedium.semiBold(),
        titleSmall = titleSmall.semiBold(),
        bodyLarge = bodyLarge.medium(),
        bodyMedium = bodyMedium.medium(),
        bodySmall = bodySmall.medium(),
        labelLarge = labelLarge.semiBold(),
        labelMedium = labelMedium.semiBold(),
        labelSmall = labelSmall.semiBold(),
    )
}

@Composable
fun IncomeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colorScheme, typography = typography, content = content)
}
