package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.kx.browser.engine.MediaPosition

class MediaPositionTest {
    @Test
    fun `uwzglednia czas od ostatniej informacji ze strony`() {
        val position = MediaPosition(position = 60.0, duration = 600.0, rate = 2.0, at = 1_000)
        assertEquals(80.0, position.offsetBy(10.0, now = 6_000, isPlaying = true), 0.001)
        assertEquals(70.0, position.offsetBy(10.0, now = 6_000, isPlaying = false), 0.001)
    }

    @Test
    fun `nie wychodzi poza film`() {
        val position = MediaPosition(position = 5.0, duration = 12.0, rate = 1.0, at = 0)
        assertEquals(0.0, position.offsetBy(-10.0, now = 0, isPlaying = false), 0.0)
        assertEquals(12.0, position.offsetBy(10.0, now = 0, isPlaying = false), 0.0)
    }

    @Test
    fun `transmisja na zywo nie ma konca`() {
        val position = MediaPosition(position = 5.0, duration = Double.POSITIVE_INFINITY, rate = 1.0, at = 0)
        assertEquals(15.0, position.offsetBy(10.0, now = 0, isPlaying = false), 0.0)
    }
}
