package pl.kx.browser

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.kx.browser.data.DeviceReport

class ExitCauseTest {
    @Test
    fun `nazywa powody, na ktore uzytkownik nie mial wplywu`() {
        assertEquals("zabrakło pamięci", DeviceReport.exitCause(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals("błąd silnika stron", DeviceReport.exitCause(ApplicationExitInfo.REASON_CRASH_NATIVE))
    }

    @Test
    fun `pomija zwykle zamkniecie i aktualizacje`() {
        assertNull(DeviceReport.exitCause(ApplicationExitInfo.REASON_USER_REQUESTED))
        assertNull(DeviceReport.exitCause(ApplicationExitInfo.REASON_PACKAGE_UPDATED))
        assertNull(DeviceReport.exitCause(ApplicationExitInfo.REASON_EXIT_SELF))
    }
}
