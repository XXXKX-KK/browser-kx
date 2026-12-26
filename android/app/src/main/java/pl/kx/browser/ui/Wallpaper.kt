package pl.kx.browser.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * Czerń z fioletową poświatą i wstęgami jedwabiu. Leży pod wszystkim i to ona prześwituje przez szkło:
 * na gładkim tle nie byłoby widać, że szkło cokolwiek wygina.
 */
@Composable
fun Wallpaper(isPrivate: Boolean, isTor: Boolean, modifier: Modifier = Modifier) {
    val colors = if (isTor) TorColors else if (isPrivate) PrivateColors else Colors
    Spacer(
        // Obraz jest nieruchomy, więc karta graficzna rysuje go raz i potem tylko przekleja.
        modifier.glassSource(depth = 0).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val reach = maxOf(size.width, size.height)
            fun light(color: Color, x: Float, y: Float, radius: Float) =
                Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(x, y), radius)

            val lights = listOf(
                light(colors.lights[0], size.width * 0.12f, -reach * 0.08f, reach * 0.62f),
                light(colors.lights[1], size.width * 0.98f, size.height * 0.18f, reach * 0.42f),
                light(colors.lights[2], size.width * 0.62f, size.height * 1.12f, reach * 0.5f),
            )
            val ribbons = List(RIBBONS) { ribbon(it, colors) }
            onDrawBehind {
                drawRect(Kx.Background)
                lights.forEach { drawRect(it) }
                ribbons.forEach {
                    drawPath(it.body, it.silk)
                    drawPath(it.ridge, it.shine, style = Stroke(1.2.dp.toPx()))
                }
            }
        },
    )
}

private const val RIBBONS = 8
private const val STEPS = 48

private class Ribbon(val ridge: Path, val body: Path, val silk: Brush, val shine: Brush)

/** Wstęga ma jasny grzbiet, a niżej ginie w czerni. Następna częściowo ją zasłania. */
private fun CacheDrawScope.ribbon(index: Int, colors: WallpaperColors): Ribbon {
    val order = index / (RIBBONS - 1f)
    val width = size.width
    val points = List(STEPS + 1) { step ->
        val x = step / STEPS.toFloat()
        val y = -0.02f + order * 0.98f + 0.085f * sin(x * 3.2f + order * 4.6f) + 0.03f * sin(x * 7.1f - order * 6.3f + 1.1f)
        Offset(x * width, y * size.height)
    }
    val thickness = size.height * (0.10f + 0.05f * sin(order * 9f))
    val ridge = line(points)
    val body = line(points + points.asReversed().map { it.copy(y = it.y + thickness) }).apply { close() }
    val glow = 0.5f + 0.5f * sin(order * 11f + 0.9f)
    val color = colors.silk[index % colors.silk.size]
    val silk = Brush.linearGradient(
        0f to color.copy(alpha = 0.34f * (0.25f + glow * 0.75f)), 0.45f to color.copy(alpha = 0.09f), 1f to Kx.Background.copy(alpha = 0.7f),
        start = Offset(width * (0.1f + 0.5f * glow), points.minOf { it.y }),
        end = Offset(width * (0.35f + 0.5f * glow), points.maxOf { it.y } + thickness),
    )
    val shine = Brush.horizontalGradient(
        0f to colors.shine.copy(alpha = 0.05f), 0.25f + 0.5f * glow to colors.shine.copy(alpha = 0.16f + 0.44f * glow),
        1f to colors.shine.copy(alpha = 0.06f),
    )
    return Ribbon(ridge, body, silk, shine)
}

private fun line(points: List<Offset>) = Path().apply {
    moveTo(points[0].x, points[0].y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
}

private class WallpaperColors(val lights: List<Color>, val silk: List<Color>, val shine: Color)

private val Colors = WallpaperColors(
    lights = listOf(Color(0x6B7C3AED), Color(0x3DA21CAF), Color(0x574F46E5)),
    silk = listOf(Color(0xFF8B5CF6), Color(0xFFA855F7), Color(0xFF6D5BFF), Color(0xFFC04BD6)),
    shine = Color(0xFFE9DDFF),
)

/** Zieleń przebija przez fiolet: to wciąż ta sama przeglądarka, ale z Torem. */
private val TorColors = WallpaperColors(
    lights = listOf(Color(0x5C0E9F6E), Color(0x47066F5B), Color(0x4D4F46E5)),
    silk = listOf(Color(0xFF10B981), Color(0xFF0D9488), Color(0xFF7C5CF6), Color(0xFF34D399)),
    shine = Color(0xFFD1FAE5),
)

/** Karta prywatna jest szara, żeby nie pomylić jej ze zwykłą. */
private val PrivateColors = WallpaperColors(
    lights = listOf(Color(0x33475569), Color(0x26334155), Color(0x332E3A59)),
    silk = listOf(Color(0xFF64748B), Color(0xFF475569), Color(0xFF5B6785), Color(0xFF52525B)),
    shine = Color(0xFFCBD5E1),
)
