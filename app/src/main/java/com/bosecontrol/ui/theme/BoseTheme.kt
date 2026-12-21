package com.bosecontrol.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/**
 * Samsung One UI 7 + Material You Minimal design tokens.
 * - Light canvas: #F2F3F7, elevated cards: #FFFFFF, Samsung Blue fallback: #0381FE
 * - Dark canvas: #08090C, elevated cards: #1A1C22, Samsung Blue dark fallback: #59A9FF
 * - Android 12+: Uses Material You dynamic accent tokens while preserving crisp One UI tonal depth.
 */
object OneUiTokens {
    val LightCanvas = Color(0xFFF2F3F7)
    val LightCard = Color(0xFFFFFFFF)
    val LightSubtleSurface = Color(0xFFE7E9F0)
    val LightDivider = Color(0xFFE3E6EE)
    val LightTextPrimary = Color(0xFF0E1116)
    val LightTextSecondary = Color(0xFF5D6472)

    val DarkCanvas = Color(0xFF08090C)
    val DarkCard = Color(0xFF1A1C22)
    val DarkSubtleSurface = Color(0xFF252831)
    val DarkDivider = Color(0xFF2C303B)
    val DarkTextPrimary = Color(0xFFF4F6FA)
    val DarkTextSecondary = Color(0xFF9BA3B4)

    val SamsungBlueLight = Color(0xFF0381FE)
    val SamsungBlueContainerLight = Color(0xFFDCEBFF)
    val SamsungBlueOnContainerLight = Color(0xFF003B78)

    val SamsungBlueDark = Color(0xFF59A9FF)
    val SamsungBlueContainerDark = Color(0xFF13335A)
    val SamsungBlueOnContainerDark = Color(0xFFD6E9FF)

    val ConnectedGreenLight = Color(0xFF16A34A)
    val ConnectedGreenDark = Color(0xFF34D399)

    val HeroCorner = 28.dp
    val GroupCorner = 26.dp
    val TileCorner = 22.dp
    val PillCorner = 18.dp
    val SheetTopCorner = 28.dp
}

private val OneUiDarkScheme = darkColorScheme(
    primary = OneUiTokens.SamsungBlueDark,
    onPrimary = Color(0xFF042244),
    primaryContainer = OneUiTokens.SamsungBlueContainerDark,
    onPrimaryContainer = OneUiTokens.SamsungBlueOnContainerDark,
    secondary = OneUiTokens.ConnectedGreenDark,
    onSecondary = Color(0xFF052E1E),
    secondaryContainer = Color(0xFF0F3B2B),
    onSecondaryContainer = Color(0xFFC8F7E3),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF422006),
    tertiaryContainer = Color(0xFF3A2B0E),
    onTertiaryContainer = Color(0xFFFDE68A),
    background = OneUiTokens.DarkCanvas,
    onBackground = OneUiTokens.DarkTextPrimary,
    surface = OneUiTokens.DarkCard,
    onSurface = OneUiTokens.DarkTextPrimary,
    surfaceVariant = OneUiTokens.DarkSubtleSurface,
    onSurfaceVariant = OneUiTokens.DarkTextSecondary,
    outline = OneUiTokens.DarkDivider,
    outlineVariant = Color(0xFF23262F),
    error = Color(0xFFFF7B7B),
    onError = Color(0xFF470C0C),
    errorContainer = Color(0xFF3E181B),
    onErrorContainer = Color(0xFFFFD8D8)
)

private val OneUiLightScheme = lightColorScheme(
    primary = OneUiTokens.SamsungBlueLight,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = OneUiTokens.SamsungBlueContainerLight,
    onPrimaryContainer = OneUiTokens.SamsungBlueOnContainerLight,
    secondary = OneUiTokens.ConnectedGreenLight,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCFCE7),
    onSecondaryContainer = Color(0xFF14532D),
    tertiary = Color(0xFFD97706),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = OneUiTokens.LightCanvas,
    onBackground = OneUiTokens.LightTextPrimary,
    surface = OneUiTokens.LightCard,
    onSurface = OneUiTokens.LightTextPrimary,
    surfaceVariant = OneUiTokens.LightSubtleSurface,
    onSurfaceVariant = OneUiTokens.LightTextSecondary,
    outline = OneUiTokens.LightDivider,
    outlineVariant = Color(0xFFECEEF4),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun BoseControlTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseScheme = if (darkTheme) OneUiDarkScheme else OneUiLightScheme

    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // Harmonize Material You dynamic accents onto One UI's crisp neutral tonal depth hierarchy
        baseScheme.copy(
            primary = dyn.primary,
            onPrimary = dyn.onPrimary,
            primaryContainer = dyn.primaryContainer,
            onPrimaryContainer = dyn.onPrimaryContainer,
            secondary = dyn.secondary,
            onSecondary = dyn.onSecondary,
            secondaryContainer = dyn.secondaryContainer,
            onSecondaryContainer = dyn.onSecondaryContainer,
            tertiary = dyn.tertiary,
            onTertiary = dyn.onTertiary,
            tertiaryContainer = dyn.tertiaryContainer,
            onTertiaryContainer = dyn.onTertiaryContainer
        )
    } else {
        baseScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
