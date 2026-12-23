package com.bosecontrol.bmap.widget

import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.protocol.SpatialMode

object AncBarLogic {
    const val MIN_ANC = 0
    const val MAX_ANC = 10
    const val SEGMENT_COUNT = 11 // 0..10 inclusive

    fun clampAnc(level: Int): Int = level.coerceIn(MIN_ANC, MAX_ANC)

    fun stepDown(current: Int, delta: Int = 1): Int = clampAnc(current - delta)

    fun stepUp(current: Int, delta: Int = 1): Int = clampAnc(current + delta)

    /**
     * Returns whether segment `segmentIndex` (0..10) should be rendered as filled/highlighted
     * when the current ANC level is `currentAnc` (0..10).
     * Segment 0 represents Aware/0, segments 1..currentAnc are filled up to the selected level,
     * and the exact selected segment is marked active.
     */
    fun isSegmentFilled(segmentIndex: Int, currentAnc: Int): Boolean {
        val clamped = clampAnc(currentAnc)
        if (segmentIndex !in MIN_ANC..MAX_ANC) return false
        return if (clamped == 0) segmentIndex == 0 else segmentIndex in 1..clamped
    }

    fun isSegmentExact(segmentIndex: Int, currentAnc: Int): Boolean =
        segmentIndex == clampAnc(currentAnc)

    /**
     * Maps a normalized horizontal touch fraction [0f..1f] on the One UI capsule slider to ANC 0..10.
     */
    fun fractionToAncLevel(fraction: Float): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        return clampAnc(kotlin.math.round(clamped * MAX_ANC).toInt())
    }

    /**
     * Maps a normalized horizontal touch fraction [0f..1f] on a -10..+10 EQ capsule slider to an integer level.
     */
    fun fractionToEqLevel(fraction: Float): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        return kotlin.math.round(clamped * 20f - 10f).toInt().coerceIn(-10, 10)
    }

    fun nextSpatial(current: SpatialMode): SpatialMode = current.next()

    fun formatAncBadge(ancLevel: Int): String = when (val c = clampAnc(ancLevel)) {
        0 -> "주변 소리 (0)"
        10 -> "최대 차단 (10)"
        else -> "노이즈 캔슬링 $c"
    }

    /**
     * Cycles through favorite presets for Quick Settings Tile (Bus -> Focus -> Aware -> Bus...).
     */
    fun nextFavoritePreset(
        presets: List<SituationPreset>,
        currentPresetId: String?,
        favoriteIds: List<String> = BuiltInPresets.quickTileFavoriteIds
    ): SituationPreset? {
        val availableFavorites = favoriteIds.mapNotNull { id -> presets.firstOrNull { it.id == id } }
        val cycleList = availableFavorites.ifEmpty { presets }
        if (cycleList.isEmpty()) return null

        val curIdx = cycleList.indexOfFirst { it.id == currentPresetId }
        val nextIdx = if (curIdx < 0) 0 else (curIdx + 1) % cycleList.size
        return cycleList[nextIdx]
    }
}
