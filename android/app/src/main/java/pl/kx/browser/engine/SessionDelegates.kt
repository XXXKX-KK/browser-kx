package pl.kx.browser.engine

import android.Manifest
import android.os.SystemClock
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import pl.kx.browser.Browser
import pl.kx.browser.data.UrlInput

/** Element strony pod kursorem lub palcem. */
data class PageElement(val linkUrl: String?, val linkText: String?, val imageUrl: String?)

/** Przekazuje zdarzenia z silnika do karty i do przeglądarki. */
class SessionDelegates(private val browser: Browser, private val tab: Tab) :
    GeckoSession.NavigationDelegate,
    GeckoSession.ContentDelegate,
    GeckoSession.ProgressDelegate,
    GeckoSession.HistoryDelegate,
    GeckoSession.PermissionDelegate,
    MediaSession.Delegate {

    fun attachTo(session: GeckoSession) {
        session.navigationDelegate = this
        session.contentDelegate = this
        session.progressDelegate = this
        session.historyDelegate = this
        session.permissionDelegate = this
        session.mediaSessionDelegate = this
        session.promptDelegate = browser.pagePromptsFor(tab)
        // Przytrzymane OK na pilocie otwiera menu, a nie pasek kopiowania tekstu.
        if (browser.isTv) session.selectionActionDelegate = object : GeckoSession.SelectionActionDelegate {}
    }

    // Nawigacja

    override fun onLocationChange(
        session: GeckoSession,
        url: String?,
        permissions: List<ContentPermission>,
        hasUserGesture: Boolean,
    ) {
        if (url == null || url == "about:blank") return
        tab.url = url
        tab.title = ""
    }

    override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
        tab.canGoBack = canGoBack
    }

    override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
        tab.canGoForward = canGoForward
    }

    override fun onLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny> {
        val scheme = request.uri.substringBefore(':', "").lowercase()
        // Pusty adres to nowe okno, któremu strona poda adres za chwilę. Tak działa m.in. logowanie przez Google.
        if (scheme.isEmpty() || scheme in PAGE_SCHEMES) return GeckoResult.allow()
        // Strona sama z siebie nie może otwierać innych aplikacji, tylko po kliknięciu i potwierdzeniu.
        if (request.hasUserGesture) browser.offerExternalApp(tab, request.uri)
        return GeckoResult.deny()
    }

    override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> =
        GeckoResult.fromValue(browser.openWindowFrom(tab, uri))

    override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> =
        GeckoResult.fromValue(ErrorPage.dataUri(uri.orEmpty(), error, tab.isTor))

    // Treść

    override fun onTitleChange(session: GeckoSession, title: String?) {
        tab.title = title.orEmpty()
        if (!tab.isPrivate && !title.isNullOrBlank()) browser.library.updateVisitTitle(tab.url, title)
    }

    override fun onCloseRequest(session: GeckoSession) = browser.closeTab(tab)

    override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
        tab.isFullscreen = fullScreen
    }

    override fun onContextMenu(
        session: GeckoSession,
        screenX: Int,
        screenY: Int,
        element: GeckoSession.ContentDelegate.ContextElement,
    ) {
        val isImage = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
        browser.showElementMenu(
            PageElement(
                linkUrl = element.linkUri,
                linkText = element.linkText ?: element.title,
                imageUrl = element.srcUri.takeIf { isImage },
            ),
        )
    }

    override fun onExternalResponse(session: GeckoSession, response: WebResponse) =
        browser.offerDownload(response, tab)

    override fun onCrash(session: GeckoSession) = browser.onSessionLost(tab, crashed = true)

    override fun onKill(session: GeckoSession) = browser.onSessionLost(tab, crashed = false)

    // Postęp

    override fun onPageStart(session: GeckoSession, url: String) {
        tab.isLoading = true
        tab.progress = 5
    }

    override fun onProgressChange(session: GeckoSession, progress: Int) {
        tab.progress = progress
    }

    override fun onPageStop(session: GeckoSession, success: Boolean) {
        tab.isLoading = false
        tab.progress = 100
    }

    override fun onSecurityChange(
        session: GeckoSession,
        info: GeckoSession.ProgressDelegate.SecurityInformation,
    ) {
        tab.isSecure = info.isSecure
    }

    override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) {
        tab.savedState = state
    }

    // Historia

    override fun onVisited(
        session: GeckoSession,
        url: String,
        lastVisitedUrl: String?,
        flags: Int,
    ): GeckoResult<Boolean> {
        val topLevel = flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL != 0
        val failed = flags and GeckoSession.HistoryDelegate.VISIT_UNRECOVERABLE_ERROR != 0
        val record = topLevel && !failed && !tab.isPrivate && url.startsWith("http")
        if (record) browser.library.recordVisit(url)
        return GeckoResult.fromValue(record)
    }

    override fun getVisited(session: GeckoSession, urls: Array<out String>): GeckoResult<BooleanArray> {
        if (tab.isPrivate) return GeckoResult.fromValue(BooleanArray(urls.size))
        val result = GeckoResult<BooleanArray>()
        browser.scope.launch { result.complete(browser.library.visited(urls)) }
        return result
    }

    // Uprawnienia

    override fun onContentPermissionRequest(
        session: GeckoSession,
        permission: ContentPermission,
    ): GeckoResult<Int> {
        val question = when (permission.permission) {
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "poznać Twoją lokalizację"
            GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS ->
                "używać ciasteczek, gdy jest osadzona na innej stronie (${UrlInput.displayHost(tab.url)})"
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS,
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS,
            -> "łączyć się z urządzeniami w Twojej sieci domowej"
            // Bez dźwięku wolno, z dźwiękiem dopiero po kliknięciu.
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> return allow()
            // Odtwarzanie filmów z zabezpieczeniem DRM; w trybie prywatnym zostawiałoby ślad.
            GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ->
                return if (tab.isPrivate) deny() else allow()
            else -> return deny()
        }
        val requester = permission.thirdPartyOrigin?.takeIf { it.isNotBlank() } ?: permission.uri
        val result = GeckoResult<Int>()
        browser.show(
            UiPrompt.Confirm(
                UrlInput.displayHost(requester), "Strona chce $question.", "Zezwól", "Nie zezwalaj",
                onConfirm = { result.complete(ContentPermission.VALUE_ALLOW) },
                cancel = { result.complete(ContentPermission.VALUE_DENY) },
            ),
        )
        return result
    }

    private fun allow() = GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)

    private fun deny() = GeckoResult.fromValue(ContentPermission.VALUE_DENY)

    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<out String>?,
        callback: GeckoSession.PermissionDelegate.Callback,
    ) {
        val host = browser.host
        if (host == null || permissions == null) return callback.reject()
        host.requestPermissions(permissions.toList()) { granted ->
            if (granted) callback.grant() else callback.reject()
        }
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
    ) {
        val camera = video?.firstOrNull()
        val microphone = audio?.firstOrNull()
        val what = listOfNotNull(camera?.let { "kamery" }, microphone?.let { "mikrofonu" })
        val host = browser.host
        if (what.isEmpty() || host == null) return callback.reject()
        browser.show(
            UiPrompt.Confirm(
                UrlInput.displayHost(uri), "Strona chce używać ${what.joinToString(" i ")}.", "Zezwól", "Nie zezwalaj",
                onConfirm = {
                    val needed = listOfNotNull(
                        camera?.let { Manifest.permission.CAMERA },
                        microphone?.let { Manifest.permission.RECORD_AUDIO },
                    )
                    host.requestPermissions(needed) { granted ->
                        if (granted) callback.grant(camera, microphone) else callback.reject()
                    }
                },
                cancel = { callback.reject() },
            ),
        )
    }

    // Filmy i dźwięk

    override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
        tab.media = mediaSession
    }

    override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) = tab.clearMedia()

    override fun onFeatures(session: GeckoSession, mediaSession: MediaSession, features: Long) {
        tab.mediaFeatures = features
    }

    override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
        tab.media = mediaSession
        tab.isPlaying = true
    }

    override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
        tab.isPlaying = false
    }

    override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
        tab.isPlaying = false
    }

    override fun onPositionState(
        session: GeckoSession,
        mediaSession: MediaSession,
        state: MediaSession.PositionState,
    ) {
        tab.mediaPosition =
            MediaPosition(state.position, state.duration, state.playbackRate, SystemClock.elapsedRealtime())
    }

    private companion object {
        val PAGE_SCHEMES =
            setOf("http", "https", "about", "data", "blob", "moz-extension", "resource", "view-source", "javascript")
    }
}
