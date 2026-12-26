package pl.kx.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.kx.browser.Browser
import pl.kx.browser.BuildConfig
import pl.kx.browser.Panel
import pl.kx.browser.R
import pl.kx.browser.data.DeviceMode
import pl.kx.browser.data.GlassMode
import pl.kx.browser.data.HistoryEntry
import pl.kx.browser.data.SearchEngine
import pl.kx.browser.data.Settings
import pl.kx.browser.data.UrlInput
import pl.kx.browser.engine.DownloadedFile
import pl.kx.browser.engine.PageElement
import pl.kx.browser.engine.UiPrompt
import pl.kx.browser.engine.formatSize

private val ListSpacing = Arrangement.spacedBy(4.dp)

// Menu

@Composable
fun MenuPanel(browser: Browser, element: PageElement?, onClose: () -> Unit) {
    val tab = browser.current
    val isPage = !tab.showsHome
    val title = element?.linkText?.takeIf { it.isNotBlank() } ?: tab.displayTitle
    var isPdf by remember { mutableStateOf(false) }
    LaunchedEffect(tab) { isPdf = browser.isPdf(tab) }
    KxPanel(title, browser.isTv, onClose) { initialFocus ->
        LazyColumn(verticalArrangement = ListSpacing) {
            element?.linkUrl?.let { url ->
                item {
                    KxRow(
                        "Otwórz link w nowej karcie", { browser.openInNewTab(url) }, initialFocus,
                        subtitle = url, icon = Icons.Default.Add,
                    )
                }
                item {
                    KxRow("Dodaj link do ulubionych", {
                        browser.library.addBookmark(url, element.linkText.orEmpty())
                        browser.showMessage("Dodano do ulubionych")
                        onClose()
                    }, icon = Icons.Default.Star)
                }
            }
            element?.imageUrl?.let { url ->
                item {
                    KxRow("Pobierz obraz", {
                        browser.download(url)
                        onClose()
                    }, if (element.linkUrl == null) initialFocus else Modifier, icon = drawable(R.drawable.ic_download))
                }
            }
            item {
                KxRow(
                    "Szukaj lub wpisz adres", { browser.panel = Panel.Address },
                    if (element == null) initialFocus else Modifier,
                    subtitle = if (isPage) UrlInput.displayHost(tab.url) else null, icon = Icons.Default.Search,
                )
            }
            if (isPage) {
                item { KxRow("Strona startowa", { browser.goHome() }, icon = Icons.Default.Home) }
                item {
                    val isSaved = browser.library.isBookmarked(tab.url)
                    KxRow(if (isSaved) "Usuń z ulubionych" else "Dodaj do ulubionych", {
                        browser.toggleBookmark()
                        onClose()
                    }, icon = Icons.Default.Star)
                }
                item {
                    KxRow(if (tab.isLoading) "Zatrzymaj" else "Odśwież", {
                        browser.reloadOrStop()
                        onClose()
                    }, icon = if (tab.isLoading) Icons.Default.Close else Icons.Default.Refresh)
                }
                if (isPdf) {
                    item {
                        KxRow("Zapisz PDF", {
                            browser.savePdf(tab)
                            onClose()
                        }, icon = drawable(R.drawable.ic_download))
                    }
                }
                if (tab.canGoForward) {
                    item {
                        KxRow("Do przodu", {
                            browser.goForward()
                            onClose()
                        }, icon = Icons.AutoMirrored.Filled.ArrowForward)
                    }
                }
            }
            item { KxRow("Karty", { browser.panel = Panel.Tabs }, value = "${browser.tabs.size}", icon = drawable(R.drawable.ic_tabs)) }
            item { KxRow("Nowa karta", { browser.newTab() }, icon = Icons.Default.Add) }
            // Karty Tora i tak są prywatne.
            if (!tab.isTor) item { KxRow("Nowa karta prywatna", { browser.newTab(isPrivate = true) }, icon = Icons.Default.Lock) }
            if (browser.hasTor) item { KxRow("Tor", { browser.toggleTor() }, value = browser.tor.state.label, icon = torIcon()) }
            if (isPage) {
                item { ZoomRow(browser) }
                item {
                    KxRow(
                        "Wersja na komputer", { browser.toggleDesktopSites() },
                        value = onOff(browser.settings.desktopSites), icon = drawable(R.drawable.ic_computer),
                    )
                }
            }
            item { KxRow("Historia", { browser.panel = Panel.History }, icon = drawable(R.drawable.ic_history)) }
            item { KxRow("Pobrane", { browser.panel = Panel.Downloads }, icon = drawable(R.drawable.ic_download)) }
            item { KxRow("Ustawienia", { browser.panel = Panel.Settings }, icon = Icons.Default.Settings) }
        }
    }
}

