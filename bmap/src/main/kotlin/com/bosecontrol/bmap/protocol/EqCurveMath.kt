package com.bosecontrol.bmap.protocol

/**
 * Pure-Kotlin geometry and display helpers for the live 3-band Cubic Bézier EQ visualizer.
 * Coordinates are normalized in [0f, 1f] where y=0f is top (+10 dB), y=0.5f is 0 dB, y=1f is bottom (-10 dB).
 */
data class NormalizedPoint(val x: Float, val y: Float)

data class CubicBezierSegment(
    val p0: NormalizedPoint,
    val c1: NormalizedPoint,
    val c2: NormalizedPoint,
    val p1: NormalizedPoint
)

object EqCurveMath {
    const val BASS_X = 0.14f
    const val MID_X = 0.50f
    const val TREBLE_X = 0.86f

    /**
     * Converts an EQ band level (-10..+10) into normalized Y coordinate within [paddingTop, 1f - paddingBottom].
     * Higher dB produces a smaller Y (higher on screen).
     */
    fun levelToNormalizedY(level: Float, verticalPadding: Float = 0.14f): Float {
        val clamped = level.coerceIn(EqSettings.MIN_LEVEL.toFloat(), EqSettings.MAX_LEVEL.toFloat())
        val fractionFromTop = (EqSettings.MAX_LEVEL - clamped) / (EqSettings.MAX_LEVEL - EqSettings.MIN_LEVEL).toFloat()
        val usable = (1f - 2f * verticalPadding).coerceAtLeast(0.1f)
        return verticalPadding + fractionFromTop * usable
    }

    /**
     * Builds the 5 anchor points across the full canvas width [0f..1f]:
     * left edge -> Bass -> Mid -> Treble -> right edge.
     */
    fun buildAnchorPoints(
        bass: Float,
        mid: Float,
        treble: Float,
        verticalPadding: Float = 0.14f
    ): List<NormalizedPoint> {
        val yBass = levelToNormalizedY(bass, verticalPadding)
        val yMid = levelToNormalizedY(mid, verticalPadding)
        val yTreble = levelToNormalizedY(treble, verticalPadding)
        val yLeft = levelToNormalizedY(bass * 0.72f, verticalPadding)
        val yRight = levelToNormalizedY(treble * 0.72f, verticalPadding)
        return listOf(
            NormalizedPoint(0f, yLeft),
            NormalizedPoint(BASS_X, yBass),
            NormalizedPoint(MID_X, yMid),
            NormalizedPoint(TREBLE_X, yTreble),
            NormalizedPoint(1f, yRight)
        )
    }

    /**
     * Computes Catmull-Rom / Hermite-style smooth cubic Bézier segments through the EQ anchor points
     * with horizontal tangent clamping so the curve never overshoots wildly between bands.
     */
    fun buildCubicSegments(
        bass: Float,
        mid: Float,
        treble: Float,
        verticalPadding: Float = 0.14f
    ): List<CubicBezierSegment> {
        val pts = buildAnchorPoints(bass, mid, treble, verticalPadding)
        val segments = ArrayList<CubicBezierSegment>(pts.size - 1)
        val tension = 0.42f
        for (i in 0 until pts.lastIndex) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val dx = (p1.x - p0.x) * tension
            val c1 = NormalizedPoint(p0.x + dx, p0.y)
            val c2 = NormalizedPoint(p1.x - dx, p1.y)
            segments.add(CubicBezierSegment(p0, c1, c2, p1))
        }
        return segments
    }

    /**
     * Cinema EQ tip should appear inline when the user selects Cinema EQ (or matches +3/+2/+1)
     * while Immersive / Spatial Audio is turned ON (Still or Motion).
     */
    fun shouldShowCinemaSpatialTip(
        activeEqPresetId: String?,
        eq: EqSettings,
        spatial: SpatialMode
    ): Boolean {
        if (spatial == SpatialMode.OFF) return false
        return activeEqPresetId == "eq_cinema" || (eq.bass == 3 && eq.mid == 2 && eq.treble == 1)
    }

    // --- 10-Band ISO Precision EQ (-12.0 .. +12.0 dB, 0.5 dB step) Catmull-Rom / Cubic Bézier Math ---

    fun tenBandGainToNormalizedY(gainDb: Float, verticalPadding: Float = 0.12f): Float {
        val clamped = gainDb.coerceIn(-12.0f, 12.0f)
        val fractionFromTop = (12.0f - clamped) / 24.0f
        val usable = (1f - 2f * verticalPadding).coerceAtLeast(0.1f)
        return verticalPadding + fractionFromTop * usable
    }

    /**
     * Maps vertical touch fraction [0f (top = +12.0dB) .. 1f (bottom = -12.0dB)] to nearest 0.5 dB.
     */
    fun verticalFractionToHalfDb(fractionFromTop: Float): Float {
        val clamped = fractionFromTop.coerceIn(0f, 1f)
        val raw = 12.0f - clamped * 24.0f
        val snapped = kotlin.math.round(raw * 2f) / 2f
        return if (snapped == -0.0f) 0.0f else snapped.coerceIn(-12.0f, 12.0f)
    }

    fun buildTenBandAnchorPoints(
        gainsDb: List<Float>,
        horizontalPadding: Float = 0.04f,
        verticalPadding: Float = 0.12f
    ): List<NormalizedPoint> {
        val count = 10
        val usableX = (1f - 2f * horizontalPadding).coerceAtLeast(0.1f)
        return List(count) { idx ->
            val x = horizontalPadding + (idx / (count - 1).toFloat()) * usableX
            val y = tenBandGainToNormalizedY(gainsDb.getOrElse(idx) { 0f }, verticalPadding)
            NormalizedPoint(x, y)
        }
    }

    /**
     * Builds 9 smooth Catmull-Rom-derived Cubic Bézier segments connecting all 10 ISO band anchor points,
     * clamping control-point Y cleanly inside the canvas vertical bounds to prevent overshoot artifacts.
     */
    fun buildTenBandCubicSegments(
        gainsDb: List<Float>,
        horizontalPadding: Float = 0.04f,
        verticalPadding: Float = 0.12f
    ): List<CubicBezierSegment> {
        val pts = buildTenBandAnchorPoints(gainsDb, horizontalPadding, verticalPadding)
        val segments = ArrayList<CubicBezierSegment>(pts.size - 1)
        val minY = (verticalPadding * 0.45f).coerceAtLeast(0.02f)
        val maxY = (1f - verticalPadding * 0.45f).coerceAtMost(0.98f)

        for (i in 0 until pts.lastIndex) {
            val pPrev = pts.getOrElse(i - 1) { pts[i] }
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val pNext = pts.getOrElse(i + 2) { pts[i + 1] }

            // Standard Catmull-Rom to Cubic Bézier conversion (tension tau = 1/6)
            val c1x = p0.x + (p1.x - pPrev.x) / 6f
            val c1y = (p0.y + (p1.y - pPrev.y) / 6f).coerceIn(minY, maxY)
            val c2x = p1.x - (pNext.x - p0.x) / 6f
            val c2y = (p1.y - (pNext.y - p0.y) / 6f).coerceIn(minY, maxY)

            segments.add(
                CubicBezierSegment(
                    p0 = p0,
                    c1 = NormalizedPoint(c1x.coerceIn(p0.x, p1.x), c1y),
                    c2 = NormalizedPoint(c2x.coerceIn(p0.x, p1.x), c2y),
                    p1 = p1
                )
            )
        }
        return segments
    }
}
