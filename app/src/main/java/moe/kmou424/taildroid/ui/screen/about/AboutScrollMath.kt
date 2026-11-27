package moe.kmou424.taildroid.ui.screen.about

internal data class AboutHeroPart(
    val alpha: Float,
    val scale: Float,
)

internal data class AboutScrollMetrics(
    val heroTranslationDp: Float,
    val version: AboutHeroPart,
    val name: AboutHeroPart,
    val icon: AboutHeroPart,
    val backgroundAlpha: Float,
    val titleAlpha: Float,
)

internal fun aboutScrollProgress(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    spacerHeightPx: Int,
): Float =
    if (firstVisibleItemIndex > 0) {
        1f
    } else {
        (firstVisibleItemScrollOffset.toFloat() / spacerHeightPx.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

internal fun computeHyperOsAboutMotion(scrollProgress: Float): AboutScrollMetrics {
    val progress = scrollProgress.coerceIn(0f, 1f)

    fun part(
        start: Float,
        scaleLoss: Float,
    ): AboutHeroPart {
        val collapse = ((progress - start) / 0.15f).coerceIn(0f, 1f)
        return AboutHeroPart(alpha = 1f - collapse, scale = 1f - scaleLoss * collapse)
    }

    return AboutScrollMetrics(
        heroTranslationDp = -28f * progress,
        version = part(0.05f, 0.08f),
        name = part(0.20f, 0.08f),
        icon = part(0.35f, 0.10f),
        backgroundAlpha = 1f - progress,
        titleAlpha = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f),
    )
}
