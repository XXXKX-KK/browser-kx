package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.data.FileNames

class FileNamesTest {
    private val url = "https://example.com/dl/BrowserKX.apk?token=1"

    @Test
    fun `nazwa z naglowka`() {
        assertEquals("a b.pdf", FileNames.choose(url, "attachment; filename=\"a b.pdf\"", null))
        assertEquals("x.zip", FileNames.choose(url, "attachment; filename=x.zip; size=3", null))
        assertEquals("żółw.txt", FileNames.choose(url, "attachment; filename=\"z.txt\"; filename*=UTF-8''%C5%BC%C3%B3%C5%82w.txt", null))
    }

    @Test
    fun `nazwa z adresu i rozszerzenie z typu`() {
        assertEquals("BrowserKX.apk", FileNames.choose(url, null, "apk"))
        assertEquals("raport.pdf", FileNames.choose("https://example.com/raport", null, "pdf"))
        assertEquals("pobrany-plik.bin", FileNames.choose("https://example.com/", null, "bin"))
        assertEquals("pobrany-plik", FileNames.choose("blob:https://example.com/123", null, null))
    }

    @Test
    fun `nie da sie wyjsc poza folder pobranych`() {
        assertEquals("passwd", FileNames.choose(url, "attachment; filename=\"../../etc/passwd\"", null))
        assertEquals("evil.exe", FileNames.choose(url, "attachment; filename=\"C:\\\\Windows\\\\evil.exe\"", null))
        assertEquals("htaccess", FileNames.choose(url, "attachment; filename=\"..htaccess\"", null))
        assertEquals("passwd", FileNames.choose(url, "attachment; filename*=UTF-8''..%2F..%2Fpasswd", null))
    }

    @Test
    fun `ukryte znaki odwracajace tekst sa usuwane`() {
        assertEquals("fotagpj.apk", FileNames.choose(url, "attachment; filename=\"fota\u202Egpj.apk\"", null))
    }

    @Test
    fun `dluga nazwa zachowuje rozszerzenie`() {
        val name = FileNames.choose(url, "attachment; filename=\"${"a".repeat(400)}.apk\"", null)
        assertTrue(name.length <= 120)
        assertTrue(name.endsWith(".apk"))
    }
}
