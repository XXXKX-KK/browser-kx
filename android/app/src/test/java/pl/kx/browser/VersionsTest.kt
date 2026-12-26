package pl.kx.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.data.Versions

class VersionsTest {
    @Test
    fun `porownuje liczby a nie tekst`() {
        assertTrue(Versions.isNewer("v0.10.0", "0.9.0"))
        assertTrue(Versions.isNewer("1.0.1", "1.0"))
        assertFalse(Versions.isNewer("1.0", "1.0.0"))
        assertFalse(Versions.isNewer("0.9", "1.0"))
    }

    @Test
    fun `nieznany format nie jest aktualizacja`() = assertFalse(Versions.isNewer("nightly", "1.0"))
}
