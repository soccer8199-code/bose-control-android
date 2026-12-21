package com.bosecontrol.bmap.protocol

import org.junit.Assert.*
import org.junit.Test

class EqCurveMathTest {

    @Test
    fun levelToNormalizedYMapsCenterAndExtremesMonotonically() {
        val yTop = EqCurveMath.levelToNormalizedY(10f, verticalPadding = 0.14f)
        val yZero = EqCurveMath.levelToNormalizedY(0f, verticalPadding = 0.14f)
        val yBottom = EqCurveMath.levelToNormalizedY(-10f, verticalPadding = 0.14f)

        assertEquals(0.14f, yTop, 0.0001f)
        assertEquals(0.50f, yZero, 0.0001f)
        assertEquals(0.86f, yBottom, 0.0001f)
        assertTrue(yTop < yZero && yZero < yBottom)

        // Clamps out-of-range values cleanly
        assertEquals(yTop, EqCurveMath.levelToNormalizedY(99f), 0.0001f)
        assertEquals(yBottom, EqCurveMath.levelToNormalizedY(-99f), 0.0001f)
    }

    @Test
    fun cubicSegmentsConnectContinuouslyAcrossAllBands() {
        val segments = EqCurveMath.buildCubicSegments(bass = -2f, mid = 3f, treble = 1f)
        assertEquals(4, segments.size)
        assertEquals(0f, segments.first().p0.x, 0.0001f)
        assertEquals(1f, segments.last().p1.x, 0.0001f)

        for (i in 0 until segments.lastIndex) {
            assertEquals(segments[i].p1, segments[i + 1].p0)
            assertTrue(segments[i].c1.x >= segments[i].p0.x)
            assertTrue(segments[i].c2.x <= segments[i].p1.x)
        }
    }

    @Test
    fun cinemaSpatialTipOnlyShowsWhenCinemaEqAndSpatialOn() {
        val cinemaEq = EqSettings(3, 2, 1)
        val flatEq = EqSettings(0, 0, 0)

        assertFalse(EqCurveMath.shouldShowCinemaSpatialTip("eq_cinema", cinemaEq, SpatialMode.OFF))
        assertTrue(EqCurveMath.shouldShowCinemaSpatialTip("eq_cinema", cinemaEq, SpatialMode.STILL))
        assertTrue(EqCurveMath.shouldShowCinemaSpatialTip("eq_cinema", cinemaEq, SpatialMode.MOTION))
        assertTrue(EqCurveMath.shouldShowCinemaSpatialTip(null, cinemaEq, SpatialMode.STILL))
        assertFalse(EqCurveMath.shouldShowCinemaSpatialTip("eq_flat", flatEq, SpatialMode.STILL))
    }
}
