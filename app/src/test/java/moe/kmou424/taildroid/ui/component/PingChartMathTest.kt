package moe.kmou424.taildroid.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PingChartMathTest {
    @Test
    fun selectsSmallestTierWithOneQuarterHeadroom() {
        val cases =
            mapOf(
                0.0 to 40.0,
                16.0 to 40.0,
                32.0 to 40.0,
                32.01 to 80.0,
                64.0 to 80.0,
                65.0 to 160.0,
                135.0 to 320.0,
                300.0 to 600.0,
                490.0 to 1200.0,
                1920.0 to 2400.0,
                1921.0 to 2500.0,
            )
        cases.forEach { (peak, expected) -> assertEquals(expected, pingCeiling(peak), 0.0) }
    }

    @Test
    fun keepsHighestTierUntilNoSessionSamplesRemain() {
        val raised = sessionPingCeiling(40.0, 90.0)
        assertEquals(160.0, raised, 0.0)
        assertEquals(160.0, sessionPingCeiling(raised, 16.0), 0.0)
        assertEquals(40.0, sessionPingCeiling(raised, null), 0.0)
    }

    @Test
    fun remainsMonotoneAndWithinEachIntervalsEndpoints() {
        val points = listOf(0.0, 0.1, 80.0, 80.0, 0.0, 0.0, 55.0, 2.0, 1.9)
        val curves = monotonePingCurves(points.mapIndexed { i, y -> PingChartPoint(i * i.toDouble(), y) })
        assertEquals(points.size - 1, curves.size)
        for (curve in curves) {
            val a = curve.start.y
            val b = curve.end.y
            var previous = a
            for (step in 1..100) {
                val t = step / 100.0
                val u = 1 - t
                val y = u * u * u * a + 3 * u * u * t * curve.control1.y + 3 * u * t * t * curve.control2.y + t * t * t * b
                assertTrue(y in (minOf(a, b) - 1e-10)..(maxOf(a, b) + 1e-10))
                assertTrue(y >= 0.0)
                assertTrue(
                    if (a < b) {
                        y > previous
                    } else if (a > b) {
                        y < previous
                    } else {
                        kotlin.math.abs(y - previous) < 1e-10
                    },
                )
                previous = y
            }
            assertEquals(b, previous, 0.0)
        }
    }
}
