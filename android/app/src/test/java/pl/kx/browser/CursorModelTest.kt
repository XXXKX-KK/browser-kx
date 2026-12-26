package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.tv.CursorModel

class CursorModelTest {
    private fun model() = CursorModel(density = 2f).apply { resize(1920, 1080) }

    private fun CursorModel.hold(seconds: Float, dirX: Int, dirY: Int): Float {
        var scrolled = 0f
        repeat((seconds * 60).toInt()) { scrolled += advance(1 / 60f, dirX, dirY).dy }
        return scrolled
    }

    @Test
    fun `zaczyna na srodku ekranu`() = with(model()) {
        assertEquals(960f, x, 0f)
        assertEquals(540f, y, 0f)
    }

    @Test
    fun `krotkie nacisniecie to maly przewidywalny krok`() = with(model()) {
        assertTrue(nudge(1, 0).isZero)
        hold(0.1f, 1, 0)
        assertEquals(988f, x, 0.1f)
        assertEquals(540f, y, 0f)
    }

    @Test
    fun `przytrzymanie przechodzi przez pol ekranu w rozsadnym czasie`() = with(model()) {
        hold(1.5f, 1, 0)
        assertEquals(1919f, x, 0f)
    }

    @Test
    fun `kursor nie wychodzi poza ekran a krawedz przewija`() = with(model()) {
        val down = hold(3f, 0, 1)
        assertEquals(1079f, y, 0f)
        assertTrue("w dół powinno być dodatnie: $down", down > 500f)
        val up = hold(3f, 0, -1)
        assertEquals(0f, y, 0f)
        assertTrue("w górę powinno być ujemne: $up", up < -500f)
    }

    @Test
    fun `na skos nie jest szybciej`() {
        val straight = model().apply { hold(0.5f, 1, 0) }
        val diagonal = model().apply { hold(0.5f, 1, 1) }
        assertTrue(diagonal.x < straight.x)
    }

    @Test
    fun `zacieta klatka nie przerzuca kursora`() = with(model()) {
        hold(0.2f, 1, 0)
        val before = x
        advance(5f, 1, 0)
        assertTrue(x - before < 150f)
    }

    @Test
    fun `zmiana rozmiaru zachowuje polozenie`() = with(model()) {
        resize(960, 540)
        assertEquals(480f, x, 0f)
        assertEquals(270f, y, 0f)
        resize(0, 0)
        assertEquals(480f, x, 0f)
    }

    @Test
    fun `na wolnym telewizorze kursor jedzie tak samo szybko`() {
        val smooth = model().apply { repeat(60) { advance(1 / 60f, 1, 0) } }
        val choppy = model().apply { repeat(10) { advance(1 / 10f, 1, 0) } }
        assertEquals(smooth.x, choppy.x, 60f)
    }
}
