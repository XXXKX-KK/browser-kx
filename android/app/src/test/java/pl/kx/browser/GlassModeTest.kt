package pl.kx.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.data.GlassMode
import pl.kx.browser.ui.GlassQuality

class GlassModeTest {
    @Test
    fun `automat wlacza szklo tylko tam, gdzie bedzie plynne`() {
        assertTrue(GlassMode.AUTO.isGlassOn(sdk = 34, isLowRam = false))
        assertTrue(GlassMode.AUTO.isGlassOn(sdk = 31, isLowRam = false))
        assertFalse(GlassMode.AUTO.isGlassOn(sdk = 30, isLowRam = false))
        assertFalse(GlassMode.AUTO.isGlassOn(sdk = 34, isLowRam = true))
    }

    @Test
    fun `wybor uzytkownika ma pierwszenstwo`() {
        assertTrue(GlassMode.ON.isGlassOn(sdk = 28, isLowRam = true))
        assertFalse(GlassMode.OFF.isGlassOn(sdk = 36, isLowRam = false))
    }

    @Test
    fun `soczewka tylko na telefonie z nowszym Androidem`() {
        assertEquals(GlassQuality.Lens, GlassQuality.of(isOn = true, sdk = 33, isTv = false))
        assertEquals(GlassQuality.Blur, GlassQuality.of(isOn = true, sdk = 32, isTv = false))
        assertEquals(GlassQuality.Blur, GlassQuality.of(isOn = true, sdk = 36, isTv = true))
        assertEquals(GlassQuality.Off, GlassQuality.of(isOn = false, sdk = 36, isTv = false))
    }
}
