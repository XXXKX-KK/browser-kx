package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.kx.browser.data.IconLinks

class IconLinksTest {
    private fun find(html: String) = IconLinks.find(html, "https://www.onet.pl/sport/")

    @Test
    fun `największa ikona jest pierwsza, a na końcu zostaje favicon`() = assertEquals(
        listOf("https://cdn.pl/228.png", "https://www.onet.pl/60.png", "https://www.onet.pl/sport/32.png", "https://www.onet.pl/favicon.ico"),
        find(
            """<link rel="icon" href="32.png" sizes="32x32"><link rel="apple-touch-icon" sizes="60x60" href="/60.png">
               <link rel="shortcut icon" href="https://cdn.pl/228.png" sizes="228x228">""",
        ),
    )

    @Test
    fun `duża ikona na telefon wygrywa z małą, a olbrzymia jest dalej`() = assertEquals(
        listOf("https://www.onet.pl/dotyk.png", "https://www.onet.pl/mala.ico", "https://www.onet.pl/favicon.ico"),
        find("<LINK REL='icon' HREF='/mala.ico'><link rel=apple-touch-icon href=/dotyk.png>"),
    )

    @Test
    fun `pomija svg i inne odnośniki`() = assertEquals(
        listOf("https://www.onet.pl/favicon.ico"),
        find("""<link rel="icon" href="/i.svg?v=2"><link rel="stylesheet" href="/a.css"><link rel="mask-icon" href="/m.png"><link rel="icon" href="">"""),
    )

    @Test
    fun `nie sięga poza internet`() = assertEquals(
        listOf("https://www.onet.pl/favicon.ico"),
        find("""<link rel="icon" href="file:///data/x.png"><link rel="icon" href="data:image/png;base64,AAAA">"""),
    )

    @Test
    fun `odczytuje znaki zapisane kodem`() =
        assertEquals("https://www.onet.pl/i.png?a=1&b=2", find("""<link rel="icon" href="/i.png?a=1&amp;b=2">""").first())
}
