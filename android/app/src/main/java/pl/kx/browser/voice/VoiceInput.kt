package pl.kx.browser.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.kx.browser.ActivityHost

/**
 * Zamienia mowę na tekst usługą, którą ma urządzenie (na telefonach i telewizorach z Androidem to zwykle Google).
 * Nagrywa tylko między [start] a [stop].
 */
class VoiceInput(private val context: Context, private val host: () -> ActivityHost?) {
    private val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Powiedz, czego szukasz")

    private val hasService by lazy { SpeechRecognizer.isRecognitionAvailable(context) }
    private val hasSystemWindow by lazy { request.resolveActivity(context.packageManager) != null }
    val isAvailable get() = hasService || hasSystemWindow

    private var recognizer: SpeechRecognizer? = null
    var session by mutableStateOf<VoiceSession?>(null)
        private set

    /** Głośność od 0 do 1, do animacji. */
    var level by mutableFloatStateOf(0f)
        private set

    /** Nad aplikacją jest okno systemu (zgoda albo mowa), więc jej zejście w tło nie oznacza wyjścia. */
    var isWaitingForSystem = false
        private set

    fun start(onText: (String) -> Unit) {
        stop()
        lateinit var created: VoiceSession
        created = VoiceSession(onText) { openSystemWindow(created) }
        session = created
        val window = host() ?: return created.fail("Rozpoznawanie mowy nie działa na tym urządzeniu.")
        isWaitingForSystem = true
        window.requestPermissions(listOf(Manifest.permission.RECORD_AUDIO)) { isGranted ->
            isWaitingForSystem = false
            when {
                session !== created -> Unit
                !isGranted -> created.fail("Bez zgody na mikrofon nie usłyszę, co mówisz. Zgodę włączysz w ustawieniach systemu.")
                hasService -> listen(created)
                else -> created.onError(SpeechRecognizer.ERROR_CLIENT)
            }
        }
    }

    fun stop() {
        session?.cancel()
        session = null
        release()
    }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
        level = 0f
    }

    private fun listen(target: VoiceSession) {
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(Listener(target))
            startListening(request)
        }
    }

    private fun openSystemWindow(target: VoiceSession): Boolean {
        release()
        val window = host()
        if (!hasSystemWindow || window == null) return false
        isWaitingForSystem = window.recognizeSpeech(request) { text ->
            isWaitingForSystem = false
            target.onResult(text)
        }
        return isWaitingForSystem
    }

    private inner class Listener(private val target: VoiceSession) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = target.onReady()

        override fun onRmsChanged(rmsdB: Float) {
            level = ((rmsdB - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)
        }

        override fun onPartialResults(partialResults: Bundle?) = target.onPartial(partialResults.bestText())

        override fun onResults(results: Bundle?) {
            release()
            target.onResult(results.bestText())
        }

        override fun onError(error: Int) {
            release()
            target.onError(error)
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun Bundle?.bestText() = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private companion object {
        const val LANGUAGE = "pl-PL"
        const val QUIET_DB = -2f
        const val LOUD_DB = 10f
    }
}
