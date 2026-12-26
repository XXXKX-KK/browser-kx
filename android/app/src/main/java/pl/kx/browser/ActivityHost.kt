package pl.kx.browser

import android.content.Intent
import android.net.Uri

/** To, co przeglądarka może zrobić tylko przez widoczne okno aplikacji. */
interface ActivityHost {
    fun requestPermissions(permissions: List<String>, onResult: (Boolean) -> Unit)

    fun pickFiles(mimeTypes: List<String>, multiple: Boolean, onResult: (List<Uri>) -> Unit)

    /**
     * Otwiera systemowe okno mowy. [onResult] dostaje rozpoznany tekst albo `null`.
     * Zwraca `false`, gdy okna nie da się otworzyć.
     */
    fun recognizeSpeech(request: Intent, onResult: (String?) -> Unit): Boolean

    /** Zwraca `false`, gdy żadna aplikacja nie potrafi obsłużyć [intent]. */
    fun startSafely(intent: Intent): Boolean
}
