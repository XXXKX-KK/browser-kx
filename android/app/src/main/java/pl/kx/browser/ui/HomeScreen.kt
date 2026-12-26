package pl.kx.browser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.kx.browser.Browser
import pl.kx.browser.Panel
import pl.kx.browser.R
import pl.kx.browser.data.Bookmark
import pl.kx.browser.data.SiteLogo
import pl.kx.browser.data.UrlInput
import pl.kx.browser.engine.SiteIcon
import pl.kx.browser.engine.TorState
import pl.kx.browser.engine.UiPrompt

/** Ekran startowy: szklany pasek wyszukiwania i ulubione strony. */
@Composable
fun HomeScreen(browser: Browser) {
    val isTv = browser.isTv
    var edited by remember { mutableStateOf<Bookmark?>(null) }

    LazyVerticalGrid(
        columns = if (isTv) GridCells.Fixed(6) else GridCells.Adaptive(84.dp),
        modifier = Modifier.fillMaxSize().glassSource(depth = 1).safeDrawingPadding(),
        contentPadding = if (isTv) PaddingValues(horizontal = 56.dp, vertical = 28.dp) else PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 8.dp),
    ) {
        fullWidth { Header(browser) }
        fullWidth { SearchBar(browser) }
        if (browser.hasTor && !isTv) fullWidth { TorSwitch(browser) }
        if (browser.tor.state != TorState.Off) fullWidth { TorStatus(browser) }
        if (browser.updater.hasUpdate) fullWidth { UpdateRow(browser, isSelected = true) }
        if (browser.current.isPrivate && !browser.current.isTor) {
            fullWidth {
                Text(
                    "Karta prywatna: historia, ciasteczka i wpisane dane znikną po jej zamknięciu. " +
                        "Dostawca internetu i strony nadal widzą, że je odwiedzasz.",
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = Kx.TextMuted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
                )
            }
        }
        itemsIndexed(browser.library.bookmarks, key = { _, item -> item.id }) { _, bookmark ->
            // Wbudowanego logo nie trzeba pobierać, a w trybie Tor nie łączymy się z niczym, czego nikt nie otworzył.
            if (SiteLogo.of(bookmark.url) == null && browser.tor.state == TorState.Off) {
                LaunchedEffect(bookmark.url) { browser.siteIcons.load(bookmark.url) }
            }
            BookmarkTile(
                bookmark, browser.siteIcons[bookmark.url], isTv,
                onClick = { browser.open(bookmark.url) },
                onLongClick = { edited = bookmark },
            )
        }
        item { AddTile(isTv) { browser.show(addBookmarkPrompt(browser)) } }
    }

    PanelHost(edited, isTv, isLarge = { false }, onClose = { edited = null }) { bookmark ->
        EditBookmarkPanel(browser, bookmark) { edited = null }
    }
}

@Composable
private fun TorSwitch(browser: Browser) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    TorSwitch(browser.tor.state, { browser.toggleTor() })
}

@Composable
private fun TorStatus(browser: Browser) {
    val tab = browser.current
    TorStatus(browser.tor.state, UrlInput.displayHost(tab.url).takeIf { browser.isWaitingForTor(tab) }, browser.tor::turnOn)
}

