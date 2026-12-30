package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FinanceColors(
    val income: Color,
    val incomeBg: Color,
    val expense: Color,
    val expenseBg: Color,
    val receivable: Color,
    val receivableBg: Color,
    val payable: Color,
    val payableBg: Color,
    val cardBorder: Color,
    val mutedText: Color,
    val heroStart: Color,
    val heroEnd: Color
)

private val LightFinanceColors = FinanceColors(
    income = IncomeGreenLight,
    incomeBg = IncomeGreenBgLight,
    expense = ExpenseRedLight,
    expenseBg = ExpenseRedBgLight,
    receivable = ReceivableBlueLight,
    receivableBg = ReceivableBlueBgLight,
    payable = PayableAmberLight,
    payableBg = PayableAmberBgLight,
    cardBorder = OutlineVariantLight,
    mutedText = OnSurfaceMutedLight,
    heroStart = Color(0xFF0C5A4A),
    heroEnd = Color(0xFF073A31)
)

private val DarkFinanceColors = FinanceColors(
    income = IncomeGreenDark,
    incomeBg = IncomeGreenBgDark,
    expense = ExpenseRedDark,
    expenseBg = ExpenseRedBgDark,
    receivable = ReceivableBlueDark,
    receivableBg = ReceivableBlueBgDark,
    payable = PayableAmberDark,
    payableBg = PayableAmberBgDark,
    cardBorder = OutlineVariantDark,
    mutedText = OnSurfaceMutedDark,
    heroStart = Color(0xFF0F4C3F),
    heroEnd = Color(0xFF0A2E27)
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = EmeraldOnPrimaryLight,
    primaryContainer = EmeraldPrimaryContainerLight,
    onPrimaryContainer = EmeraldOnPrimaryContainerLight,
    secondary = SlateSecondaryLight,
    onSecondary = SlateOnSecondaryLight,
    secondaryContainer = SlateSecondaryContainerLight,
    onSecondaryContainer = SlateOnSecondaryContainerLight,
    tertiary = GoldTertiaryLight,
    onTertiary = GoldOnTertiaryLight,
    tertiaryContainer = GoldTertiaryContainerLight,
    onTertiaryContainer = GoldOnTertiaryContainerLight,
    background = SurfaceBgLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceCardLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceMutedLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ExpenseRedLight,
    onError = Color.White,
    errorContainer = ExpenseRedBgLight,
    onErrorContainer = Color(0xFF6B1414)
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldOnPrimaryDark,
    primaryContainer = EmeraldPrimaryContainerDark,
    onPrimaryContainer = EmeraldOnPrimaryContainerDark,
    secondary = SlateSecondaryDark,
    onSecondary = SlateOnSecondaryDark,
    secondaryContainer = SlateSecondaryContainerDark,
    onSecondaryContainer = SlateOnSecondaryContainerDark,
    tertiary = GoldTertiaryDark,
    onTertiary = GoldOnTertiaryDark,
    tertiaryContainer = GoldTertiaryContainerDark,
    onTertiaryContainer = GoldOnTertiaryContainerDark,
    background = SurfaceBgDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceCardDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceMutedDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ExpenseRedDark,
    onError = Color(0xFF4F0E0E),
    errorContainer = ExpenseRedBgDark,
    onErrorContainer = Color(0xFFFFDADA)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ExpenseManagerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isHindi: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val financeColors = if (darkTheme) DarkFinanceColors else LightFinanceColors

    CompositionLocalProvider(LocalFinanceColors provides financeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = appTypography(isHindi),
            shapes = AppShapes,
            content = content
        )
    }
}
