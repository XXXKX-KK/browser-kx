package pl.kx.browser

import android.app.Application
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import pl.kx.browser.data.DeviceMode
import pl.kx.browser.data.Library
import pl.kx.browser.data.SavedTab
import pl.kx.browser.data.SavedTabs
import pl.kx.browser.data.Settings
import pl.kx.browser.data.TabStore
import pl.kx.browser.data.UrlInput
import pl.kx.browser.engine.DownloadedFile
import pl.kx.browser.engine.Downloads
import pl.kx.browser.engine.Engine
import pl.kx.browser.engine.PageElement
import pl.kx.browser.engine.PagePrompts
import pl.kx.browser.engine.SessionDelegates
import pl.kx.browser.engine.Tab
import pl.kx.browser.engine.UiPrompt
import pl.kx.browser.engine.Update
import pl.kx.browser.engine.UpdateChecker
import pl.kx.browser.engine.await
import pl.kx.browser.engine.formatSize

/** Panel otwarty nad stroną. */
sealed interface Panel {
    data class Menu(val element: PageElement? = null) : Panel
    data object Address : Panel
    data object Tabs : Panel
    data object History : Panel
    data object Downloads : Panel
    data object Settings : Panel
}

/**
 * Stan całej przeglądarki: karty, panele i wszystkie akcje, które może wywołać użytkownik.
 * Żyje tak długo jak proces, bo silnik można uruchomić w procesie tylko raz.
 */
class Browser(private val app: Application) {
    private val hasTvScreen = isTelevision(app)
    val settings = Settings(app, tvByDefault = hasTvScreen)

    /** Tryb pilota: kursor, duże kafelki i menu pod przytrzymanym OK. */
    val isTv get() = when (settings.deviceMode) {
        DeviceMode.AUTO -> hasTvScreen
        DeviceMode.TV -> true
        DeviceMode.TOUCH -> false
    }

    val scope: CoroutineScope = MainScope()
    val library = Library(app, scope)
    val downloads = Downloads(app, scope)
    val engine = Engine(app, settings, isTv)
    private val tabStore = TabStore(app)
    private val updates = UpdateChecker(engine.http)

    private var nextTabId = 1L
    val tabs = mutableStateListOf<Tab>()
    var current by mutableStateOf(addTab(isPrivate = false))
        private set
    var panel by mutableStateOf<Panel?>(null)
    val prompts = mutableStateListOf<UiPrompt>()
    var message by mutableStateOf<String?>(null)
        private set
    var update by mutableStateOf<Update?>(null)
        private set

    var host: ActivityHost? = null
    private var isForeground = false

    init {
        restoreTabs()
        scope.launch {
            library.load()
            if (!settings.defaultsAdded) {
                DEFAULT_BOOKMARKS.forEach { (title, url) -> library.addBookmark(url, title) }
                settings.defaultsAdded = true
            }
        }
        scope.launch {
            engine.adBlock.sync(onFirstInstall = {
                showMessage("Przygotowuję blokadę reklam. Pierwsza strona może wczytać się wolniej.")
            })
        }
        scope.launch { update = updates.check() }
    }

    // Karty

    private fun addTab(isPrivate: Boolean, parent: Tab? = null): Tab {
        val tab = Tab(nextTabId++, isPrivate, parent?.id)
        val index = if (parent == null) tabs.size else tabs.indexOf(parent) + 1
        tabs.add(index, tab)
        return tab
    }

    fun newTab(isPrivate: Boolean = false) {
        // Druga pusta karta tego samego rodzaju nic nie daje.
        select(tabs.firstOrNull { it.showsHome && it.isPrivate == isPrivate } ?: addTab(isPrivate))
    }

    fun openInNewTab(url: String) {
        val tab = addTab(current.isPrivate, current)
        select(tab)
        load(tab, url)
    }

    fun select(tab: Tab) {
        if (tab !== current) {
            leaveFullscreen()
            current.session?.setActive(false)
            current = tab
        }
        panel = null
        wake(tab)
    }