@Composable
private fun ZoomRow(browser: Browser) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text("Powiększenie ${browser.settings.zoomPercent}%", Modifier.weight(1f), color = Kx.Text)
    KxButton("−", { browser.changeZoom(-1) })
    KxButton("+", { browser.changeZoom(1) })
}

@Composable
private fun drawable(id: Int) = ImageVector.vectorResource(id)

private fun onOff(value: Boolean) = if (value) "Włączone" else "Wyłączone"

// Adres i wyszukiwanie

private class Suggestion(val title: String, val url: String)

@Composable
fun AddressPanel(browser: Browser, onClose: () -> Unit) {
    val start = if (browser.current.showsHome) "" else browser.current.url
    val field = rememberTextFieldState(start, TextRange(0, start.length))
    var suggestions by remember { mutableStateOf(emptyList<Suggestion>()) }
    val query = field.text.toString().trim()
    val hasMic = browser.hasMic

    LaunchedEffect(query) {
        val phrase = if (query == start) "" else query
        val bookmarks = browser.library.bookmarks
            .filter { phrase.isNotEmpty() && (it.title.contains(phrase, true) || it.url.contains(phrase, true)) }
            .map { Suggestion(it.title, it.url) }
        val visited = browser.library.history(phrase, limit = 8).map { Suggestion(it.title, it.url) }
        suggestions = (bookmarks + visited).distinctBy { it.url }.take(8)
    }

    KxPanel("Szukaj lub wpisz adres", browser.isTv, onClose) { initialFocus ->
        val focus = LocalFocusManager.current
        OutlinedTextField(
            field,
            initialFocus.fillMaxWidth().onPreviewKeyEvent { event ->
                // Z pola tekstowego strzałka w dół ma przejść do podpowiedzi.
                val isDown = event.key == Key.DirectionDown
                if (isDown && event.type == KeyEventType.KeyDown) focus.moveFocus(FocusDirection.Down)
                isDown
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = RoundedCornerShape(26.dp),
            placeholder = { Text("np. youtube.com albo pogoda") },
            // Pilotem nie da się wyjść z pola w prawo, więc na telewizorze mikrofon jest pod polem.
            trailingIcon = if (hasMic && !browser.isTv) ({ MicButton(browser) }) else null,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
            ),
            onKeyboardAction = { browser.submit(field.text.toString()) },
        )
        LazyColumn(Modifier.imePadding(), verticalArrangement = ListSpacing) {
            if (hasMic && browser.isTv) {
                item { KxRow(VOICE_LABEL, browser::openVoice, icon = drawable(R.drawable.ic_mic)) }
            }
            if (query.isNotEmpty() && query != start) {
                item {
                    KxRow(
                        query, { browser.open(browser.searchEngine.urlFor(query)) },
                        subtitle = "Szukaj w ${browser.searchEngine.label}", icon = Icons.Default.Search,
                    )
                }
            }
            items(suggestions) { item ->
                KxRow(item.title.ifBlank { UrlInput.displayHost(item.url) }, { browser.open(item.url) }, subtitle = item.url)
            }
        }
    }
}

