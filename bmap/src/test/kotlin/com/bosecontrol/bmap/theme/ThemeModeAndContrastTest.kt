package com.bosecontrol.bmap.theme

import org.junit.Assert.*
import org.junit.Test

class ThemeModeAndContrastTest {

    @Test
    fun defaultThemeModeIsSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.DEFAULT)
    }

    @Test
    fun fromNameParsesExactCaseInsensitiveAndWhitespace() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("SYSTEM"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromName("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromName("  Dark  "))
    }

    @Test
    fun fromNameFallsBackToSystemOnNullBlankOrUnknown() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName(""))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("   "))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("AUTO"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("SEPIA"))
    }

    @Test
    fun resolveDarkThemeCoversAllSixCombinations() {
        assertFalse(ThemeMode.SYSTEM.resolveDarkTheme(isSystemDark = false))
        assertTrue(ThemeMode.SYSTEM.resolveDarkTheme(isSystemDark = true))
        assertFalse(ThemeMode.LIGHT.resolveDarkTheme(isSystemDark = false))
        assertFalse(ThemeMode.LIGHT.resolveDarkTheme(isSystemDark = true))
        assertTrue(ThemeMode.DARK.resolveDarkTheme(isSystemDark = false))
        assertTrue(ThemeMode.DARK.resolveDarkTheme(isSystemDark = true))
    }

    @Test
    fun contrastMathMatchesReferenceValues() {
        assertEquals(21.0, ContrastMath.contrastRatio(0xFF000000L, 0xFFFFFFFFL), 0.01)
        assertEquals(1.0, ContrastMath.contrastRatio(0xFF123456L, 0xFF123456L), 0.001)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_PRIMARY, 0xFFFFFFFFL) >= 4.5)
    }

    @Test
    fun lightModeTextContrastMeetsWcagAA() {
        val card = OneUiColorSpec.LIGHT_CARD
        val canvas = OneUiColorSpec.LIGHT_CANVAS
        val subtle = OneUiColorSpec.LIGHT_SUBTLE_SURFACE

        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_TEXT_PRIMARY, card) >= 15.0)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_TEXT_SECONDARY, card) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_TEXT_SECONDARY, canvas) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_TEXT_SECONDARY, subtle) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_ON_PRIMARY, OneUiColorSpec.LIGHT_PRIMARY) >= 4.5)
        assertTrue(
            ContrastMath.contrastRatio(
                OneUiColorSpec.LIGHT_ON_PRIMARY_CONTAINER,
                OneUiColorSpec.LIGHT_PRIMARY_CONTAINER
            ) >= 7.0
        )
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_SECONDARY, card) >= 4.5)
    }

    @Test
    fun darkModeTextContrastMeetsWcagAA() {
        val card = OneUiColorSpec.DARK_CARD
        val canvas = OneUiColorSpec.DARK_CANVAS
        val subtle = OneUiColorSpec.DARK_SUBTLE_SURFACE

        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_TEXT_PRIMARY, card) >= 15.0)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_TEXT_SECONDARY, card) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_TEXT_SECONDARY, canvas) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_TEXT_SECONDARY, subtle) >= 4.5)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_ON_PRIMARY, OneUiColorSpec.DARK_PRIMARY) >= 4.5)
        assertTrue(
            ContrastMath.contrastRatio(
                OneUiColorSpec.DARK_ON_PRIMARY_CONTAINER,
                OneUiColorSpec.DARK_PRIMARY_CONTAINER
            ) >= 7.0
        )
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_SECONDARY, card) >= 7.0)
    }

    @Test
    fun lightModeThreeTierHierarchyIsStrictlySeparated() {
        val lumCard = ContrastMath.relativeLuminance(OneUiColorSpec.LIGHT_CARD)
        val lumCanvas = ContrastMath.relativeLuminance(OneUiColorSpec.LIGHT_CANVAS)
        val lumSubtle = ContrastMath.relativeLuminance(OneUiColorSpec.LIGHT_SUBTLE_SURFACE)

        assertTrue("Card must be brighter than canvas by >= 0.10", lumCard - lumCanvas >= 0.10)
        assertTrue("Card must be brighter than subtle surface by >= 0.15", lumCard - lumSubtle >= 0.15)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_CARD, OneUiColorSpec.LIGHT_CARD_BORDER) >= 1.28)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_CARD, OneUiColorSpec.LIGHT_DIVIDER) >= 1.20)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_CARD, OneUiColorSpec.LIGHT_CONTROL_OUTLINE) >= 1.65)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.LIGHT_CARD, OneUiColorSpec.LIGHT_TRACK_STRONG) >= 1.22)
    }

    @Test
    fun darkModeThreeTierHierarchyIsMonotonicallyStepped() {
        val lumCanvas = ContrastMath.relativeLuminance(OneUiColorSpec.DARK_CANVAS)
        val lumCard = ContrastMath.relativeLuminance(OneUiColorSpec.DARK_CARD)
        val lumSubtle = ContrastMath.relativeLuminance(OneUiColorSpec.DARK_SUBTLE_SURFACE)
        val lumTrack = ContrastMath.relativeLuminance(OneUiColorSpec.DARK_TRACK_STRONG)
        val lumBorder = ContrastMath.relativeLuminance(OneUiColorSpec.DARK_CARD_BORDER)

        assertTrue("Dark canvas < card", lumCanvas < lumCard)
        assertTrue("Dark card < subtle", lumCard < lumSubtle)
        assertTrue("Dark subtle < trackStrong", lumSubtle < lumTrack)
        assertTrue("Dark border > card", lumBorder > lumCard)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_CARD, OneUiColorSpec.DARK_CARD_BORDER) >= 1.22)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_CARD, OneUiColorSpec.DARK_DIVIDER) >= 1.20)
        assertTrue(ContrastMath.contrastRatio(OneUiColorSpec.DARK_CARD, OneUiColorSpec.DARK_CONTROL_OUTLINE) >= 1.70)
    }

    @Test
    fun dynamicPrimaryContainerGuardPreventsLightWhiteoutAndDarkBlackout() {
        val washedOutLight = ContrastMath.harmonizePrimaryContainer(
            candidateArgb = 0xFFFBFCFFL,
            primaryArgb = OneUiColorSpec.LIGHT_PRIMARY,
            fallbackArgb = OneUiColorSpec.LIGHT_PRIMARY_CONTAINER,
            darkTheme = false
        )
        assertTrue(
            "Guarded light primaryContainer luminance must stay <= 0.88",
            ContrastMath.relativeLuminance(washedOutLight) <= ContrastMath.LIGHT_CONTAINER_MAX_LUMINANCE
        )

        val tooDarkContainer = ContrastMath.harmonizePrimaryContainer(
            candidateArgb = 0xFF0E1015L,
            primaryArgb = OneUiColorSpec.DARK_PRIMARY,
            fallbackArgb = OneUiColorSpec.DARK_PRIMARY_CONTAINER,
            darkTheme = true
        )
        assertTrue(
            "Guarded dark primaryContainer luminance must stay >= 0.025",
            ContrastMath.relativeLuminance(tooDarkContainer) >= ContrastMath.DARK_CONTAINER_MIN_LUMINANCE
        )
    }
}
