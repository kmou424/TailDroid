package moe.kmou424.taildroid.ui.component

import kotlin.math.ceil
import kotlin.math.hypot

private val latencyTiers = doubleArrayOf(40.0, 80.0, 160.0, 320.0, 600.0, 1200.0, 2400.0)

internal fun pingCeiling(peak: Double): Double {
    val safePeak = if (peak.isFinite() && peak > 0.0) peak else 0.0
    val withHeadroom = safePeak * 1.25
    return latencyTiers.firstOrNull { it >= withHeadroom } ?: ceil(withHeadroom / 100.0) * 100.0
}

internal fun sessionPingCeiling(
    previous: Double,
    peak: Double?,
): Double =
    if (peak == null || !peak.isFinite()) {
        latencyTiers.first()
    } else {
        maxOf(if (previous.isFinite()) previous else latencyTiers.first(), pingCeiling(peak))
    }

internal data class PingChartPoint(
    val x: Double,
    val y: Double,
)

internal data class PingChartCurve(
    val start: PingChartPoint,
    val control1: PingChartPoint,
    val control2: PingChartPoint,
    val end: PingChartPoint,
)

/** Fritsch-Carlson limited tangents, converted from Hermite to cubic Bézier controls. */
internal fun monotonePingCurves(points: List<PingChartPoint>): List<PingChartCurve> {
    val clean =
        buildList<PingChartPoint> {
            for (point in points) {
                if (!point.x.isFinite() || !point.y.isFinite()) continue
                if (isEmpty() || point.x > last().x) {
                    add(point)
                } else if (point.x == last().x) {
                    set(lastIndex, point)
                }
            }
        }
    if (clean.size < 2) return emptyList()
    val secants = clean.zipWithNext { a, b -> (b.y - a.y) / (b.x - a.x) }
    val tangents = DoubleArray(clean.size)
    tangents[0] = secants.first()
    tangents[tangents.lastIndex] = secants.last()
    for (i in 1 until tangents.lastIndex) {
        val left = secants[i - 1]
        val right = secants[i]
        if (left * right > 0.0) tangents[i] = (left + right) / 2.0
    }
    for ((i, secant) in secants.withIndex()) {
        if (secant == 0.0) {
            tangents[i] = 0.0
            tangents[i + 1] = 0.0
        } else {
            val magnitude = hypot(tangents[i] / secant, tangents[i + 1] / secant)
            if (magnitude > 3.0) {
                val scale = 3.0 / magnitude
                tangents[i] *= scale
                tangents[i + 1] *= scale
            }
        }
    }
    return clean.zipWithNext().mapIndexed { i, (a, b) ->
        val third = (b.x - a.x) / 3.0
        val low = minOf(a.y, b.y)
        val high = maxOf(a.y, b.y)
        PingChartCurve(
            a,
            PingChartPoint(a.x + third, (a.y + tangents[i] * third).coerceIn(low, high)),
            PingChartPoint(b.x - third, (b.y - tangents[i + 1] * third).coerceIn(low, high)),
            b,
        )
    }
}
