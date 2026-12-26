package pl.kx.browser.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp

/** Warstwy leżące pod szkłem, od najniższej: tapeta, a na niej strona albo ekran startowy. */
class Backdrop {
    internal class Source(val depth: Int, val layer: GraphicsLayer) {
        var position by mutableStateOf(Offset.Zero)
    }

    internal val sources = mutableStateListOf<Source>()
}

/**
 * Jak soczewka zmienia to, co jest pod nią. [bezel] to szerokość krawędzi, która wygina obraz, a [bend] mówi, jak mocno.
 * [dim] mówi, co zostaje z bieli pod tekstem, a [sees] ogranicza widziane warstwy: szkło nie może widzieć warstwy, w której leży.
 */
internal class LensStyle(val sees: Int, val blur: Dp, val bezel: Dp, val bend: Dp, val dim: Color, val veil: Float)

/** Zapamiętuje narysowany obraz, żeby szkło mogło go pokazać jeszcze raz, wygięty. */
@Composable
internal fun Modifier.lensSource(backdrop: Backdrop, depth: Int): Modifier {
    val layer = rememberGraphicsLayer()
    val source = remember(layer, depth) { Backdrop.Source(depth, layer) }
    DisposableEffect(backdrop, source) {
        backdrop.sources.add(backdrop.sources.count { it.depth <= depth }, source)
        onDispose { backdrop.sources.remove(source) }
    }
    return onGloballyPositioned { source.position = it.positionOnScreen() }.drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }
}

/** Przezroczyste szkło: środek jest czysty, a krawędź załamuje światło i ma cienki, jasny brzeg. */
@RequiresApi(33)
@Composable
internal fun Modifier.lens(backdrop: Backdrop, shape: RoundedCornerShape, style: LensStyle): Modifier {
    var position by remember { mutableStateOf(Offset.Zero) }
    val shader = remember { RuntimeShader(LENS) }
    return onGloballyPositioned { position = it.positionOnScreen() }.drawWithCache {
        val layer = obtainGraphicsLayer()
        layer.renderEffect = lensEffect(shader, shape, style).asComposeRenderEffect()
        onDrawWithContent {
            layer.record {
                backdrop.sources.forEach { source ->
                    if (source.depth > style.sees) return@forEach
                    val offset = source.position - position
                    translate(offset.x, offset.y) { drawLayer(source.layer) }
                }
            }
            drawLayer(layer)
            drawContent()
        }
    }
}

@RequiresApi(33)
private fun CacheDrawScope.lensEffect(shader: RuntimeShader, shape: RoundedCornerShape, style: LensStyle): RenderEffect {
    val radius = shape.topStart.toPx(size, this).coerceAtMost(size.minDimension / 2)
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("bezel", style.bezel.toPx().coerceIn(1f, radius.coerceAtLeast(1f)))
    shader.setFloatUniform("bend", style.bend.toPx().coerceAtMost(size.minDimension / 2))
    shader.setFloatUniform("rim", density)
    shader.setFloatUniform("dim", style.dim.red, style.dim.green, style.dim.blue)
    shader.setFloatUniform("veil", style.veil)
    val blur = style.blur.toPx()
    val lens = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
    return if (blur == 0f) lens else RenderEffect.createChainEffect(lens, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
}

/**
 * Obraz przy krawędzi pobierany jest z głębi szkła, tym dalej, im bliżej brzegu. Dlatego linie zawijają się tam
 * jak w grubej soczewce. Barwy uginają się odrobinę różnie, stąd delikatna tęcza na załamaniach.
 */
private const val LENS = """
uniform shader backdrop;
uniform float2 size;
uniform float radius;
uniform float bezel;
uniform float bend;
uniform float rim;
uniform float3 dim;
uniform float veil;

half4 main(float2 xy) {
    float2 p = xy - size * 0.5;
    float2 q = abs(p) - size * 0.5 + radius;
    float depth = radius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
    float2 side = q.x > 0.0 && q.y > 0.0 ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 normal = side * sign(p);

    float edge = clamp(1.0 - depth / bezel, 0.0, 1.0);
    float2 shift = normal * bend * (1.0 - sqrt(1.0 - edge * edge));
    half3 color = half3(backdrop.eval(xy - shift * 0.94).r, backdrop.eval(xy - shift).g, backdrop.eval(xy - shift * 1.06).b);
    // Jasną stronę ściemnia aż do [dim], a ciemne tło zostawia prawie bez zmian, żeby panel nie robił się czarny.
    half luma = dot(color, half3(0.299, 0.587, 0.114));
    color = color * half3(dim / (dim + (1.0 - dim) * luma)) + veil;

    float facing = dot(normal, float2(-0.45, -0.893));
    float light = 0.28 + 0.72 * facing * facing;
    color += half3(edge * edge * edge * 0.10 * light);
    float line = 1.0 - smoothstep(rim * 0.4, rim * 1.6, depth);
    color = mix(color, min(color * 1.5 + 0.42, half3(1.0)), line * light);

    float alpha = clamp(depth + 0.5, 0.0, 1.0);
    return half4(min(color, half3(1.0)) * alpha, alpha);
}
"""
