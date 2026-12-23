package com.bosecontrol.bmap.widget

import com.bosecontrol.bmap.preset.BuiltInPresets

/**
 * Visual role for each of the 11 flush-joined slots (0..10) inside the
 * One UI 7 continuous capsule ANC bar on Home Screen widgets.
 */
enum class AncSlotVisual {
    ZERO_THUMB,       // anc == 0, slot == 0 (rounded thumb pill at left start)
    LEFT_CAP_FILLED,  // anc >= 1, slot == 0 (rounded left cap, flat right edge)
    FILLED,           // anc >= 2, slot in 1 until anc (continuous solid fill, 0dp gap)
    ACTIVE_THUMB,     // anc >= 1, slot == anc (rounded right cap with thumb highlight)
    EMPTY_TICK,       // slot > anc, major detent position (2, 4, 6, 8)
    EMPTY_TRACK       // slot > anc, transparent revealing continuous capsule track
}

data class FullWidgetLayoutSpec(
    val showSecondaryToggles: Boolean,
    val showPresetIcons: Boolean,
    val useCompactAncLabel: Boolean
)

data class CompactWidgetLayoutSpec(
    val showBatteryBadge: Boolean,
    val useCompactAncLabel: Boolean
)

/**
 * Responsive layout & capsule-slot rules for One UI 7 Home Screen widgets
 * across Galaxy Z Fold 8 (cover & unfolded) and Galaxy Tab S9 Ultra.
 */
object WidgetLayoutPolicy {
    /** Height threshold (dp) above which the 4x2 widget expands to 4x3+ and reveals Spatial/Wind quick toggles. */
    const val SECONDARY_TOGGLES_MIN_HEIGHT_DP = 185

    /** Minimum height (dp) to comfortably show icon + 1-line label inside each 3x2 preset squircle tile. */
    const val PRESET_ICONS_MIN_HEIGHT_DP = 115

    /** Width threshold (dp) below which ANC readout switches from "ANC 6" to compact "6". */
    const val FULL_COMPACT_ANC_LABEL_MAX_WIDTH_DP = 255

    /** Width threshold (dp) above which the 4x1 compact widget shows a mini battery/open-app badge in row 1. */
    const val COMPACT_BATTERY_BADGE_MIN_WIDTH_DP = 290

    private val MAJOR_TICK_SLOTS = setOf(2, 4, 6, 8)

    fun resolveAncSlotVisual(slotIndex: Int, currentAnc: Int): AncSlotVisual {
        val clamped = AncBarLogic.clampAnc(currentAnc)
        require(slotIndex in AncBarLogic.MIN_ANC..AncBarLogic.MAX_ANC) {
            "slotIndex out of range 0..10: $slotIndex"
        }
        return when {
            clamped == 0 && slotIndex == 0 -> AncSlotVisual.ZERO_THUMB
            clamped == 0 && slotIndex in MAJOR_TICK_SLOTS -> AncSlotVisual.EMPTY_TICK
            clamped == 0 -> AncSlotVisual.EMPTY_TRACK
            slotIndex == 0 -> AncSlotVisual.LEFT_CAP_FILLED
            slotIndex in 1 until clamped -> AncSlotVisual.FILLED
            slotIndex == clamped -> AncSlotVisual.ACTIVE_THUMB
            slotIndex in MAJOR_TICK_SLOTS -> AncSlotVisual.EMPTY_TICK
            else -> AncSlotVisual.EMPTY_TRACK
        }
    }

    fun resolveFullWidgetLayout(minWidthDp: Int, minHeightDp: Int): FullWidgetLayoutSpec {
        // When launcher reports 0 (initial placement before resize options), default to clean 4x2 (no crowded toggles)
        val effectiveHeight = if (minHeightDp > 0) minHeightDp else 140
        val effectiveWidth = if (minWidthDp > 0) minWidthDp else 280
        return FullWidgetLayoutSpec(
            showSecondaryToggles = effectiveHeight >= SECONDARY_TOGGLES_MIN_HEIGHT_DP,
            showPresetIcons = effectiveHeight >= PRESET_ICONS_MIN_HEIGHT_DP,
            useCompactAncLabel = effectiveWidth <= FULL_COMPACT_ANC_LABEL_MAX_WIDTH_DP
        )
    }

    fun resolveCompactWidgetLayout(minWidthDp: Int): CompactWidgetLayoutSpec {
        val effectiveWidth = if (minWidthDp > 0) minWidthDp else 280
        return CompactWidgetLayoutSpec(
            showBatteryBadge = effectiveWidth >= COMPACT_BATTERY_BADGE_MIN_WIDTH_DP,
            useCompactAncLabel = effectiveWidth < COMPACT_BATTERY_BADGE_MIN_WIDTH_DP
        )
    }

    fun formatWidgetAncValue(ancLevel: Int, compact: Boolean): String {
        val c = AncBarLogic.clampAnc(ancLevel)
        return if (compact) "$c" else "노캔 $c"
    }

    fun formatCompactPresetLabel(presetId: String, shortName: String): String {
        val trimmed = shortName.trim()
        if (trimmed.isNotEmpty() && trimmed.length <= 4) return trimmed
        return when (presetId) {
            BuiltInPresets.ID_BUS -> "버스"
            BuiltInPresets.ID_SUBWAY -> "지하철"
            BuiltInPresets.ID_FOCUS -> "집중"
            BuiltInPresets.ID_CINEMA -> "영화"
            BuiltInPresets.ID_WALK_SUBWAY -> "도보"
            BuiltInPresets.ID_CAFE -> "카페"
            BuiltInPresets.ID_AWARE -> "주변"
            else -> trimmed.take(4).ifEmpty { "프리셋" }
        }
    }
}
