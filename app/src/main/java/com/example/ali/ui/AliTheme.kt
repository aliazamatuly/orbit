package com.example.ali.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Единый спокойный тёмный дизайн ALI: один акцентный цвет, ровные карточки без свечения.
 */
enum class Accent(
    val primary: Color = Color(0xFF8AB4F8),
    val onPrimary: Color = Color(0xFF0B2A50),
    val container: Color = Color(0xFF263447),
    val onContainer: Color = Color(0xFFD8E5FF),
    val secondary: Color = Color(0xFFE8B86A),
    val onSecondary: Color = Color(0xFF3A2600),
    val secondaryContainer: Color = Color(0xFF433522),
    val onSecondaryContainer: Color = Color(0xFFFBE6C6),
    val tertiary: Color = Color(0xFF7BCB9A)
) {
    // Один спокойный акцент на всё приложение: вкладки различаются иконками, а не цветом
    Jarvis, Study, Food, Budget
}

object AliColors {
    // Нейтральный графит вместо тёмно-синего: карточки заметно светлее фона, текст почти белый
    val Background = Color(0xFF0F1115)
    val Surface = Color(0xFF1A1D24)
    val Good = Color(0xFF5FD99A)
    val Warn = Color(0xFFFFC46B)
    val Bad = Color(0xFFFF6B6B)
    val Muted = Color(0xFFB9C0CC)
}

fun aliColorScheme(a: Accent): ColorScheme = darkColorScheme(
    primary = a.primary,
    onPrimary = a.onPrimary,
    primaryContainer = a.container,
    onPrimaryContainer = a.onContainer,
    secondary = a.secondary,
    onSecondary = a.onSecondary,
    secondaryContainer = a.secondaryContainer,
    onSecondaryContainer = a.onSecondaryContainer,
    tertiary = a.tertiary,
    background = AliColors.Background,
    onBackground = Color(0xFFF3F5F8),
    surface = AliColors.Surface,
    onSurface = Color(0xFFF3F5F8),
    surfaceVariant = Color(0xFF2A2F3A),
    onSurfaceVariant = AliColors.Muted,
    surfaceContainerLowest = Color(0xFF0B0D10),
    surfaceContainerLow = Color(0xFF171A20),
    surfaceContainer = Color(0xFF1C2028),
    surfaceContainerHigh = Color(0xFF242933),
    surfaceContainerHighest = Color(0xFF2D3340),
    inverseSurface = Color(0xFFE8EBF0),
    inverseOnSurface = Color(0xFF1A1D24),
    outline = Color(0xFF4A5161),
    outlineVariant = Color(0xFF343A46),
    error = AliColors.Bad,
    onError = Color(0xFF3B0008),
    errorContainer = Color(0xFF5C1A1F),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val AppFont = FontFamily.SansSerif

// Табличные цифры: суммы и калории стоят ровно, не «прыгают» по ширине
private const val Tnum = "tnum"

val AliTypography = Typography(
    displayLarge = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 54.sp),
    displayMedium = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp),
    headlineLarge = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    displaySmall = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = AppFont, fontFeatureSettings = Tnum, fontWeight = FontWeight.Medium, fontSize = 11.sp)
)

val AliShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun AliTheme(accent: Accent = Accent.Jarvis, content: @Composable () -> Unit) {
    val scheme = aliColorScheme(accent)
    MaterialTheme(
        colorScheme = scheme,
        typography = AliTypography,
        shapes = AliShapes
    ) {
        // Текст вне Surface по умолчанию чёрный и сливается с тёмным фоном: делаем его светлым везде
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides scheme.onBackground,
            content = content
        )
    }
}
