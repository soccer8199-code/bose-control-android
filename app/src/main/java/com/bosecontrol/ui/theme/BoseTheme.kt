package com.bosecontrol.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.bosecontrol.bmap.theme.ContrastMath
import com.bosecontrol.bmap.theme.OneUiColorSpec

/**
 * Samsung One UI 7 + Material You Minimal 3-tier design tokens.
 * - Tier 0 Canvas -> Tier 1 Card (+ 1dp border & light shadow) -> Tier 2 Control/Track
 * - Android 12+: Applies Material You dynamic accent ONLY to primary* (with luminance guard),
 *   strictly preserving 3-tier neutral contrast and semantic green/amber/red tones.
 */
object OneUiTokens {
    val LightCanvas = Color(OneUiColorSpec.LIGHT_CANVAS)
    val LightCard = Color(OneUiColorSpec.LIGHT_CARD)
    val LightCardBorder = Color(OneUiColorSpec.LIGHT_CARD_BORDER)
    val LightSubtleSurface = Color(OneUiColorSpec.LIGHT_SUBTLE_SURFACE)
    val LightTrackStrong = Color(OneUiColorSpec.LIGHT_TRACK_STRONG)
    val LightDivider = Color(OneUiColorSpec.LIGHT_DIVIDER)
    val LightControlOutline = Color(OneUiColorSpec.LIGHT_CONTROL_OUTLINE)
    val LightTextPrimary = Color(OneUiColorSpec.LIGHT_TEXT_PRIMARY)
    val LightTextSecondary = Color(OneUiColorSpec.LIGHT_TEXT_SECONDARY)

    val DarkCanvas = Color(OneUiColorSpec.DARK_CANVAS)
    val DarkCard = Color(OneUiColorSpec.DARK_CARD)
    val DarkCardBorder = Color(OneUiColorSpec.DARK_CARD_BORDER)
    val DarkSubtleSurface = Color(OneUiColorSpec.DARK_SUBTLE_SURFACE)
    val DarkTrackStrong = Color(OneUiColorSpec.DARK_TRACK_STRONG)
    val DarkDivider = Color(OneUiColorSpec.DARK_DIVIDER)
    val DarkControlOutline = Color(OneUiColorSpec.DARK_CONTROL_OUTLINE)
    val DarkTextPrimary = Color(OneUiColorSpec.DARK_TEXT_PRIMARY)
    val DarkTextSecondary = Color(OneUiColorSpec.DARK_TEXT_SECONDARY)

    val SamsungBlueLight = Color(OneUiColorSpec.LIGHT_PRIMARY)
    val SamsungBlueContainerLight = Color(OneUiColorSpec.LIGHT_PRIMARY_CONTAINER)
    val SamsungBlueOnContainerLight = Color(OneUiColorSpec.LIGHT_ON_PRIMARY_CONTAINER)

    val SamsungBlueDark = Color(OneUiColorSpec.DARK_PRIMARY)
    val SamsungBlueContainerDark = Color(OneUiColorSpec.DARK_PRIMARY_CONTAINER)
    val SamsungBlueOnContainerDark = Color(OneUiColorSpec.DARK_ON_PRIMARY_CONTAINER)

    val ConnectedGreenLight = Color(OneUiColorSpec.LIGHT_SECONDARY)
    val ConnectedGreenDark = Color(OneUiColorSpec.DARK_SECONDARY)

    val HeroCorner = 28.dp
    val GroupCorner = 26.dp
    val TileCorner = 22.dp
    val PillCorner = 18.dp
    val SheetTopCorner = 28.dp
}

@Immutable
data class OneUiChromeTokens(
    val isDark: Boolean,
    val cardBorder: Color,
    val controlBorder: Color,
    val bottomBarBorder: Color,
    val cardShadowElevation: Dp,
    val tileShadowElevation: Dp,
    val cardShadowColor: Color,
    val trackStrong: Color,
    val chartBackground: Color,
    val chartGridMajor: Color,
    val chartGridMinor: Color
)

private val LightOneUiChrome = OneUiChromeTokens(
    isDark = false,
    cardBorder = OneUiTokens.LightCardBorder,
    controlBorder = OneUiTokens.LightControlOutline,
    bottomBarBorder = OneUiTokens.LightCardBorder,
    cardShadowElevation = 1.5.dp,
    tileShadowElevation = 1.dp,
    cardShadowColor = Color(OneUiColorSpec.LIGHT_SHADOW_TINT),
    trackStrong = OneUiTokens.LightTrackStrong,
    chartBackground = Color(OneUiColorSpec.LIGHT_CHART_BG),
    chartGridMajor = Color(OneUiColorSpec.LIGHT_CHART_GRID_MAJOR),
    chartGridMinor = Color(OneUiColorSpec.LIGHT_CHART_GRID_MINOR)
)

private val DarkOneUiChrome = OneUiChromeTokens(
    isDark = true,
    cardBorder = OneUiTokens.DarkCardBorder,
    controlBorder = OneUiTokens.DarkControlOutline,
    bottomBarBorder = OneUiTokens.DarkCardBorder,
    cardShadowElevation = 0.dp,
    tileShadowElevation = 0.dp,
    cardShadowColor = Color.Transparent,
    trackStrong = OneUiTokens.DarkTrackStrong,
    chartBackground = Color(OneUiColorSpec.DARK_CHART_BG),
    chartGridMajor = Color(OneUiColorSpec.DARK_CHART_GRID_MAJOR),
    chartGridMinor = Color(OneUiColorSpec.DARK_CHART_GRID_MINOR)
)

val LocalOneUiChrome = staticCompositionLocalOf { LightOneUiChrome }

