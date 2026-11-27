package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun AboutAmbientMiuix(motion: State<AboutScrollMetrics>) {
    val palette =
        when {
            LocalTaildroidColorMode.current == ColorMode.Amoled -> AmoledAmbient
            LocalTaildroidDarkTheme.current -> DarkAmbient
            else -> LightAmbient
        }
    val surface = MiuixTheme.colorScheme.surface
    val base = remember(palette, surface) { Brush.verticalGradient(0f to palette.top, 0.48f to palette.middle, 0.84f to surface) }
    val orbs =
        remember(palette) {
            palette.orbs.map { color ->
                Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = Offset.Zero, radius = 1f)
            }
        }
    val visible by remember(motion) { derivedStateOf { motion.value.backgroundAlpha > 0f } }
    if (!visible) return
    val phase by rememberInfiniteTransition(label = "HyperOS ambient").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 24000, easing = LinearEasing)),
        label = "Orb drift",
    )
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = motion.value.backgroundAlpha }) {
        if (size.isEmpty()) return@Canvas
        drawRect(base)
        val angle = phase
        val width = size.width
        val height = size.height
        OrbGeometry.forEachIndexed { index, orb ->
            val drift = angle + index * 1.7f
            val breathe = 1f + 0.035f * sin(drift)
            withTransform({
                translate((orb.x + 0.03f * sin(drift)) * width, (orb.y + 0.02f * cos(drift)) * height)
                scale(orb.radiusX * width * breathe, orb.radiusY * height * breathe, Offset.Zero)
            }) {
                drawCircle(orbs[index], radius = 1f, center = Offset.Zero)
            }
        }
    }
}

private data class Orb(
    val x: Float,
    val y: Float,
    val radiusX: Float,
    val radiusY: Float,
)

private val OrbGeometry =
    listOf(
        Orb(0.18f, 0.12f, 0.77f, 0.46f),
        Orb(0.85f, 0.18f, 0.62f, 0.41f),
        Orb(0.51f, 0.42f, 0.62f, 0.36f),
        Orb(0.73f, 0.25f, 0.42f, 0.31f),
        Orb(0.24f, 0.34f, 0.48f, 0.34f),
    )

private data class AmbientPalette(
    val top: Color,
    val middle: Color,
    val orbs: List<Color>,
)

private val LightAmbient =
    AmbientPalette(
        top = Color(0xFFDDEAFF),
        middle = Color(0xFFEDF2FC),
        orbs = listOf(Color(0x8F82B8FF), Color(0x70B098FF), Color(0x5784D6FF), Color(0x52FFC6E0), Color(0x4778BCFF)),
    )
private val DarkAmbient =
    AmbientPalette(
        top = Color(0xFF162244),
        middle = Color(0xFF141927),
        orbs = listOf(Color(0x7A316CF4), Color(0x66744FE8), Color(0x472494C4), Color(0x3D9A5CF0), Color(0x38388CFF)),
    )
private val AmoledAmbient =
    AmbientPalette(
        top = Color(0xFF101933),
        middle = Color(0xFF090C14),
        orbs = listOf(Color(0x6B2A5EDE), Color(0x576642D6), Color(0x381C80B2), Color(0x2E844CE0), Color(0x2E307CF0)),
    )