    fun closeTab(tab: Tab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        tab.session?.close()
        tab.session = null
        tabs.removeAt(index)
        if (tabs.isEmpty()) addTab(isPrivate = false)
        if (tab === current) {
            val next = tabs.firstOrNull { it.id == tab.parentId } ?: tabs[index.coerceAtMost(tabs.lastIndex)]
            current = next
            wake(next)
        }
    }

    /** Okno otwarte przez stronę. Silnik sam uruchomi zwróconą sesję. */
    fun openWindowFrom(parent: Tab, url: String): GeckoSession {
        val tab = addTab(parent.isPrivate, parent)
        val session = engine.newSession(tab.isPrivate)
        SessionDelegates(this, tab).attachTo(session)
        tab.session = session
        tab.url = url
        tab.showsHome = false
        leaveFullscreen()
        current.session?.setActive(false)
        current = tab
        panel = null
        session.setActive(isForeground)
        return session
    }

    /** Tworzy sesję, jeżeli karta jeszcze jej nie ma (nowa, przywrócona albo ubita przez system). */
    private fun wake(tab: Tab) {
        if (tab.showsHome) return
        val session = tab.session ?: engine.newSession(tab.isPrivate).also { created ->
            SessionDelegates(this, tab).attachTo(created)
            created.open(engine.runtime)
            val state = tab.savedState
            if (state != null) created.restoreState(state) else created.loadUri(tab.url)
            tab.session = created
        }
        session.setActive(isForeground)
        session.setPriorityHint(GeckoSession.PRIORITY_HIGH)
    }

    fun onSessionLost(tab: Tab, crashed: Boolean) {
        tab.session?.close()
        tab.session = null
        tab.resetPageState()
        if (tab !== current) return
        val now = SystemClock.elapsedRealtime()
        if (crashed && now - tab.lastCrashAt < CRASH_LOOP_MS) {
            goHome(tab)
            showMessage("Ta strona wyłącza przeglądarkę, więc została zamknięta.")
            return
        }
        if (crashed) tab.lastCrashAt = now
        wake(tab)
    }

    // Strony

    fun submit(input: String) {
        val url = UrlInput.resolve(input, settings.searchEngine) ?: return
        open(url)
    }

    fun open(url: String) {
        panel = null
        load(current, url)
    }

    private fun load(tab: Tab, url: String) {
        tab.showsHome = false
        val session = tab.session
        tab.url = url
        tab.title = ""
        if (session == null) {
            tab.savedState = null
            wake(tab)
        } else {
            session.loadUri(url)
        }
    }

    /** Wstecz: najpierw panel i pełny ekran, potem historia karty, na końcu ekran startowy. */
    fun goBack(): Boolean {
        val tab = current
        when {
            panel != null -> panel = null
            tab.isFullscreen -> leaveFullscreen()
            tab.showsHome -> return false
            tab.canGoBack -> tab.session?.goBack()
            tabs.any { it.id == tab.parentId } -> closeTab(tab)
            else -> goHome(tab)
        }
        return true
    }

    fun goForward() {
        current.session?.goForward()
    }

    fun goHome(tab: Tab = current) {
        tab.session?.close()
        tab.session = null
        tab.savedState = null
        tab.resetPageState()
        tab.url = ""
        tab.title = ""
        tab.showsHome = true
        panel = null
    }

    fun reloadOrStop() {
        val tab = current
        if (tab.isLoading) tab.session?.stop() else tab.session?.reload()
    }

    /** Pliki PDF silnik otwiera sam zamiast je pobierać. */
    suspend fun isPdf(tab: Tab): Boolean = runCatching { tab.session?.isPdfJs()?.await() }.getOrNull() == true

    fun savePdf(tab: Tab) {
        scope.launch {
            val response = runCatching { tab.session?.pdfFileSaver?.save()?.await() }.getOrNull()
            if (response != null) offerDownload(response) else showMessage("Nie udało się zapisać pliku PDF.")
        }
    }

    fun leaveFullscreen() {
        if (current.isFullscreen) current.session?.exitFullScreen()
    }

