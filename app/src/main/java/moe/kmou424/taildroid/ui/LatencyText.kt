package moe.kmou424.taildroid.ui

import java.util.Locale
import kotlin.math.roundToInt

internal fun formatLatencyMs(ms: Double): String =
    when {
        ms < 1.0 -> "< 1 ms"
        ms < 10.0 -> String.format(Locale.US, "%.1f ms", ms)
        else -> "${ms.roundToInt()} ms"
    }
