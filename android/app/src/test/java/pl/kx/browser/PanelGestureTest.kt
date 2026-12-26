package pl.kx.browser

import android.app.Application
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import pl.kx.browser.data.GlassMode
import pl.kx.browser.ui.GlassTheme
import pl.kx.browser.ui.KxPanel
import pl.kx.browser.ui.KxRow
import pl.kx.browser.ui.KxTheme
import pl.kx.browser.ui.PanelHost

/** Panel na telefonie: idzie za palcem, wraca puszczony wcześnie i zamyka się machnięciem. */
@RunWith(ParameterizedRobolectricTestRunner::class)
// Zwykła aplikacja zamiast naszej, żeby test nie uruchamiał silnika przeglądarki.
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class PanelGestureTest(private val animationScale: Float) {
    companion object {
        /** Zero to systemowe „Usuń animacje”. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "animacje {0}")
        fun scales() = listOf(1f, 0f)
    }

    @get:Rule
    val compose = createComposeRule(object : MotionDurationScale {
        override val scaleFactor get() = animationScale
    })

    private var panel by mutableStateOf<String?>("menu")
    private var closed = 0

    @Before
    fun open() {
        compose.setContent {
            KxTheme {
                GlassTheme(GlassMode.OFF, isTv = false) {
                    val close = { closed++; panel = null }
                    PanelHost(panel, isTv = false, isLarge = { false }, close) {
                        KxPanel("Tytuł", isTv = false, close) {
                            LazyColumn { items(14) { KxRow("Pozycja $it", {}) } }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun swipe(distance: Float, millis: Long) {
        compose.onNodeWithText("Pozycja 7").performTouchInput { swipe(center, center + Offset(0f, distance), millis) }
        compose.waitForIdle()
    }

    private fun assertClosed() {
        compose.onAllNodesWithText("Pozycja 7").assertCountEquals(0)
        assertEquals(1, closed)
    }

    @Test
    fun `szybkie machniecie zamyka`() {
        swipe(700f, 100)
        assertClosed()
    }

    @Test
    fun `krotkie ale szybkie machniecie zamyka`() {
        // Mniej niż próg odległości, więc decyduje sama prędkość.
        swipe(120f, 50)
        assertClosed()
    }

    @Test
    fun `machniecie po powrocie panelu tez zamyka`() {
        compose.onNodeWithText("Pozycja 7").performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, 50f)) }
            moveBy(Offset(0f, -240f))
            advanceEventTime(1000)
            up()
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Pozycja 7").assertCountEquals(1)
        swipe(700f, 100)
        assertClosed()
    }

    @Test
    fun `powolne przeciagniecie daleko zamyka`() {
        swipe(1500f, 1500)
        assertClosed()
    }

    /** Ciągnie po 100 px z przerwami, więc w chwili puszczenia palec stoi. */
    private fun dragAndHold(distance: Int, pauseMillis: Long) {
        compose.onNodeWithText("Pozycja 7").performTouchInput {
            down(center)
            repeat(distance / 100) { moveBy(Offset(0f, 100f), pauseMillis) }
            advanceEventTime(pauseMillis)
            up()
        }
        compose.waitForIdle()
    }

    // Gdy palec stoi, o wyniku decyduje połowa drogi, a nie prędkość.
    @Test
    fun `zatrzymanie przed polowa wraca`() {
        dragAndHold(700, pauseMillis = 270)
        compose.onAllNodesWithText("Pozycja 7").assertCountEquals(1)
        assertEquals(0, closed)
    }

    @Test
    fun `zatrzymanie za polowa zamyka`() {
        dragAndHold(1500, pauseMillis = 270)
        assertClosed()
    }

    @Test
    fun `krotkie przeciagniecie nie zamyka`() {
        swipe(60f, 600)
        compose.onAllNodesWithText("Pozycja 7").assertCountEquals(1)
        assertEquals(0, closed)
    }
}
