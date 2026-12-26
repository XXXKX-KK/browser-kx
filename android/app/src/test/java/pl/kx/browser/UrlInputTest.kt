package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.data.SearchEngine
import pl.kx.browser.data.UrlInput

class UrlInputTest {
    private fun resolve(input: String) = UrlInput.resolve(input, SearchEngine.DUCKDUCKGO)

    private fun assertSearch(input: String) =
        assertEquals(SearchEngine.DUCKDUCKGO.urlFor(input.trim()), resolve(input))

    @Test
    fun `adres bez protokolu dostaje https`() {
        assertEquals("https://github.com", resolve("github.com"))
        assertEquals("https://pl.wikipedia.org/wiki/Tor", resolve(" pl.wikipedia.org/wiki/Tor "))
        assertEquals("https://example.com:8443/x?y=1", resolve("example.com:8443/x?y=1"))
        assertEquals("https://żółw.pl", resolve("żółw.pl"))
    }

    @Test
    fun `pelny adres zostaje bez zmian`() {
        assertEquals("http://example.com/A", resolve("http://example.com/A"))
        assertEquals("HTTPS://example.com", resolve("HTTPS://example.com"))
    }

    @Test
    fun `adresy lokalne i onion ida po http`() {
        assertEquals("http://localhost:8080", resolve("localhost:8080"))
        assertEquals("http://192.168.1.1", resolve("192.168.1.1"))
        assertEquals("http://[::1]:80/", resolve("[::1]:80/"))
        assertEquals("http://abc.onion/x", resolve("abc.onion/x"))
    }

    @Test
    fun `reszta to wyszukiwanie`() {
        listOf("pogoda", "ile to jest 2.5", "3.14", "999.1.1.1", "jan@example.com", "co to jest tor?", "a..b", "https://")
            .forEach(::assertSearch)
    }

    @Test
    fun `niebezpieczne protokoly nie sa otwierane`() {
        listOf("javascript:alert(1)", "file:///etc/hosts", "data:text/html,x", "content://x/y").forEach(::assertSearch)
    }

    @Test
    fun `polskie znaki i symbole sa kodowane`() {
        val query = "za%C5%BC%C3%B3%C5%82%C4%87+%26+c%2B%2B"
        assertEquals("https://www.google.com/search?q=$query", UrlInput.resolve("zażółć & c++", SearchEngine.GOOGLE))
        // Kolory wyników są osobnymi ustawieniami i nie mogą skleić się z pytaniem.
        assertEquals("https://duckduckgo.com/?q=$query", resolve("zażółć & c++")?.substringBefore("&kae="))
    }

    @Test
    fun `puste nic nie robi`() = assertNull(resolve("   "))

    @Test
    fun `nazwa strony na kafelku`() {
        assertEquals("youtube.com", UrlInput.displayHost("https://www.youtube.com/watch?v=1"))
        assertEquals("about:blank", UrlInput.displayHost("about:blank"))
    }

    @Test
    fun `rozpoznaje strony sieci Tor`() {
        assertTrue(UrlInput.isOnion("http://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/?q=a"))
        assertTrue(UrlInput.isOnion("https://www.przyklad.ONION"))
        assertFalse(UrlInput.isOnion("https://example.com/strona.onion"))
        assertFalse(UrlInput.isOnion("https://onion.example.com/"))
    }
}
