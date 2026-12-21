package com.bosecontrol.bmap.widget

import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.update.SemVer
import org.junit.Assert.*
import org.junit.Test

class AncBarLogicAndSemVerTest {

    @Test
    fun ancStepAndClampingStayWithinZeroToTen() {
        assertEquals(0, AncBarLogic.clampAnc(-4))
        assertEquals(10, AncBarLogic.clampAnc(18))
        assertEquals(0, AncBarLogic.stepDown(0))
        assertEquals(5, AncBarLogic.stepDown(6))
        assertEquals(10, AncBarLogic.stepUp(10))
        assertEquals(7, AncBarLogic.stepUp(6))
    }

    @Test
    fun ancSegmentsFillAccuratelyForZeroSixAndTen() {
        // Level 0: only segment 0 is filled and exact
        assertTrue(AncBarLogic.isSegmentFilled(0, 0))
        assertTrue(AncBarLogic.isSegmentExact(0, 0))
        assertFalse(AncBarLogic.isSegmentFilled(1, 0))

        // Level 6: segments 1..6 filled, segment 6 exact, segment 0 and 7..10 unfilled
        assertFalse(AncBarLogic.isSegmentFilled(0, 6))
        for (i in 1..6) assertTrue(AncBarLogic.isSegmentFilled(i, 6))
        for (i in 7..10) assertFalse(AncBarLogic.isSegmentFilled(i, 6))
        assertTrue(AncBarLogic.isSegmentExact(6, 6))

        // Level 10: segments 1..10 filled, segment 10 exact
        for (i in 1..10) assertTrue(AncBarLogic.isSegmentFilled(i, 10))
        assertTrue(AncBarLogic.isSegmentExact(10, 10))
    }

    @Test
    fun spatialAndQuickTileFavoritesCycleCorrectly() {
        assertEquals(SpatialMode.STILL, AncBarLogic.nextSpatial(SpatialMode.OFF))
        assertEquals(SpatialMode.MOTION, AncBarLogic.nextSpatial(SpatialMode.STILL))
        assertEquals(SpatialMode.OFF, AncBarLogic.nextSpatial(SpatialMode.MOTION))

        val presets = BuiltInPresets.defaultSituationPresets
        val first = AncBarLogic.nextFavoritePreset(presets, null)
        assertEquals(BuiltInPresets.ID_BUS, first?.id)
        val second = AncBarLogic.nextFavoritePreset(presets, BuiltInPresets.ID_BUS)
        assertEquals(BuiltInPresets.ID_FOCUS, second?.id)
        val third = AncBarLogic.nextFavoritePreset(presets, BuiltInPresets.ID_FOCUS)
        assertEquals(BuiltInPresets.ID_AWARE, third?.id)
        val wrapped = AncBarLogic.nextFavoritePreset(presets, BuiltInPresets.ID_AWARE)
        assertEquals(BuiltInPresets.ID_BUS, wrapped?.id)
    }

    @Test
    fun capsuleSliderFractionMapsCleanlyToAncAndEqLevels() {
        assertEquals(0, AncBarLogic.fractionToAncLevel(-0.5f))
        assertEquals(0, AncBarLogic.fractionToAncLevel(0f))
        assertEquals(5, AncBarLogic.fractionToAncLevel(0.5f))
        assertEquals(10, AncBarLogic.fractionToAncLevel(1.0f))
        assertEquals(10, AncBarLogic.fractionToAncLevel(1.4f))

        assertEquals(-10, AncBarLogic.fractionToEqLevel(0f))
        assertEquals(0, AncBarLogic.fractionToEqLevel(0.5f))
        assertEquals(10, AncBarLogic.fractionToEqLevel(1.0f))
        assertEquals(-10, AncBarLogic.fractionToEqLevel(-0.2f))
        assertEquals(10, AncBarLogic.fractionToEqLevel(1.2f))
    }

    @Test
    fun semVerComparisonWorksForGithubTags() {
        assertTrue(SemVer.isNewer("v0.1.1", "0.1.0"))
        assertTrue(SemVer.isNewer("v0.2.0", "0.1.9"))
        assertTrue(SemVer.isNewer("1.0.0", "0.9.9"))
        assertFalse(SemVer.isNewer("v0.1.0", "0.1.0"))
        assertFalse(SemVer.isNewer("v0.0.9", "0.1.0"))
    }
}
