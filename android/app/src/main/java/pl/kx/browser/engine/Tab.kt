package pl.kx.browser.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession
import pl.kx.browser.data.UrlInput

/**
 * Jedna karta. Sesja silnika powstaje dopiero wtedy, gdy karta jest naprawdę potrzebna.
 * [torSession] mają karty Tora: inny po każdym włączeniu, żeby nic nie łączyło kolejnych sesji.
 */
class Tab(val id: Long, isPrivate: Boolean, val parentId: Long? = null, val torSession: String? = null) {
    val isTor = torSession != null

    /** Karta Tora też nie zostawia śladów na urządzeniu. */
    val isPrivate = isPrivate || isTor

    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var isLoading by mutableStateOf(false)
    var isSecure by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var isFullscreen by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)

    /** Karta pokazuje ekran startowy zamiast strony. */
    var showsHome by mutableStateOf(true)
    var session by mutableStateOf<GeckoSession?>(null)

    var savedState: GeckoSession.SessionState? = null
    var lastCrashAt = 0L

    var media: MediaSession? = null
    var mediaFeatures = 0L
    var mediaPosition: MediaPosition? = null

    /** Czy strona pozwala przewijać film z zewnątrz. */
    val canSeek: Boolean
        get() = media != null && mediaPosition != null && mediaFeatures and MediaSession.Feature.SEEK_TO != 0L

    val displayTitle: String
        get() = when {
            showsHome -> "Strona startowa"
            title.isNotBlank() -> title
            else -> UrlInput.displayHost(url)
        }

    fun resetPageState() {
        progress = 0
        isLoading = false
        isSecure = false
        canGoBack = false
        canGoForward = false
        isFullscreen = false
        clearMedia()
    }

    fun clearMedia() {
        isPlaying = false
        media = null
        mediaFeatures = 0
        mediaPosition = null
    }
}

/** Pozycja filmu zapamiętana w chwili [at] (czas z `SystemClock.elapsedRealtime`). */
class MediaPosition(
    private val position: Double,
    private val duration: Double,
    private val rate: Double,
    private val at: Long,
) {
    fun offsetBy(seconds: Double, now: Long, isPlaying: Boolean): Double {
        val current = position + if (isPlaying) (now - at) / 1000.0 * rate else 0.0
        val end = if (duration.isFinite() && duration > 0) duration else Double.MAX_VALUE
        return (current + seconds).coerceIn(0.0, end)
    }
}
