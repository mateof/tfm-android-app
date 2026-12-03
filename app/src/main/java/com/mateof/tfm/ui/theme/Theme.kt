package com.mateof.tfm.ui.theme

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Brand: a cool blue with teal and violet accents, on deep navy surfaces.
private val Blue = Color(0xFF5AA9FF)
private val BlueDeep = Color(0xFF1F6FE0)
private val Teal = Color(0xFF3EE0C4)
private val Violet = Color(0xFFB48CFF)

private val DarkColors = darkColorScheme(
    primary = Blue,
    onPrimary = Color(0xFF00213F),
    primaryContainer = Color(0xFF173E66),
    onPrimaryContainer = Color(0xFFD2E6FF),
    secondary = Teal,
    onSecondary = Color(0xFF00302A),
    secondaryContainer = Color(0xFF0D4840),
    onSecondaryContainer = Color(0xFFC2F5EA),
    tertiary = Violet,
    onTertiary = Color(0xFF2A0E5C),
    tertiaryContainer = Color(0xFF3F2A73),
    onTertiaryContainer = Color(0xFFEADDFF),
    background = Color(0xFF0A0E18),
    onBackground = Color(0xFFE4E8F2),
    surface = Color(0xFF0A0E18),
    onSurface = Color(0xFFE4E8F2),
    surfaceVariant = Color(0xFF1B2333),
    onSurfaceVariant = Color(0xFFA8B2C6),
    surfaceContainerLowest = Color(0xFF070A12),
    surfaceContainerLow = Color(0xFF0F1421),
    surfaceContainer = Color(0xFF131A29),
    surfaceContainerHigh = Color(0xFF182032),
    surfaceContainerHighest = Color(0xFF1E283C),
    surfaceBright = Color(0xFF283248),
    inverseSurface = Color(0xFFE4E8F2),
    inverseOnSurface = Color(0xFF151B28),
    outline = Color(0xFF3F4A61),
    outlineVariant = Color(0xFF283146),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF400010)
)

private val LightColors = lightColorScheme(
    primary = BlueDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6FF),
    onPrimaryContainer = Color(0xFF001B3A),
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB6EDE3),
    onSecondaryContainer = Color(0xFF00251F),
    tertiary = Color(0xFF6B4FBF),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEADDFF),
    onTertiaryContainer = Color(0xFF22005D),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF151A23),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF151A23),
    surfaceVariant = Color(0xFFE2E8F2),
    onSurfaceVariant = Color(0xFF444D5E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F4FA),
    surfaceContainer = Color(0xFFEBEFF6),
    surfaceContainerHigh = Color(0xFFE5EAF2),
    surfaceContainerHighest = Color(0xFFDFE5EE),
    outline = Color(0xFF737D91),
    outlineVariant = Color(0xFFC5CCD9),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * Colours that mean something (file kinds, transfer states). They stay out of
 * the [androidx.compose.material3.ColorScheme] so dynamic colour cannot turn
 * them into the same grey.
 */
@Immutable
data class TfmColors(
    val audio: Color = Teal,
    val video: Color = Blue,
    val photo: Color = Violet,
    val archive: Color = Color(0xFFFF9466),
    val folder: Color = Color(0xFFFFC24D),
    val success: Color = Color(0xFF3DD68C),
    val warning: Color = Color(0xFFFFB547),
    val danger: Color = Color(0xFFFF6B6B),
    val brand: Brush = Brush.linearGradient(listOf(Blue, Teal)),
    val accent: Brush = Brush.linearGradient(listOf(Violet, Blue))
)

val LocalTfmColors = staticCompositionLocalOf { TfmColors() }

object TfmTheme {
    val colors: TfmColors @Composable get() = LocalTfmColors.current

    /** The spring used for press and appear effects all over the app. */
    fun <T> bouncy() = spring<T>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
}

/** User choice of theme, from Settings. */
object ThemeMode {
    const val SYSTEM = "system"
    const val DARK = "dark"
    const val LIGHT = "light"
}

@Composable
fun TfmTheme(
    mode: String = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        else -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val semantic = if (darkTheme) TfmColors() else TfmColors(
        audio = Color(0xFF00897B),
        video = BlueDeep,
        photo = Color(0xFF7A55D6),
        archive = Color(0xFFE0622A),
        folder = Color(0xFFC98A00),
        success = Color(0xFF1E9E5A),
        warning = Color(0xFFC77800),
        danger = Color(0xFFBA1A1A),
        brand = Brush.linearGradient(listOf(BlueDeep, Color(0xFF00897B))),
        accent = Brush.linearGradient(listOf(Color(0xFF7A55D6), BlueDeep))
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalTfmColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