object OneUiTheme {
    val chrome: OneUiChromeTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalOneUiChrome.current
}

private val OneUiDarkScheme = darkColorScheme(
    primary = OneUiTokens.SamsungBlueDark,
    onPrimary = Color(OneUiColorSpec.DARK_ON_PRIMARY),
    primaryContainer = OneUiTokens.SamsungBlueContainerDark,
    onPrimaryContainer = OneUiTokens.SamsungBlueOnContainerDark,
    secondary = OneUiTokens.ConnectedGreenDark,
    onSecondary = Color(OneUiColorSpec.DARK_ON_SECONDARY),
    secondaryContainer = Color(OneUiColorSpec.DARK_SECONDARY_CONTAINER),
    onSecondaryContainer = Color(OneUiColorSpec.DARK_ON_SECONDARY_CONTAINER),
    tertiary = Color(OneUiColorSpec.DARK_TERTIARY),
    onTertiary = Color(OneUiColorSpec.DARK_ON_TERTIARY),
    tertiaryContainer = Color(OneUiColorSpec.DARK_TERTIARY_CONTAINER),
    onTertiaryContainer = Color(OneUiColorSpec.DARK_ON_TERTIARY_CONTAINER),
    background = OneUiTokens.DarkCanvas,
    onBackground = OneUiTokens.DarkTextPrimary,
    surface = OneUiTokens.DarkCard,
    onSurface = OneUiTokens.DarkTextPrimary,
    surfaceVariant = OneUiTokens.DarkSubtleSurface,
    onSurfaceVariant = OneUiTokens.DarkTextSecondary,
    surfaceContainerLowest = OneUiTokens.DarkCanvas,
    surfaceContainerLow = OneUiTokens.DarkCard,
    surfaceContainer = OneUiTokens.DarkSubtleSurface,
    surfaceContainerHigh = OneUiTokens.DarkSubtleSurface,
    surfaceContainerHighest = OneUiTokens.DarkTrackStrong,
    outline = OneUiTokens.DarkControlOutline,
    outlineVariant = OneUiTokens.DarkDivider,
    error = Color(OneUiColorSpec.DARK_ERROR),
    onError = Color(OneUiColorSpec.DARK_ON_ERROR),
    errorContainer = Color(OneUiColorSpec.DARK_ERROR_CONTAINER),
    onErrorContainer = Color(OneUiColorSpec.DARK_ON_ERROR_CONTAINER)
)

private val OneUiLightScheme = lightColorScheme(
    primary = OneUiTokens.SamsungBlueLight,
    onPrimary = Color(OneUiColorSpec.LIGHT_ON_PRIMARY),
    primaryContainer = OneUiTokens.SamsungBlueContainerLight,
    onPrimaryContainer = OneUiTokens.SamsungBlueOnContainerLight,
    secondary = OneUiTokens.ConnectedGreenLight,
    onSecondary = Color(OneUiColorSpec.LIGHT_ON_SECONDARY),
    secondaryContainer = Color(OneUiColorSpec.LIGHT_SECONDARY_CONTAINER),
    onSecondaryContainer = Color(OneUiColorSpec.LIGHT_ON_SECONDARY_CONTAINER),
    tertiary = Color(OneUiColorSpec.LIGHT_TERTIARY),
    onTertiary = Color(OneUiColorSpec.LIGHT_ON_TERTIARY),
    tertiaryContainer = Color(OneUiColorSpec.LIGHT_TERTIARY_CONTAINER),
    onTertiaryContainer = Color(OneUiColorSpec.LIGHT_ON_TERTIARY_CONTAINER),
    background = OneUiTokens.LightCanvas,
    onBackground = OneUiTokens.LightTextPrimary,
    surface = OneUiTokens.LightCard,
    onSurface = OneUiTokens.LightTextPrimary,
    surfaceVariant = OneUiTokens.LightSubtleSurface,
    onSurfaceVariant = OneUiTokens.LightTextSecondary,
    surfaceContainerLowest = OneUiTokens.LightCard,
    surfaceContainerLow = OneUiTokens.LightCanvas,
    surfaceContainer = OneUiTokens.LightSubtleSurface,
    surfaceContainerHigh = OneUiTokens.LightSubtleSurface,
    surfaceContainerHighest = OneUiTokens.LightTrackStrong,
    outline = OneUiTokens.LightControlOutline,
    outlineVariant = OneUiTokens.LightDivider,
    error = Color(OneUiColorSpec.LIGHT_ERROR),
    onError = Color(OneUiColorSpec.LIGHT_ON_ERROR),
    errorContainer = Color(OneUiColorSpec.LIGHT_ERROR_CONTAINER),
    onErrorContainer = Color(OneUiColorSpec.LIGHT_ON_ERROR_CONTAINER)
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
    val chromeTokens = if (darkTheme) DarkOneUiChrome else LightOneUiChrome

    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        val safePrimaryContainerArgb = ContrastMath.harmonizePrimaryContainer(
            candidateArgb = dyn.primaryContainer.toArgb().toLong() and 0xFFFFFFFFL,
            primaryArgb = dyn.primary.toArgb().toLong() and 0xFFFFFFFFL,
            fallbackArgb = baseScheme.primaryContainer.toArgb().toLong() and 0xFFFFFFFFL,
            darkTheme = darkTheme
        )
        // Extract ONLY dynamic primary* accents; keep neutral 3-tier depth + semantic colors rock-solid.
        baseScheme.copy(
            primary = dyn.primary,
            onPrimary = dyn.onPrimary,
            primaryContainer = Color(safePrimaryContainerArgb),
            onPrimaryContainer = dyn.onPrimaryContainer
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

    CompositionLocalProvider(LocalOneUiChrome provides chromeTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