    fun toggleBookmark() {
        val tab = current
        if (tab.showsHome) return
        if (library.isBookmarked(tab.url)) {
            library.removeBookmark(tab.url)
            showMessage("Usunięto z ulubionych")
        } else {
            library.addBookmark(tab.url, tab.title)
            showMessage("Dodano do ulubionych")
        }
    }

    fun toggleDesktopSites() {
        settings.desktopSites = !settings.desktopSites
        tabs.forEach { tab -> tab.session?.let(engine::applySiteMode) }
    }

    fun changeZoom(step: Int) {
        val steps = Settings.ZOOM_STEPS
        val index = steps.indexOfFirst { it >= settings.zoomPercent }.coerceAtLeast(0)
        settings.zoomPercent = steps[(index + step).coerceIn(steps.indices)]
        engine.applyZoom()
    }

    fun setAdBlock(enabled: Boolean) {
        settings.adBlock = enabled
        scope.launch { engine.adBlock.sync() }
    }

    fun setHttpsOnly(enabled: Boolean) {
        settings.httpsOnly = enabled
        engine.applyHttpsOnly()
    }

    // Filmy

    fun togglePlayback(): Boolean {
        val media = current.media ?: return false
        if (current.isPlaying) media.pause() else media.play()
        return true
    }

    /** Przewija film o [seconds], jeżeli strona na to pozwala ([Tab.canSeek]). */
    fun seekBy(seconds: Double) {
        val tab = current
        if (!tab.canSeek) return
        val position = tab.mediaPosition ?: return
        tab.media?.seekTo(position.offsetBy(seconds, SystemClock.elapsedRealtime(), tab.isPlaying), false)
    }

    // Okna i komunikaty

    fun pagePromptsFor(tab: Tab) =
        PagePrompts(app, tab, { host }, ::show, prompts::remove)

    fun show(prompt: UiPrompt) {
        prompts.add(prompt)
    }

    fun showMessage(text: String) {
        message = text
        scope.launch {
            delay(MESSAGE_MS)
            if (message == text) message = null
        }
    }

    fun showElementMenu(element: PageElement) {
        if (element.linkUrl == null && element.imageUrl == null) return
        panel = Panel.Menu(element)
    }

    fun offerExternalApp(tab: Tab, uri: String) {
        if (tab !== current) return
        val intent = externalIntent(uri) ?: return
        val scheme = uri.substringBefore(':')
        show(
            UiPrompt.Confirm(
                UrlInput.displayHost(tab.url), "Strona chce otworzyć inną aplikację ($scheme).", "Otwórz",
                onConfirm = {
                    if (host?.startSafely(intent) != true) showMessage("Nie masz aplikacji, która to otworzy.")
                },
            ),
        )
    }

    private fun externalIntent(uri: String): Intent? {
        val scheme = uri.substringBefore(':', "").lowercase()
        if (scheme.isEmpty() || scheme in INTERNAL_SCHEMES) return null
        val intent = runCatching {
            if (scheme == "intent") Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)
            else Intent(Intent.ACTION_VIEW, uri.toUri())
        }.getOrNull() ?: return null
        if (intent.scheme?.lowercase() in INTERNAL_SCHEMES) return null
        // Strona nie może wskazać konkretnego ekranu innej aplikacji ani przekazać jej uprawnień.
        return intent.apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector = null
            clipData = null
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    // Pobieranie

    fun offerDownload(response: WebResponse, source: Tab? = null) {
        // Karta otwarta tylko po to, żeby pobrać plik, zostałaby pusta.
        if (source != null && source.parentId != null && source.title.isEmpty() && !source.canGoBack) closeTab(source)

        // Silnik ustawia to, gdy sami kliknęliśmy zapisywanie (np. „Zapisz PDF”).
        if (response.skipConfirmation) return startDownload(response)
        val (name, size) = downloads.describe(response)
        val isApp = name.endsWith(".apk", ignoreCase = true)
        val details = listOfNotNull(name, size?.let(::formatSize), "Z: ${UrlInput.displayHost(response.uri)}")
        val warning = if (isApp) "\n\nTo jest aplikacja. Instaluj tylko te, którym ufasz." else ""
        show(
            UiPrompt.Confirm(
                "Pobrać plik?", details.joinToString("\n") + warning, "Pobierz",
                onConfirm = { startDownload(response) },
                cancel = { runCatching { response.body?.close() } },
            ),
        )
    }

