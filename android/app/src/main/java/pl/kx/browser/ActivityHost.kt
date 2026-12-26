package pl.kx.browser

import android.content.Intent
import android.net.Uri

/** To, co przeglądarka może zrobić tylko przez widoczne okno aplikacji. */
interface ActivityHost {
    fun requestPermissions(permissions: List<String>, onResult: (Boolean) -> Unit)

    fun pickFiles(mimeTypes: List<String>, multiple: Boolean, onResult: (List<Uri>) -> Unit)

    /** Zwraca `false`, gdy żadna aplikacja nie potrafi obsłużyć [intent]. */
    fun startSafely(intent: Intent): Boolean
}
