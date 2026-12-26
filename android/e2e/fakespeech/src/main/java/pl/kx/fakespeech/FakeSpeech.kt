package pl.kx.fakespeech

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Zawsze „słyszy” ten sam adres. Emulator nie ma mikrofonu ani usług Google, więc zastępuje tu prawdziwą mowę. */
class FakeSpeech : RecognitionService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onStartListening(intent: Intent?, listener: Callback) {
        listener.readyForSpeech(Bundle())
        listener.rmsChanged(8f)
        handler.postDelayed({ listener.partialResults(heard("localhost")) }, 3_000)
        // Długo, żeby test na powolnym emulatorze zdążył zobaczyć tekst na żywo i nacisnąć Wstecz.
        handler.postDelayed({ listener.results(heard("localhost:8765/druga")) }, 15_000)
    }

    override fun onStopListening(listener: Callback) = handler.removeCallbacksAndMessages(null)

    override fun onCancel(listener: Callback) = handler.removeCallbacksAndMessages(null)

    private fun heard(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }
}
