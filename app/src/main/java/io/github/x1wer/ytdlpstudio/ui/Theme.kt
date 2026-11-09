package io.github.x1wer.ytdlpstudio.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// A számítógépes változat színvilága (indigó kiemelés, semleges felületek).
private val Light = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E4FD),
    onPrimaryContainer = Color(0xFF221C7A),
    secondary = Color(0xFF5D6574),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EAF0),
    onSecondaryContainer = Color(0xFF151922),
    tertiary = Color(0xFF7C3AED),
    background = Color(0xFFF6F6FB),
    onBackground = Color(0xFF151922),
    surface = Color(0xFFF6F6FB),
    onSurface = Color(0xFF151922),
    surfaceVariant = Color(0xFFEEF0F4),
    onSurfaceVariant = Color(0xFF5D6574),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF1F2F7),
    surfaceContainerHigh = Color(0xFFEBECF2),
    surfaceContainerHighest = Color(0xFFE4E6ED),
    outline = Color(0xFFC9CED6),
    outlineVariant = Color(0xFFE2E5EA),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF7A1414),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9A9CFA),
    onPrimary = Color(0xFF1B1660),
    primaryContainer = Color(0xFF2E3060),
    onPrimaryContainer = Color(0xFFE2E1FF),
    secondary = Color(0xFFA3AAB7),
    onSecondary = Color(0xFF151922),
    secondaryContainer = Color(0xFF2A2F3A),
    onSecondaryContainer = Color(0xFFE9EBF0),
    tertiary = Color(0xFFC4A5FF),
    background = Color(0xFF0F1116),
    onBackground = Color(0xFFE9EBF0),
    surface = Color(0xFF0F1116),
    onSurface = Color(0xFFE9EBF0),
    surfaceVariant = Color(0xFF242934),
    onSurfaceVariant = Color(0xFFA3AAB7),
    surfaceContainerLowest = Color(0xFF0B0D11),
    surfaceContainerLow = Color(0xFF171A21),
    surfaceContainer = Color(0xFF1B1E26),
    surfaceContainerHigh = Color(0xFF20242D),
    surfaceContainerHighest = Color(0xFF262B35),
    outline = Color(0xFF3A414F),
    outlineVariant = Color(0xFF2A2F3A),
    error = Color(0xFFF87171),
    onError = Color(0xFF3A0B0B),
    errorContainer = Color(0xFF3A1D1F),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** Állapotszínek, amelyek a Material-sémában nincsenek (figyelmeztetés, siker). */
@Immutable
data class StatusColors(val warning: Color, val warningContainer: Color, val onWarningContainer: Color, val success: Color)

private val LightStatus = StatusColors(Color(0xFFB45309), Color(0xFFFDF3E1), Color(0xFF5C2A04), Color(0xFF15803D))
private val DarkStatus = StatusColors(Color(0xFFFBBF24), Color(0xFF33280F), Color(0xFFFDE7B0), Color(0xFF4ADE80))

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private val AppTypography = Typography().let { t ->
    t.copy(
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val MonoStyle = TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)

@Composable
fun YtsTheme(theme: String, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}
