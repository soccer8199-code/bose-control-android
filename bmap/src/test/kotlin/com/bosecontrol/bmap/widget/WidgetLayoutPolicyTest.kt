package com.bosecontrol.bmap.widget

import com.bosecontrol.bmap.preset.BuiltInPresets
import org.junit.Assert.*
import org.junit.Test

class WidgetLayoutPolicyTest {

    @Test
    fun capsuleSlotVisualsMapCleanlyForZeroMidAndMaxAnc() {
        // ANC 0: slot 0 is ZERO_THUMB, slots 2/4/6/8 are EMPTY_TICK, others EMPTY_TRACK
        assertEquals(AncSlotVisual.ZERO_THUMB, WidgetLayoutPolicy.resolveAncSlotVisual(0, 0))
        assertEquals(AncSlotVisual.EMPTY_TRACK, WidgetLayoutPolicy.resolveAncSlotVisual(1, 0))
        assertEquals(AncSlotVisual.EMPTY_TICK, WidgetLayoutPolicy.resolveAncSlotVisual(2, 0))
        assertEquals(AncSlotVisual.EMPTY_TICK, WidgetLayoutPolicy.resolveAncSlotVisual(8, 0))
        assertEquals(AncSlotVisual.EMPTY_TRACK, WidgetLayoutPolicy.resolveAncSlotVisual(10, 0))

        // ANC 6: slot 0 = LEFT_CAP_FILLED, 1..5 = FILLED, 6 = ACTIVE_THUMB, 8 = EMPTY_TICK, 7/9/10 = EMPTY_TRACK
        assertEquals(AncSlotVisual.LEFT_CAP_FILLED, WidgetLayoutPolicy.resolveAncSlotVisual(0, 6))
        for (i in 1..5) {
            assertEquals(AncSlotVisual.FILLED, WidgetLayoutPolicy.resolveAncSlotVisual(i, 6))
        }
        assertEquals(AncSlotVisual.ACTIVE_THUMB, WidgetLayoutPolicy.resolveAncSlotVisual(6, 6))
        assertEquals(AncSlotVisual.EMPTY_TRACK, WidgetLayoutPolicy.resolveAncSlotVisual(7, 6))
        assertEquals(AncSlotVisual.EMPTY_TICK, WidgetLayoutPolicy.resolveAncSlotVisual(8, 6))
        assertEquals(AncSlotVisual.EMPTY_TRACK, WidgetLayoutPolicy.resolveAncSlotVisual(9, 6))
        assertEquals(AncSlotVisual.EMPTY_TRACK, WidgetLayoutPolicy.resolveAncSlotVisual(10, 6))

        // ANC 10: slot 0 = LEFT_CAP_FILLED, 1..9 = FILLED, 10 = ACTIVE_THUMB
        assertEquals(AncSlotVisual.LEFT_CAP_FILLED, WidgetLayoutPolicy.resolveAncSlotVisual(0, 10))
        for (i in 1..9) {
            assertEquals(AncSlotVisual.FILLED, WidgetLayoutPolicy.resolveAncSlotVisual(i, 10))
        }
        assertEquals(AncSlotVisual.ACTIVE_THUMB, WidgetLayoutPolicy.resolveAncSlotVisual(10, 10))
    }

    @Test
    fun fullWidgetHidesSecondaryTogglesIn4x2AndRevealsIn4x3() {
        // Default 4x2 (e.g., 280x140dp) -> clean without cramped bottom toggles
        val default4x2 = WidgetLayoutPolicy.resolveFullWidgetLayout(minWidthDp = 280, minHeightDp = 140)
        assertFalse(default4x2.showSecondaryToggles)
        assertTrue(default4x2.showPresetIcons)
        assertFalse(default4x2.useCompactAncLabel)

        // Narrow Fold cover 4x2 (220x130dp) -> compact numeric ANC label, still no crowded toggles
        val narrowCover = WidgetLayoutPolicy.resolveFullWidgetLayout(minWidthDp = 220, minHeightDp = 130)
        assertFalse(narrowCover.showSecondaryToggles)
        assertTrue(narrowCover.showPresetIcons)
        assertTrue(narrowCover.useCompactAncLabel)

        // Expanded 4x3+ (320x210dp on Fold unfolded / Tab S9 Ultra) -> reveals Spatial/Wind toggles
        val expanded4x3 = WidgetLayoutPolicy.resolveFullWidgetLayout(minWidthDp = 320, minHeightDp = 210)
        assertTrue(expanded4x3.showSecondaryToggles)
        assertTrue(expanded4x3.showPresetIcons)
        assertFalse(expanded4x3.useCompactAncLabel)

        // Zero options fallback (initial placement before launcher sends resize bounds)
        val initialFallback = WidgetLayoutPolicy.resolveFullWidgetLayout(0, 0)
        assertFalse(initialFallback.showSecondaryToggles)
        assertTrue(initialFallback.showPresetIcons)
    }

    @Test
    fun compactWidgetAdaptsBatteryBadgeAndAncLabelToWidth() {
        val narrow = WidgetLayoutPolicy.resolveCompactWidgetLayout(minWidthDp = 240)
        assertFalse(narrow.showBatteryBadge)
        assertTrue(narrow.useCompactAncLabel)

        val wide = WidgetLayoutPolicy.resolveCompactWidgetLayout(minWidthDp = 320)
        assertTrue(wide.showBatteryBadge)
        assertFalse(wide.useCompactAncLabel)

        assertEquals("6", WidgetLayoutPolicy.formatWidgetAncValue(6, compact = true))
        assertEquals("노캔 6", WidgetLayoutPolicy.formatWidgetAncValue(6, compact = false))
    }

    @Test
    fun presetLabelsRemainConciseForOneLineWidgetPills() {
        assertEquals("버스", WidgetLayoutPolicy.formatCompactPresetLabel(BuiltInPresets.ID_BUS, "버스"))
        assertEquals("지하철", WidgetLayoutPolicy.formatCompactPresetLabel(BuiltInPresets.ID_SUBWAY, "지하철"))
        assertEquals("도보", WidgetLayoutPolicy.formatCompactPresetLabel(BuiltInPresets.ID_WALK_SUBWAY, "산책·도보 이동"))
        assertEquals("카페", WidgetLayoutPolicy.formatCompactPresetLabel(BuiltInPresets.ID_CAFE, "카페·사무실 대화"))
        assertEquals("주변", WidgetLayoutPolicy.formatCompactPresetLabel(BuiltInPresets.ID_AWARE, "외부 투명 (Aware)"))
        assertEquals("비행기모", WidgetLayoutPolicy.formatCompactPresetLabel("custom_1", "비행기모드최대"))
    }
}
