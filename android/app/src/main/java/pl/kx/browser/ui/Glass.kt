package pl.kx.browser.ui

import android.app.ActivityManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import pl.kx.browser.data.GlassMode

/** To, co prześwituje przez szkło, i decyzja, czy to urządzenie w ogóle je rysuje. */
class GlassScene(val isOn: Boolean) {
    val backdrop = HazeState()
}

val LocalGlass = staticCompositionLocalOf { GlassScene(isOn = false) }

/**
 * Rodzaje szkła. [shade] przyciemnia to, co widać pod spodem, i zostawia jego kolory, a [tint] wyrównuje tło pod
 * tekstem. Razem utrzymują czytelność nawet nad całkiem białą stroną. [solid] zastępuje szkło, gdy jest wyłączone.
 */
enum class GlassTone(internal val shade: Color?, internal val tint: Color, internal val solid: Color) {
    /** Leży na gładkiej poświacie, której rozmycie niczego by nie zmieniło, więc go nie liczy. */
    Control(shade = null, tint = Color(0x14FFFFFF), solid = Color(0xFF211C2E)),
    Panel(shade = Color(0xFF463B66), tint = Color(0x66120C22), solid = Color(0xF2141020)),
    Dialog(shade = Color(0xFF403560), tint = Color(0x80120C22), solid = Color(0xFA191426)),
}

@Composable
fun GlassTheme(mode: GlassMode, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isLowRam = remember { context.getSystemService<ActivityManager>()?.isLowRamDevice == true }
    val isOn = mode.isGlassOn(Build.VERSION.SDK_INT, isLowRam)
    val scene = remember(isOn) { GlassScene(isOn) }
    CompositionLocalProvider(LocalGlass provides scene, content = content)
}

/**
 * Szklana powierzchnia: rozmyte tło, połysk od góry i jasna krawędź.
 *
 * Celowo bez programów graficznych załamujących światło. Ich pierwsze użycie zatrzymywało całą aplikację
 * na kilka sekund, a różnicy prawie nie było widać.
 */
@Composable
fun Modifier.glass(shape: RoundedCornerShape, tone: GlassTone): Modifier {
    val scene = LocalGlass.current
    val style = remember(tone) {
        HazeBlurStyle {
            blurRadius(28.dp)
            noiseFactor(0f)
            backgroundColor(Kx.Background)
            colorEffects(listOfNotNull(tone.shade?.let { HazeColorEffect.tint(it, BlendMode.Multiply) }, HazeColorEffect.tint(tone.tint)))
            fallbackColorEffect(HazeColorEffect.tint(tone.solid))
        }
    }
    val clipped = clip(shape)
    val surface = when {
        !scene.isOn -> clipped.background(tone.solid)
        tone.shade == null -> clipped.background(tone.tint)
        else -> clipped.hazeBlur(HazeInput.Sources(scene.backdrop), style, HazePerformanceMode.Performance)
    }
    return surface.background(GlassSheen).border(1.dp, GlassEdge, shape)
}

private val GlassSheen = Brush.verticalGradient(0f to Color(0x1AFFFFFF), 0.35f to Color(0x08FFFFFF), 1f to Color(0x0FFFFFFF))

/** Światło pada z lewej góry i odbija się w przeciwległym rogu. */
private val GlassEdge = Brush.linearGradient(
    0f to Color(0x8CFFFFFF), 0.3f to Color(0x2EFFFFFF), 0.7f to Color(0x1AFFFFFF), 1f to Color(0x66FFFFFF),
)

/** Element wskazany pilotem: rozświetla się jak szkło, na które padło światło. */
fun Modifier.lit(shape: RoundedCornerShape): Modifier =
    background(Brush.verticalGradient(listOf(Color(0x59D9C6FF), Color(0x2EB794FF))), shape)
        .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xF2FFFFFF), Color(0x99B794FF))), shape)

/** Czerń z fioletowymi smugami światła. Leży pod wszystkim i to ona prześwituje przez szkło. */
@Composable
fun Aurora(isPrivate: Boolean, modifier: Modifier = Modifier) {
    val colors = if (isPrivate) PrivateLights else Lights
    Spacer(
        modifier.hazeSource(LocalGlass.current.backdrop, zIndex = 0f).drawWithCache {
            val reach = maxOf(size.width, size.height)
            val lights = listOf(
                Brush.radialGradient(listOf(colors[0], Color.Transparent), Offset(size.width * 0.12f, -reach * 0.08f), reach * 0.62f),
                Brush.radialGradient(listOf(colors[1], Color.Transparent), Offset(size.width * 0.98f, size.height * 0.18f), reach * 0.42f),
                Brush.radialGradient(listOf(colors[2], Color.Transparent), Offset(size.width * 0.62f, size.height * 1.12f), reach * 0.5f),
            )
            onDrawBehind {
                drawRect(Kx.Background)
                lights.forEach { drawRect(it) }
            }
        },
    )
}

private val Lights = listOf(Color(0x997C3AED), Color(0x59A21CAF), Color(0x734F46E5))
private val PrivateLights = listOf(Color(0x4D475569), Color(0x33334155), Color(0x402E3A59))

/**
 * Zdjęcie otwartej strony dla szkła. Na ekranie go nie widać (poza jednym pikselem), bo tam jest prawdziwa strona:
 * silnik rysuje ją na osobnej warstwie, której szkło nie potrafi podejrzeć.
 */
@Composable
fun PageBehindGlass(image: ImageBitmap, modifier: Modifier) = Image(
    image, contentDescription = null,
    modifier.drawWithContent { clipRect(0f, 0f, 1f, 1f) { this@drawWithContent.drawContent() } }
        .hazeSource(LocalGlass.current.backdrop, zIndex = 1f),
    contentScale = ContentScale.FillBounds,
)
