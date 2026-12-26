package pl.kx.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.kx.browser.Browser
import pl.kx.browser.Panel
import pl.kx.browser.data.Bookmark
import pl.kx.browser.data.UrlInput
import pl.kx.browser.engine.UiPrompt

/** Ekran startowy: wyszukiwanie i ulubione strony na dużych kafelkach. */
@Composable
fun HomeScreen(browser: Browser) {
    val isTv = browser.isTv
    val isPrivate = browser.current.isPrivate
    var edited by remember { mutableStateOf<Bookmark?>(null) }

    val background = Brush.verticalGradient(
        listOf(if (isPrivate) Kx.SurfaceHigh else lerp(Kx.Background, Kx.Purple, 0.16f), Kx.Background),
    )
    LazyVerticalGrid(
        columns = if (isTv) GridCells.Fixed(5) else GridCells.Adaptive(100.dp),
        modifier = Modifier.fillMaxSize().background(background).safeDrawingPadding(),
        contentPadding = if (isTv) PaddingValues(horizontal = 56.dp, vertical = 32.dp) else PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Header(browser) }
        item(span = { GridItemSpan(maxLineSpan) }) { SearchBar(browser) }
        browser.update?.let { update ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                KxRow(
                    "Jest nowa wersja ${update.version}", { browser.download(update.downloadUrl) },
                    subtitle = "Kliknij, żeby pobrać i zainstalować", icon = Icons.Default.Add, isSelected = true,
                )
            }
        }
        if (isPrivate) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Karta prywatna: historia, ciasteczka i wpisane dane znikną po jej zamknięciu. " +
                        "Dostawca internetu i strony nadal widzą, że je odwiedzasz.",
                    color = Kx.TextMuted, fontSize = 14.sp,
                )
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Ulubione", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Kx.Text)
            }
        }
        itemsIndexed(browser.library.bookmarks, key = { _, item -> item.id }) { _, bookmark ->
            Tile(bookmark, isTv, onClick = { browser.open(bookmark.url) }, onLongClick = { edited = bookmark })
        }
        item { AddTile(isTv) { browser.show(addBookmarkPrompt(browser)) } }
    }

    edited?.let { bookmark -> EditBookmarkPanel(browser, bookmark) { edited = null } }
}

@Composable
private fun Header(browser: Browser) = Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val name = buildAnnotatedString {
        append("Browser ")
        withStyle(SpanStyle(color = Kx.PurpleLight)) { append("KX") }
    }
    Text(
        name, Modifier.weight(1f), fontSize = if (browser.isTv) 30.sp else 24.sp,
        fontWeight = FontWeight.Black, color = Kx.Text,
    )
    KxButton("Karty: ${browser.tabs.size}", { browser.panel = Panel.Tabs })
    KxIconButton(Icons.Default.Settings, "Ustawienia", { browser.panel = Panel.Settings })
    KxIconButton(Icons.Default.Menu, "Menu", { browser.panel = Panel.Menu() })
}

@Composable
private fun SearchBar(browser: Browser) = FocusBox(
    onClick = { browser.panel = Panel.Address },
    modifier = Modifier.fillMaxWidth().then(if (browser.isTv) rememberInitialFocus() else Modifier),
    color = Kx.SurfaceHigh,
    shape = RoundedCornerShape(28.dp),
) {
    Row(
        Modifier.height(if (browser.isTv) 60.dp else 54.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = if (browser.current.isPrivate) Icons.Default.Lock else Icons.Default.Search
        Icon(icon, null, tint = Kx.PurpleLight)
        Text("Szukaj lub wpisz adres", color = Kx.TextMuted, fontSize = 18.sp, maxLines = 1)
    }
}

@Composable
private fun Tile(bookmark: Bookmark, isTv: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) = FocusBox(
    onClick,
    Modifier.fillMaxWidth().aspectRatio(if (isTv) 1.5f else 1f),
    onLongClick,
    shape = RoundedCornerShape(18.dp),
    focusedScale = if (isTv) 1.07f else 1f,
) {
    val host = UrlInput.displayHost(bookmark.url)
    Column(
        Modifier.fillMaxSize().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tint = Kx.Tiles[Math.floorMod(host.hashCode(), Kx.Tiles.size)]
        Box(
            Modifier.size(if (isTv) 48.dp else 44.dp).background(tint, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(bookmark.title.take(1).uppercase(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Kx.Text)
        }
        Text(bookmark.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AddTile(isTv: Boolean, onClick: () -> Unit) = FocusBox(
    onClick,
    Modifier.fillMaxWidth().aspectRatio(if (isTv) 1.5f else 1f),
    shape = RoundedCornerShape(18.dp),
    focusedScale = if (isTv) 1.07f else 1f,
) {
    Column(
        Modifier.align(Alignment.Center),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(32.dp), tint = Kx.PurpleLight)
        Text("Dodaj stronę", fontSize = 14.sp)
    }
}

private fun addBookmarkPrompt(browser: Browser) = UiPrompt.Text(
    "Dodaj stronę", "Adres strony, np. onet.pl", "",
    onText = { text ->
        UrlInput.resolve(text, browser.settings.searchEngine)?.let { url -> browser.library.addBookmark(url, "") }
    },
)

@Composable
private fun EditBookmarkPanel(browser: Browser, bookmark: Bookmark, onClose: () -> Unit) =
    KxPanel(bookmark.title, browser.isTv, onClose) { initialFocus ->
        val library = browser.library
        KxRow("Przesuń w lewo", { library.moveBookmark(bookmark, -1) }, initialFocus)
        KxRow("Przesuń w prawo", { library.moveBookmark(bookmark, 1) })
        KxRow("Zmień nazwę", {
            onClose()
            browser.show(
                UiPrompt.Text("Zmień nazwę", bookmark.url, bookmark.title, { library.renameBookmark(bookmark, it) }),
            )
        })
        KxRow("Usuń z ulubionych", {
            library.removeBookmark(bookmark.url)
            onClose()
        })
    }
