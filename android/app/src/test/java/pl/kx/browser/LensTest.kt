package pl.kx.browser

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.kx.browser.data.GlassMode
import pl.kx.browser.ui.GlassTheme
import pl.kx.browser.ui.GlassTone
import pl.kx.browser.ui.Kx
import pl.kx.browser.ui.glass
import pl.kx.browser.ui.glassSource

/** Rysuje szkło prawdziwym programem graficznym i sprawdza, co z niego wyszło. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class LensTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun useGraphicsCard() {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
    }

    private fun glassOver(page: Color, tone: GlassTone): PixelMap {
        compose.setContent {
            GlassTheme(GlassMode.ON, isTv = false) {
                Box(Modifier.fillMaxSize().testTag("ekran")) {
                    Box(Modifier.fillMaxSize().glassSource(depth = 0).background(page))
                    Box(Modifier.fillMaxSize().padding(40.dp).glass(RoundedCornerShape(30.dp), tone))
                }
            }
        }
        return compose.onNodeWithTag("ekran").captureToImage().toPixelMap()
    }

    private fun PixelMap.center() = this[width / 2, height / 2]

    private fun contrast(text: Color, background: Color) = (text.luminance() + 0.05f) / (background.luminance() + 0.05f)

    private fun assertReadable(tone: GlassTone) {
        val background = glassOver(Color.White, tone).center()
        assertTrue("$background", contrast(Kx.TextMuted, background) >= 4.5f)
    }

    @Test
    fun `podpisy w panelu sa czytelne nad biala strona`() = assertReadable(GlassTone.Panel)

    @Test
    fun `podpisy w oknie sa czytelne nad biala strona`() = assertReadable(GlassTone.Dialog)

    @Test
    fun `szklo na tapecie jest przezroczyste i ma jasny brzeg`() {
        val violet = Color(0xFF4C1D95)
        val pixels = glassOver(violet, GlassTone.Control)
        val center = pixels.center()
        assertTrue("$center", center.blue in violet.blue..violet.blue + 0.06f && center.red in violet.red..violet.red + 0.06f)

        val column = pixels.width / 2
        val top = (0 until pixels.height / 2).maxOf { pixels[column, it].luminance() }
        assertTrue("$top", top > center.luminance() * 2)
    }
}
