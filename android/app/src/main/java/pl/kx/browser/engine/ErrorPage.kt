package pl.kx.browser.engine

import android.util.Base64
import androidx.core.text.htmlEncode
import org.mozilla.geckoview.WebRequestError
import pl.kx.browser.data.UrlInput

/** Strona pokazywana, gdy adresu nie da się otworzyć. */
object ErrorPage {
    fun dataUri(url: String, error: WebRequestError, isTor: Boolean): String {
        val html = html(url, error, isTor).toByteArray()
        return "data:text/html;charset=utf-8;base64," + Base64.encodeToString(html, Base64.NO_WRAP)
    }

    private fun html(url: String, error: WebRequestError, isTor: Boolean): String {
        val (title, advice) = describe(error, isTor)
        val host = UrlInput.displayHost(url).htmlEncode()
        val retry = if (error.category != WebRequestError.ERROR_CATEGORY_SAFEBROWSING && url.startsWith("http")) {
            "<a href=\"${url.htmlEncode()}\">Spróbuj ponownie</a>"
        } else {
            ""
        }
        return """
            <!doctype html><html lang="pl"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1"><title>$title</title>
            <style>
              body{margin:0;min-height:100vh;display:grid;place-content:center;gap:16px;padding:24px;
                   background:#0b0a10;color:#f2eefb;font:18px/1.5 sans-serif;text-align:center}
              h1{margin:0;font-size:28px}p{margin:0;color:#a59db8;max-width:36em}
              a{justify-self:center;background:#7c3aed;color:#fff;text-decoration:none;
                padding:12px 28px;border-radius:14px;font-weight:600}
            </style>
            <h1>$title</h1><p>$host</p><p>$advice</p>$retry</html>
        """.trimIndent()
    }

    private fun describe(error: WebRequestError, isTor: Boolean): Pair<String, String> = when (error.code) {
        // Tor zgłasza tak wszystko, czego nie udało mu się otworzyć, więc dokładniejszy powód byłby zgadywaniem.
        in CONNECTION_ERRORS if isTor ->
            "Nie udało się połączyć przez Tora" to
                "Strona może nie działać albo blokować Tora, mogło też zerwać się połączenie z siecią Tor. " +
                "Zwykłym łączem nie próbuję, żeby nie zdradzić Twojego adresu."
        WebRequestError.ERROR_OFFLINE ->
            "Brak internetu" to "Sprawdź Wi-Fi lub kabel i spróbuj ponownie."
        WebRequestError.ERROR_UNKNOWN_HOST ->
            "Nie ma takiej strony" to "Sprawdź, czy w adresie nie ma literówki i czy działa internet."
        WebRequestError.ERROR_NET_TIMEOUT ->
            "Strona nie odpowiada" to "Serwer nie odpowiedział na czas. Spróbuj za chwilę."
        WebRequestError.ERROR_CONNECTION_REFUSED, WebRequestError.ERROR_NET_RESET, WebRequestError.ERROR_NET_INTERRUPT ->
            "Nie udało się połączyć" to "Serwer przerwał lub odrzucił połączenie."
        WebRequestError.ERROR_HTTPS_ONLY ->
            "Strona bez szyfrowania" to
                "Ta strona nie obsługuje bezpiecznego połączenia (https), a włączony jest tryb tylko https."
        WebRequestError.ERROR_SECURITY_SSL, WebRequestError.ERROR_SECURITY_BAD_CERT, WebRequestError.ERROR_BAD_HSTS_CERT ->
            "Połączenie nie jest bezpieczne" to
                "Certyfikat strony jest nieprawidłowy, więc ktoś może się pod nią podszywać. " +
                "Sprawdź też, czy na urządzeniu ustawiona jest poprawna data."
        else -> if (error.category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING) {
            "Niebezpieczna strona zablokowana" to
                "Ta strona jest na liście stron wyłudzających dane lub rozsyłających wirusy."
        } else {
            "Nie udało się otworzyć strony" to "Spróbuj ponownie albo wpisz inny adres."
        }
    }

    private val CONNECTION_ERRORS = setOf(
        WebRequestError.ERROR_OFFLINE, WebRequestError.ERROR_UNKNOWN_HOST, WebRequestError.ERROR_NET_TIMEOUT,
        WebRequestError.ERROR_CONNECTION_REFUSED, WebRequestError.ERROR_NET_RESET, WebRequestError.ERROR_NET_INTERRUPT,
        WebRequestError.ERROR_PROXY_CONNECTION_REFUSED, WebRequestError.ERROR_UNKNOWN_PROXY_HOST,
    )
}