private fun LazyGridScope.fullWidth(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { content() }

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
    Text(name, Modifier.weight(1f).padding(start = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Kx.Text)
    // Na telewizorze między wyszukiwarką a stronami byłby dodatkowym przystankiem dla pilota, więc jest u góry.
    if (browser.hasTor && browser.isTv) TorSwitch(browser.tor.state, { browser.toggleTor() })
    Row(Modifier.glass(RoundedCornerShape(24.dp), GlassTone.Control), verticalAlignment = Alignment.CenterVertically) {
        TabsButton(browser)
        KxIconButton(Icons.Default.Menu, "Menu", { browser.panel = Panel.Menu() })
    }
}

/** Liczba otwartych kart w ramce, jak w innych przeglądarkach. */
@Composable
fun TabsButton(browser: Browser) = FocusBox(
    { browser.panel = Panel.Tabs },
    Modifier.size(48.dp).semantics { contentDescription = "Karty: ${browser.tabs.size}" },
    shape = CircleShape,
) {
    Box(
        Modifier.align(Alignment.Center).size(23.dp).border(2.dp, Kx.Text, RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text("${browser.tabs.size}", fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = Kx.Text)
    }
}

@Composable
private fun SearchBar(browser: Browser) = Box(
    Modifier.fillMaxWidth().padding(vertical = if (browser.isTv) 18.dp else 14.dp),
    contentAlignment = Alignment.Center,
) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier.widthIn(max = 680.dp).fillMaxWidth().glass(shape, GlassTone.Control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusBox(
            onClick = { browser.panel = Panel.Address },
            modifier = Modifier.weight(1f).then(if (browser.isTv) rememberInitialFocus() else Modifier),
            shape = shape,
        ) {
            Row(
                Modifier.height(64.dp).padding(start = 22.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tab = browser.current
                val icon = if (tab.isTor) torIcon() else if (tab.isPrivate) Icons.Default.Lock else Icons.Default.Search
                Icon(icon, null, Modifier.size(24.dp), tint = if (tab.isTor) Kx.Tor else Kx.PurpleLight)
                Text("Szukaj lub wpisz adres", color = Kx.TextMuted, fontSize = 18.sp, maxLines = 1)
            }
        }
        if (browser.hasMic) MicButton(browser, Modifier.padding(4.dp), size = 56.dp)
    }
}

@Composable
fun MicButton(browser: Browser, modifier: Modifier = Modifier, size: Dp = 48.dp) =
    KxIconButton(ImageVector.vectorResource(R.drawable.ic_mic), VOICE_LABEL, browser::openVoice, modifier, size)

@Composable
internal fun BookmarkTile(bookmark: Bookmark, icon: SiteIcon?, isTv: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val logo = SiteLogo.of(bookmark.url)
    val tint = Kx.Tiles[Math.floorMod(UrlInput.displayHost(bookmark.url).hashCode(), Kx.Tiles.size)]
    val background = if (logo != null || icon != null) null else Brush.verticalGradient(listOf(lerp(tint, Color.White, 0.22f), tint))
    Tile(bookmark.title, isTv, onClick, onLongClick, background) {
        when {
            logo != null -> Image(ImageVector.vectorResource(logo.icon), null, Modifier.size(36.dp * logo.scale))
            icon != null -> Image(icon.image, null, if (icon.isFull) Modifier.fillMaxSize() else Modifier.size(38.dp))
            else -> Text(bookmark.title.take(1).uppercase(), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}

@Composable
private fun AddTile(isTv: Boolean, onClick: () -> Unit) =
    Tile("Dodaj", isTv, onClick, onLongClick = null, background = null) {
        Icon(Icons.Default.Add, null, Modifier.size(28.dp), tint = Kx.PurpleLight)
    }

@Composable
private fun Tile(
    title: String,
    isTv: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    /** Bez własnego tła kafelek jest ze szkła. */
    background: Brush?,
    symbol: @Composable () -> Unit,
) = FocusBox(
    onClick,
    Modifier.fillMaxWidth(),
    onLongClick,
    shape = RoundedCornerShape(26.dp),
    focusedScale = if (isTv) 1.08f else 1f,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val shape = RoundedCornerShape(19.dp)
        Box(
            if (background == null) Modifier.size(64.dp).glass(shape, GlassTone.Tile)
            else Modifier.size(64.dp).clip(shape).background(background).border(1.dp, TileEdge, shape),
            contentAlignment = Alignment.Center,
        ) { symbol() }
        Text(title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val TileEdge = Brush.verticalGradient(listOf(Color(0x73FFFFFF), Color(0x0DFFFFFF)))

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
