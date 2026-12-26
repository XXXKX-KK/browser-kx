package pl.kx.browser

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.kx.browser.voice.VoiceSession
import pl.kx.browser.voice.VoiceState

class VoiceSessionTest {
    private val heard = mutableListOf<String>()
    private var windowsOpened = 0

    private fun session(hasSystemWindow: Boolean = false) = VoiceSession(heard::add) {
        if (hasSystemWindow) windowsOpened++
        hasSystemWindow
    }

    private fun failure(session: VoiceSession) = (session.state as VoiceState.Failed).message

    @Test
    fun `pokazuje tekst na biezaco i otwiera gotowy`() {
        val session = session()
        assertEquals(VoiceState.Starting, session.state)
        session.onReady()
        assertEquals(VoiceState.Listening(), session.state)
        session.onPartial("pogoda")
        assertEquals(VoiceState.Listening("pogoda"), session.state)
        session.onResult(" pogoda na jutro ")
        assertEquals(listOf("pogoda na jutro"), heard)
    }

    @Test
    fun `pusty wynik koncowy nie gubi tego, co juz bylo widac`() {
        val session = session()
        session.onPartial("onet.pl")
        session.onResult(null)
        assertEquals(listOf("onet.pl"), heard)
    }

    @Test
    fun `cisza prosi o powtorzenie`() {
        listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT).forEach { code ->
            val session = session(hasSystemWindow = true)
            session.onReady()
            session.onError(code)
            assertEquals(VoiceSession.NOTHING_HEARD, failure(session))
        }
        assertEquals(0, windowsOpened)
        assertTrue(heard.isEmpty())
    }

    @Test
    fun `brak internetu jest nazwany wprost`() {
        val session = session(hasSystemWindow = true)
        session.onError(SpeechRecognizer.ERROR_NETWORK)
        assertTrue(failure(session).contains("internet"))
        assertEquals(0, windowsOpened)
    }

    @Test
    fun `gdy usluga odmawia, przejmuje okno systemowe`() {
        val session = session(hasSystemWindow = true)
        session.onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
        assertEquals(1, windowsOpened)
        session.onResult("mapa polski")
        assertEquals(listOf("mapa polski"), heard)
    }

    @Test
    fun `bez uslugi i bez okna mowi, ze sie nie da`() {
        val session = session()
        session.onError(SpeechRecognizer.ERROR_CLIENT)
        assertTrue(failure(session).contains("nie działa"))
    }

    @Test
    fun `po przerwaniu spozniony wynik niczego nie otwiera`() {
        val session = session()
        session.onReady()
        session.cancel()
        session.onPartial("cos")
        session.onResult("cos innego")
        session.onError(SpeechRecognizer.ERROR_CLIENT)
        assertTrue(heard.isEmpty())
        assertEquals(VoiceState.Listening(), session.state)
    }
}
