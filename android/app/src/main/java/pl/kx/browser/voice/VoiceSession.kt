package pl.kx.browser.voice

import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

sealed interface VoiceState {
    /** Mikrofon dopiero się włącza; mówienie teraz mogłoby się nie nagrać. */
    data object Starting : VoiceState

    data class Listening(val text: String = "") : VoiceState

    data class Failed(val message: String) : VoiceState
}

/**
 * Przebieg jednego słuchania: od naciśnięcia mikrofonu do gotowego tekstu.
 * Bez usług Androida, żeby dało się go testować.
 *
 * [openSystemWindow] pokazuje systemowe okno mowy i zwraca `false`, gdy urządzenie go nie ma.
 */
class VoiceSession(private val onText: (String) -> Unit, private val openSystemWindow: () -> Boolean) {
    var state by mutableStateOf<VoiceState>(VoiceState.Starting)
        private set
    private var isFinished = false

    fun onReady() {
        if (!isFinished && state == VoiceState.Starting) state = VoiceState.Listening()
    }

    fun onPartial(text: String?) {
        if (!isFinished && !text.isNullOrBlank()) state = VoiceState.Listening(text.trim())
    }

    fun onResult(text: String?) {
        if (isFinished) return
        // Niektóre urządzenia podają cały tekst na bieżąco, a na koniec pusty wynik.
        val heard = text?.trim().orEmpty().ifEmpty { heardSoFar() }
        if (heard.isEmpty()) fail(NOTHING_HEARD)
        else {
            isFinished = true
            onText(heard)
        }
    }

    fun onError(code: Int) {
        if (isFinished) return
        when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onResult(null)
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            -> fail("Nie udało się połączyć z rozpoznawaniem mowy. Sprawdź internet.")
            // Usługa odmówiła tej aplikacji, ale jej własne okno może działać.
            else -> if (!openSystemWindow()) fail("Rozpoznawanie mowy nie działa na tym urządzeniu.")
        }
    }

    fun fail(message: String) {
        if (isFinished) return
        isFinished = true
        state = VoiceState.Failed(message)
    }

    /** Po tym nic już nie zostanie otwarte, nawet jeśli spóźniony wynik jeszcze nadejdzie. */
    fun cancel() {
        isFinished = true
    }

    private fun heardSoFar() = (state as? VoiceState.Listening)?.text.orEmpty()

    companion object {
        const val NOTHING_HEARD = "Nic nie usłyszałem. Spróbuj jeszcze raz."
    }
}
