package pl.kx.browser

import android.app.Application

class KxApp : Application() {
    /** Tworzone dopiero przez okno: silnik uruchamia też własne procesy, w których nie jest potrzebne. */
    val browser by lazy { Browser(this) }
}
