package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.kx.browser.data.SiteLogo

class SiteLogoTest {
    @Test
    fun `każda strona na start ma swoje logo`() =
        Browser.DEFAULT_BOOKMARKS.forEach { (title, url) -> assertNotNull(title, SiteLogo.of(url)) }

    @Test
    fun `wersja na telefon ma to samo logo`() = assertEquals(SiteLogo.YOUTUBE, SiteLogo.of("https://m.youtube.com/watch?v=1"))

    @Test
    fun `inna usługa i podszywająca się strona nie dostają cudzego logo`() {
        assertNull(SiteLogo.of("https://mail.google.com/"))
        assertNull(SiteLogo.of("https://facebook.com.zly.pl/"))
        assertNull(SiteLogo.of("https://zlyfacebook.com/"))
    }
}
