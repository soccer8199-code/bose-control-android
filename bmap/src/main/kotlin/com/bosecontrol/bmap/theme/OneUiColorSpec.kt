package com.bosecontrol.bmap.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin Samsung One UI 7 3-Tier Light/Dark Neutral + Semantic palette
 * shared by :app Compose theme and :bmap JVM contrast regression tests.
 */
object OneUiColorSpec {
    // --- Light Mode (One UI 7 Crisp Light: 3-tier depth + physical 1dp border) ---
    const val LIGHT_CANVAS: Long = 0xFFEEF1F6L
    const val LIGHT_CARD: Long = 0xFFFFFFFFL
    const val LIGHT_CARD_BORDER: Long = 0xFFDCE2ECL
    const val LIGHT_SUBTLE_SURFACE: Long = 0xFFE6ECF5L
    const val LIGHT_TRACK_STRONG: Long = 0xFFDFE6F2L
    const val LIGHT_DIVIDER: Long = 0xFFE2E8F0L
    const val LIGHT_CONTROL_OUTLINE: Long = 0xFFBAC6D8L
    const val LIGHT_TEXT_PRIMARY: Long = 0xFF0F172AL
    const val LIGHT_TEXT_SECONDARY: Long = 0xFF525D70L
    const val LIGHT_PRIMARY: Long = 0xFF0072E8L
    const val LIGHT_ON_PRIMARY: Long = 0xFFFFFFFFL
    const val LIGHT_PRIMARY_CONTAINER: Long = 0xFFDCEBFFL
    const val LIGHT_ON_PRIMARY_CONTAINER: Long = 0xFF003B78L
    const val LIGHT_SECONDARY: Long = 0xFF15803DL
    const val LIGHT_ON_SECONDARY: Long = 0xFFFFFFFFL
    const val LIGHT_SECONDARY_CONTAINER: Long = 0xFFDCFCE7L
    const val LIGHT_ON_SECONDARY_CONTAINER: Long = 0xFF14532DL
    const val LIGHT_TERTIARY: Long = 0xFFB45309L
    const val LIGHT_ON_TERTIARY: Long = 0xFFFFFFFFL
    const val LIGHT_TERTIARY_CONTAINER: Long = 0xFFFEF3C7L
    const val LIGHT_ON_TERTIARY_CONTAINER: Long = 0xFF78350FL
    const val LIGHT_ERROR: Long = 0xFFDC2626L
    const val LIGHT_ON_ERROR: Long = 0xFFFFFFFFL
    const val LIGHT_ERROR_CONTAINER: Long = 0xFFFEE2E2L
    const val LIGHT_ON_ERROR_CONTAINER: Long = 0xFF7F1D1DL
    const val LIGHT_CHART_BG: Long = 0xFFEDF2F8L
    const val LIGHT_CHART_GRID_MAJOR: Long = 0x8C94A3B8L
    const val LIGHT_CHART_GRID_MINOR: Long = 0xA6CBD5E1L
    const val LIGHT_SHADOW_TINT: Long = 0x1A0F172AL

    // --- Dark Mode (One UI 7 Deep Graphite Dark: strictly monotonic 3-tier depth) ---
    const val DARK_CANVAS: Long = 0xFF0A0C10L
    const val DARK_CARD: Long = 0xFF161922L
    const val DARK_CARD_BORDER: Long = 0xFF262C3AL
    const val DARK_SUBTLE_SURFACE: Long = 0xFF222735L
    const val DARK_TRACK_STRONG: Long = 0xFF2A3042L
    const val DARK_DIVIDER: Long = 0xFF252B39L
    const val DARK_CONTROL_OUTLINE: Long = 0xFF3B4459L
    const val DARK_TEXT_PRIMARY: Long = 0xFFF3F6FCL
    const val DARK_TEXT_SECONDARY: Long = 0xFF9BA6B8L
    const val DARK_PRIMARY: Long = 0xFF59A9FFL
    const val DARK_ON_PRIMARY: Long = 0xFF042244L
    const val DARK_PRIMARY_CONTAINER: Long = 0xFF14335AL
    const val DARK_ON_PRIMARY_CONTAINER: Long = 0xFFD6E9FFL
    const val DARK_SECONDARY: Long = 0xFF34D399L
    const val DARK_ON_SECONDARY: Long = 0xFF052E1CL
    const val DARK_SECONDARY_CONTAINER: Long = 0xFF123B2BL
    const val DARK_ON_SECONDARY_CONTAINER: Long = 0xFFD1FAE5L
    const val DARK_TERTIARY: Long = 0xFFFBBF24L
    const val DARK_ON_TERTIARY: Long = 0xFF3B2200L
    const val DARK_TERTIARY_CONTAINER: Long = 0xFF3D2A0DL
    const val DARK_ON_TERTIARY_CONTAINER: Long = 0xFFFEF3C7L
    const val DARK_ERROR: Long = 0xFFF87171L
    const val DARK_ON_ERROR: Long = 0xFF450A0AL
    const val DARK_ERROR_CONTAINER: Long = 0xFF45161BL
    const val DARK_ON_ERROR_CONTAINER: Long = 0xFFFEE2E2L
    const val DARK_CHART_BG: Long = 0xFF1B202CL
    const val DARK_CHART_GRID_MAJOR: Long = 0x9964748BL
    const val DARK_CHART_GRID_MINOR: Long = 0xA6334155L
}