    private fun startDownload(response: WebResponse) {
        downloads.start(response, ::onDownloadFinished)
        showMessage("Pobieranie: ${downloads.describe(response).first}")
    }

    fun download(url: String) {
        scope.launch {
            val response = runCatching { engine.http.fetch(WebRequest(url)).await() }.getOrNull()
            if (response?.body != null && response.statusCode in 200..299) offerDownload(response)
            else showMessage("Nie udało się pobrać pliku.")
        }
    }

    private fun onDownloadFinished(result: Result<DownloadedFile>) {
        val file = result.getOrElse { error ->
            return showMessage("Nie udało się pobrać pliku: ${error.message ?: "nieznany błąd"}")
        }
        val isApp = file.mime == Downloads.APK_MIME
        show(
            UiPrompt.Confirm(
                "Pobrano", file.name, if (isApp) "Zainstaluj" else "Otwórz", "Zamknij",
                onConfirm = { openFile(file) },
            ),
        )
    }

    fun openFile(file: DownloadedFile) {
        if (host?.startSafely(downloads.openIntent(file)) != true) {
            showMessage("Nie masz aplikacji, która otworzy ten plik.")
        }
    }

    // Prywatność i życie aplikacji

    fun clearBrowsingData() {
        scope.launch {
            library.clearHistory()
            runCatching { engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL).await() }
            tabs.forEach { if (it !== current) it.savedState = null }
            showMessage("Wyczyszczono historię, ciasteczka i pamięć podręczną.")
        }
    }

    fun onForeground() {
        isForeground = true
        current.session?.setActive(true)
    }

    fun onBackground() {
        isForeground = false
        current.session?.setActive(false)
        saveTabs()
    }

    private fun saveTabs() {
        if (!settings.restoreTabs) return tabStore.clear()
        val open = tabs.filter { !it.isPrivate && !it.showsHome && it.url.isNotEmpty() }
        val saved = SavedTabs(
            open.map { SavedTab(it.url, it.title, it.savedState?.toString()) },
            open.indexOf(current),
        )
        // Celowo od razu: zaraz po zejściu z ekranu system może zatrzymać proces.
        tabStore.save(saved)
    }

    /** Przywraca karty. Strony wczytują się dopiero po przejściu na daną kartę. */
    private fun restoreTabs() {
        if (!settings.restoreTabs) return
        val saved = tabStore.load() ?: return
        val restored = saved.tabs.map { item ->
            addTab(isPrivate = false).apply {
                url = item.url
                title = item.title
                showsHome = false
                savedState = item.state?.let { GeckoSession.SessionState.fromString(it) }
            }
        }
        restored.getOrNull(saved.selected)?.let { selected ->
            tabs.remove(current)
            select(selected)
        }
    }

    private companion object {
        const val CRASH_LOOP_MS = 30_000L
        const val MESSAGE_MS = 3_500L
        val INTERNAL_SCHEMES =
            setOf("http", "https", "file", "content", "chrome", "resource", "jar", "about", "data", "blob", "javascript")

        val DEFAULT_BOOKMARKS = listOf(
            "YouTube" to "https://www.youtube.com/",
            "Google" to "https://www.google.com/",
            "GitHub" to "https://github.com/",
            "Wikipedia" to "https://pl.wikipedia.org/",
            "Allegro" to "https://allegro.pl/",
            "Filmweb" to "https://www.filmweb.pl/",
            "Facebook" to "https://www.facebook.com/",
            "Reddit" to "https://www.reddit.com/",
        )

        fun isTelevision(app: Application): Boolean {
            val uiMode = app.getSystemService(UiModeManager::class.java)?.currentModeType
            return uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
                app.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        }
    }
}