// Karty

@Composable
fun TabsPanel(browser: Browser, onClose: () -> Unit) = KxPanel("Karty", browser.isTv, onClose) { initialFocus ->
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KxButton("Nowa karta", { browser.newTab() }, isPrimary = true)
        if (!browser.current.isTor) KxButton("Prywatna", { browser.newTab(isPrivate = true) })
    }
    LazyColumn(verticalArrangement = ListSpacing) {
        items(browser.tabs, key = { it.id }) { tab ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val isCurrent = tab === browser.current
                KxRow(
                    tab.displayTitle, { browser.select(tab) },
                    (if (isCurrent) initialFocus else Modifier).weight(1f),
                    subtitle = tab.url, isSelected = isCurrent,
                    icon = if (tab.isTor) torIcon() else if (tab.isPrivate) Icons.Default.Lock else null,
                )
                KxIconButton(Icons.Default.Close, "Zamknij kartę ${tab.displayTitle}", { browser.closeTab(tab) })
            }
        }
    }
}

// Historia

@Composable
fun HistoryPanel(browser: Browser, onClose: () -> Unit) {
    var entries by remember { mutableStateOf<List<HistoryEntry>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh) { entries = browser.library.history() }

    KxPanel("Historia", browser.isTv, onClose) { _ ->
        val list = entries.orEmpty()
        if (entries?.isEmpty() == true) EmptyText("Nie ma jeszcze żadnych odwiedzonych stron.")
        val firstFocus = rememberInitialFocus(key = list.isEmpty())
        LazyColumn(verticalArrangement = ListSpacing) {
            itemsIndexed(list, key = { _, item -> item.id }) { index, entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KxRow(
                        entry.title.ifBlank { UrlInput.displayHost(entry.url) }, { browser.open(entry.url) },
                        (if (index == 0) firstFocus else Modifier).weight(1f), subtitle = entry.url,
                    )
                    KxIconButton(Icons.Default.Delete, "Usuń z historii", {
                        scope.launch {
                            browser.library.removeVisit(entry.id)
                            refresh++
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun EmptyText(text: String) = Text(text, Modifier.padding(16.dp), color = Kx.TextMuted)

// Pobrane

@Composable
fun DownloadsPanel(browser: Browser, onClose: () -> Unit) {
    var files by remember { mutableStateOf<List<DownloadedFile>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val active = browser.downloads.active
    LaunchedEffect(refresh, active.size) { files = browser.downloads.finished() }

    KxPanel("Pobrane", browser.isTv, onClose) { _ ->
        val list = files.orEmpty()
        if (files?.isEmpty() == true && active.isEmpty()) EmptyText("Nie ma jeszcze pobranych plików.")
        val firstFocus = rememberInitialFocus(key = list.isEmpty() && active.isEmpty())
        LazyColumn(verticalArrangement = ListSpacing) {
            itemsIndexed(active) { index, download ->
                val total = download.totalBytes
                val progress = if (total != null) "${download.receivedBytes * 100 / total}%" else formatSize(download.receivedBytes)
                KxRow(
                    download.name, download::cancel, if (index == 0) firstFocus else Modifier,
                    subtitle = "Pobieranie. Kliknij, żeby przerwać.", value = progress,
                )
            }
            itemsIndexed(list, key = { _, file -> file.uri }) { index, file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val focus = if (index == 0 && active.isEmpty()) firstFocus else Modifier
                    KxRow(file.name, { browser.openFile(file) }, focus.weight(1f), subtitle = formatSize(file.size))
                    KxIconButton(Icons.Default.Delete, "Usuń plik ${file.name}", {
                        browser.show(
                            UiPrompt.Confirm(
                                "Usunąć plik?", file.name, "Usuń",
                                onConfirm = {
                                    scope.launch {
                                        browser.downloads.delete(file)
                                        refresh++
                                    }
                                },
                            ),
                        )
                    })
                }
            }
        }
    }
}

// Ustawienia

@Composable
fun SettingsPanel(browser: Browser, onClose: () -> Unit) = KxPanel("Ustawienia", browser.isTv, onClose) { initialFocus ->
    val settings = browser.settings
    LazyColumn(verticalArrangement = ListSpacing) {
        if (browser.updater.isEnabled) item { UpdateRow(browser, initialFocus) }
        item {
            KxRow("Wyszukiwarka", {
                browser.choose("Wyszukiwarka", SearchEngine.entries, settings.searchEngine, { it.label }) {
                    settings.searchEngine = it
                }
            }, if (browser.updater.isEnabled) Modifier else initialFocus, value = settings.searchEngine.label)
        }
        item {
            KxRow(
                "Blokada reklam", { browser.setAdBlock(!settings.adBlock) },
                subtitle = browser.engine.adBlock.state.label, value = onOff(settings.adBlock),
            )
        }
        item {
            KxRow(
                "Tylko bezpieczne strony (https)", { browser.setHttpsOnly(!settings.httpsOnly) },
                subtitle = "Strony bez szyfrowania nie będą się otwierać", value = onOff(settings.httpsOnly),
            )
        }
        item {
            KxRow("Efekt szkła", {
                browser.choose("Efekt szkła", GlassMode.entries, settings.glassMode, { it.label }) { settings.glassMode = it }
            }, subtitle = "Wyłącz, jeśli menu się przycina", value = settings.glassMode.label)
        }
        item { ZoomRow(browser) }
        if (browser.isTv) {
            item {
                KxRow("Szybkość kursora", {
                    browser.choose("Szybkość kursora", Settings.CURSOR_SPEED_STEPS, settings.cursorSpeedPercent, { "$it%" }) {
                        settings.cursorSpeedPercent = it
                    }
                }, value = "${settings.cursorSpeedPercent}%")
            }
        }
        item {
            KxRow(
                "Wersja stron na komputer", { browser.toggleDesktopSites() }, value = onOff(settings.desktopSites),
            )
        }
        item {
            KxRow(
                "Pamiętaj otwarte karty", { settings.restoreTabs = !settings.restoreTabs },
                value = onOff(settings.restoreTabs),
            )
        }
        item {
            KxRow("Sterowanie", {
                browser.choose("Sterowanie", DeviceMode.entries, settings.deviceMode, { it.label }) {
                    settings.deviceMode = it
                }
            }, subtitle = "Zmiana zadziała w pełni po ponownym uruchomieniu aplikacji", value = settings.deviceMode.label)
        }
        item {
            KxRow("Wyczyść dane przeglądania", {
                browser.show(
                    UiPrompt.Confirm(
                        "Wyczyścić dane?",
                        "Zniknie historia, ciasteczka i pamięć podręczna, a strony Cię wylogują. Ulubione i pobrane pliki zostaną.",
                        "Wyczyść", onConfirm = browser::clearBrowsingData,
                    ),
                )
            })
        }
        item { KxRow("To urządzenie", {}, subtitle = remember { browser.device.describe() }) }
        item {
            KxRow(
                "Browser KX ${BuildConfig.VERSION_NAME}", { browser.open("https://www.mozilla.org/MPL/2.0/") },
                subtitle = "Silnik: Mozilla GeckoView ${org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION}, licencja MPL 2.0. Tor: The Tor Project, licencja BSD.",
            )
        }
    }
}

private fun <T : Any> Browser.choose(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onChosen: (T) -> Unit,
) = show(
    UiPrompt.Choice(
        title,
        options.mapIndexed { i, option -> UiPrompt.Choice.Option("$i", label(option), option == selected, isEnabled = true) },
        isMultiple = false,
        onChosen = { ids -> ids.firstOrNull()?.toIntOrNull()?.let(options::getOrNull)?.let(onChosen) },
        cancel = {},
    ),
)