/**
 * Pure-Kotlin WCAG 2.1 luminance/contrast math and Dynamic Color primaryContainer guard.
 */
object ContrastMath {
    const val LIGHT_CONTAINER_MAX_LUMINANCE = 0.88
    const val DARK_CONTAINER_MIN_LUMINANCE = 0.025

    fun relativeLuminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFFL).toDouble() / 255.0
        val g = ((argb shr 8) and 0xFFL).toDouble() / 255.0
        val b = (argb and 0xFFL).toDouble() / 255.0
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    fun contrastRatio(argb1: Long, argb2: Long): Double {
        val l1 = relativeLuminance(argb1)
        val l2 = relativeLuminance(argb2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun lerpArgb(from: Long, to: Long, fraction: Double): Long {
        val t = fraction.coerceIn(0.0, 1.0)
        val a = lerpChannel((from shr 24) and 0xFFL, (to shr 24) and 0xFFL, t)
        val r = lerpChannel((from shr 16) and 0xFFL, (to shr 16) and 0xFFL, t)
        val g = lerpChannel((from shr 8) and 0xFFL, (to shr 8) and 0xFFL, t)
        val b = lerpChannel(from and 0xFFL, to and 0xFFL, t)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Guards Android 12+ Dynamic Color primaryContainer against washing out into white (light)
     * or disappearing into dark cards (dark) on extreme/monochrome wallpapers.
     */
    fun harmonizePrimaryContainer(
        candidateArgb: Long,
        primaryArgb: Long,
        fallbackArgb: Long,
        darkTheme: Boolean
    ): Long {
        val lum = relativeLuminance(candidateArgb)
        return if (!darkTheme) {
            if (lum <= LIGHT_CONTAINER_MAX_LUMINANCE) {
                candidateArgb
            } else {
                var adjusted = lerpArgb(candidateArgb, primaryArgb, 0.16)
                if (relativeLuminance(adjusted) > LIGHT_CONTAINER_MAX_LUMINANCE) {
                    adjusted = lerpArgb(adjusted, fallbackArgb, 0.55)
                }
                if (relativeLuminance(adjusted) > LIGHT_CONTAINER_MAX_LUMINANCE) {
                    fallbackArgb
                } else {
                    adjusted
                }
            }
        } else {
            if (lum >= DARK_CONTAINER_MIN_LUMINANCE) {
                candidateArgb
            } else {
                var adjusted = lerpArgb(candidateArgb, primaryArgb, 0.18)
                if (relativeLuminance(adjusted) < DARK_CONTAINER_MIN_LUMINANCE) {
                    adjusted = lerpArgb(adjusted, fallbackArgb, 0.60)
                }
                if (relativeLuminance(adjusted) < DARK_CONTAINER_MIN_LUMINANCE) {
                    fallbackArgb
                } else {
                    adjusted
                }
            }
        }
    }

    private fun linearize(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun lerpChannel(c1: Long, c2: Long, t: Double): Long =
        (c1 + (c2 - c1) * t).roundToInt().coerceIn(0, 255).toLong()
}
