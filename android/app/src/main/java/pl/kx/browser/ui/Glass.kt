package pl.kx.browser.ui

import android.app.ActivityManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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

/** Jak dokładnie to urządzenie rysuje szkło. */
enum class GlassQuality {
    /** Ciemne tło bez żadnego efektu. */
    Off,

    /** Rozmyte tło: na telewizory i starsze telefony. */
    Blur,

    /** Przezroczysta soczewka, która wygina obraz przy krawędziach. */
    Lens;

    companion object {
        /** Programy graficzne, na których stoi soczewka, są w systemie od Androida 13. Telewizor ma na nie za słaby układ. */
        fun of(isOn: Boolean, sdk: Int, isTv: Boolean) = when {
            !isOn -> Off
            sdk >= 33 && !isTv -> Lens
            else -> Blur
        }
    }
}

/** To, co prześwituje przez szkło, i sposób, w jaki to urządzenie je rysuje. */
class GlassScene(val quality: GlassQuality) {
    val isOn get() = quality != GlassQuality.Off
    internal val blurred = HazeState()
    internal val backdrop = Backdrop()
}

val LocalGlass = staticCompositionLocalOf { GlassScene(GlassQuality.Off) }

/**
 * Rodzaje szkła. [shade] przyciemnia to, co widać pod spodem, i zostawia jego kolory, a [tint] wyrównuje tło pod
 * tekstem. Razem utrzymują czytelność nawet nad całkiem białą stroną. [solid] zastępuje szkło, gdy jest wyłączone,
 * a [lens] opisuje je na telefonach, które potrafią wyginać obraz.
 */
enum class GlassTone(internal val shade: Color?, internal val tint: Color, internal val solid: Color, internal val lens: LensStyle) {
    /** Leży na tapecie, której rozmycie niewiele by zmieniło, więc go nie liczy. */
    Control(
        shade = null, tint = Color(0x14FFFFFF), solid = Color(0xFF211C2E),
        LensStyle(sees = 0, blur = 0.dp, bezel = 18.dp, bend = 34.dp, dim = Color.White, veil = 0.03f),
    ),

    /** Kafelek z logo strony: ciemniejszy, żeby kolory marek były wyraźne. */
    Tile(
        shade = null, tint = Color(0x59181226), solid = Color(0xFF241D36),
        LensStyle(sees = 0, blur = 0.dp, bezel = 13.dp, bend = 24.dp, dim = Color(0xFFBFBFBF), veil = 0.03f),
    ),
    Panel(
        shade = Color(0xFF463B66), tint = Color(0x66120C22), solid = Color(0xF2141020),
        LensStyle(sees = 1, blur = 9.dp, bezel = 28.dp, bend = 60.dp, dim = Color(0xFF42385C), veil = 0.03f),
    ),
    Dialog(
        shade = Color(0xFF403560), tint = Color(0x80120C22), solid = Color(0xFA191426),
        LensStyle(sees = 1, blur = 11.dp, bezel = 24.dp, bend = 44.dp, dim = Color(0xFF3A3152), veil = 0.03f),
    ),
}

@Composable
fun GlassTheme(mode: GlassMode, isTv: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isLowRam = remember { context.getSystemService<ActivityManager>()?.isLowRamDevice == true }
    val quality = GlassQuality.of(mode.isGlassOn(Build.VERSION.SDK_INT, isLowRam), Build.VERSION.SDK_INT, isTv)
    val scene = remember(quality) { GlassScene(quality) }
    CompositionLocalProvider(LocalGlass provides scene, content = content)
}

/** Szklana powierzchnia: soczewka albo rozmyte tło z połyskiem i jasną krawędzią. */
@Composable
fun Modifier.glass(shape: RoundedCornerShape, tone: GlassTone): Modifier {
    val scene = LocalGlass.current
    return if (Build.VERSION.SDK_INT >= 33 && scene.quality == GlassQuality.Lens) lens(scene.backdrop, shape, tone.lens).clip(shape)
    else blurredGlass(scene, shape, tone)
}

@Composable
private fun Modifier.blurredGlass(scene: GlassScene, shape: RoundedCornerShape, tone: GlassTone): Modifier {
    val style = remember(tone) {
        HazeBlurStyle {
            blurRadius(20.dp)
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
        else -> clipped.hazeBlur(HazeInput.Sources(scene.blurred), style, HazePerformanceMode.Performance)
    }
    return surface.background(GlassSheen).border(1.dp, GlassEdge, shape)
}

/** Oznacza to, co ma prześwitywać przez szkło. Wyższa [depth] leży bliżej patrzącego. */
@Composable
fun Modifier.glassSource(depth: Int): Modifier {
    val scene = LocalGlass.current
    return when (scene.quality) {
        GlassQuality.Off -> this
        GlassQuality.Blur -> hazeSource(scene.blurred, zIndex = depth.toFloat())
        GlassQuality.Lens -> lensSource(scene.backdrop, depth)
    }
}

private val GlassSheen = Brush.verticalGradient(0f to Color(0x14FFFFFF), 0.35f to Color(0x05FFFFFF), 1f to Color(0x0AFFFFFF))

/** Światło pada z lewej góry i odbija się w przeciwległym rogu. */
private val GlassEdge = Brush.linearGradient(
    0f to Color(0xB3FFFFFF), 0.3f to Color(0x38FFFFFF), 0.7f to Color(0x24FFFFFF), 1f to Color(0x80FFFFFF),
)

/** Element wskazany pilotem: rozświetla się jak szkło, na które padło światło. */
fun Modifier.lit(shape: RoundedCornerShape): Modifier =
    background(Brush.verticalGradient(listOf(Color(0x59D9C6FF), Color(0x2EB794FF))), shape)
        .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xF2FFFFFF), Color(0x99B794FF))), shape)

/**
 * Zdjęcie otwartej strony dla szkła. Na ekranie go nie widać (poza jednym pikselem), bo tam jest prawdziwa strona:
 * silnik rysuje ją na osobnej warstwie, której szkło nie potrafi podejrzeć.
 */
@Composable
fun PageBehindGlass(image: ImageBitmap, modifier: Modifier) = Image(
    image, contentDescription = null,
    modifier.drawWithContent { clipRect(0f, 0f, 1f, 1f) { this@drawWithContent.drawContent() } }.glassSource(depth = 1),
    contentScale = ContentScale.FillBounds,
)
