package pl.kx.browser.ui

import android.app.Activity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView
import pl.kx.browser.Browser
import pl.kx.browser.Panel
import pl.kx.browser.data.UrlInput
import pl.kx.browser.engine.Tab
import pl.kx.browser.engine.await
import pl.kx.browser.tv.RemoteControl

/** Strona. Na telewizorze zajmuje cały ekran i ma kursor, na telefonie ma pasek adresu. */
@Composable
fun PageScreen(browser: Browser, remote: RemoteControl) {
    val tab = browser.current
    val isTv = browser.isTv
    val isFullscreen = tab.isFullscreen
    val isPageVisible = !tab.showsHome && !browser.isWaitingForTor(tab)

    val isCovered = isPageVisible && LocalGlass.current.isOn && (browser.panel != null || browser.prompts.isNotEmpty())
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(isCovered, tab) { picture = if (isCovered) remote.view?.takePicture() else null }
    WindowState(isFullscreen, keepScreenOn = tab.isPlaying && isPageVisible)

    val insets = if (isFullscreen || isTv) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()
    Column(Modifier.fillMaxSize().then(insets).imePadding()) {
        if (!isTv && !isFullscreen && isPageVisible) AddressBar(browser, tab)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PageView(tab, isPageVisible, Modifier.fillMaxSize().onSizeChanged { remote.resize(it.width, it.height) }) {
                remote.view = it
                // Silnik oddaje zdjęcie strony dopiero wtedy, gdy skończy rysować.
                browser.finishDrawing = { it.takePicture() }
            }
            picture?.let { PageBehindGlass(it, Modifier.fillMaxSize()) }
            if (isPageVisible && tab.isLoading) LoadingLine(tab.progress)
            if (remote.isCursorVisible) Cursor(remote)
            if (isTv && isPageVisible) CursorHint(browser, Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun PageView(tab: Tab, isVisible: Boolean, modifier: Modifier, onCreated: (GeckoView) -> Unit) {
    val session = tab.session
    AndroidView(
        factory = { context ->
            GeckoView(context).apply {
                // Bez tego między stronami ekran telewizora błyskałby na biało.
                coverUntilFirstPaint(Kx.Background.toArgb())
                onCreated(this)
            }
        },
        modifier = modifier,
        update = { view ->
            if (view.session !== session) {
                view.releaseSession()
                view.coverUntilFirstPaint(Kx.Background.toArgb())
                if (session != null) view.setSession(session)
            }
            val visibility = if (isVisible) View.VISIBLE else View.GONE
            if (view.visibility != visibility) view.visibility = visibility
            if (isVisible && !view.hasFocus()) view.requestFocus()
        },
    )
}

private suspend fun GeckoView.takePicture(): ImageBitmap? = try {
    capturePixels().await()?.asImageBitmap()
} catch (e: IllegalStateException) {
    // Strona jeszcze nic nie narysowała: szkło pokaże wtedy samo tło.
    null
}

@Composable
private fun WindowState(isFullscreen: Boolean, keepScreenOn: Boolean) {
    val view = LocalView.current
    LaunchedEffect(isFullscreen, keepScreenOn) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (keepScreenOn) window.addFlags(flag) else window.clearFlags(flag)

        val bars = WindowCompat.getInsetsController(window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isFullscreen) bars.hide(WindowInsetsCompat.Type.systemBars())
        else bars.show(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun AddressBar(browser: Browser, tab: Tab) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).glass(RoundedCornerShape(26.dp), GlassTone.Control),
    verticalAlignment = Alignment.CenterVertically,
) {
    KxIconButton(Icons.Default.Home, "Strona startowa", { browser.goHome() })
    FocusBox({ browser.panel = Panel.Address }, Modifier.weight(1f), shape = RoundedCornerShape(24.dp)) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tab.isTor) Icon(torIcon(), "Przez Tora", Modifier.size(18.dp), Kx.Tor)
            // Połączenie ze stroną .onion szyfruje sam Tor.
            if (tab.isSecure || UrlInput.isOnion(tab.url)) Icon(Icons.Default.Lock, "Połączenie szyfrowane", Modifier.size(16.dp), Kx.TextMuted)
            else if (!tab.isLoading) {
                Icon(Icons.Default.Warning, "Połączenie bez szyfrowania", Modifier.size(16.dp), Kx.Danger)
            }
            Text(UrlInput.displayHost(tab.url), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
        }
    }
    TabsButton(browser)
    KxIconButton(Icons.Default.MoreVert, "Menu", { browser.panel = Panel.Menu() })
}

@Composable
private fun LoadingLine(progress: Int) = Box(
    Modifier.fillMaxWidth(progress.coerceIn(5, 100) / 100f).height(3.dp).background(Kx.PurpleLight),
)

@Composable
private fun Cursor(remote: RemoteControl) {
    val path = remember { Path() }
    Canvas(
        Modifier.size(30.dp).graphicsLayer {
            // Odczyt położenia dopiero tutaj: ruch kursora nie przebudowuje reszty ekranu.
            translationX = remote.position.x
            translationY = remote.position.y
            val scale = if (remote.isPressed) 0.8f else 1f
            scaleX = scale
            scaleY = scale
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        },
    ) {
        val unit = size.width / 24f
        path.reset()
        path.moveTo(1.5f * unit, 1.5f * unit)
        path.lineTo(1.5f * unit, 19f * unit)
        path.lineTo(6.2f * unit, 14.8f * unit)
        path.lineTo(9.4f * unit, 21.8f * unit)
        path.lineTo(12.6f * unit, 20.4f * unit)
        path.lineTo(9.5f * unit, 13.6f * unit)
        path.lineTo(15.8f * unit, 13.2f * unit)
        path.close()
        drawPath(path, Color.White, style = Stroke(3.4f * unit, join = StrokeJoin.Round))
        drawPath(path, Kx.Purple)
    }
}

/** Krótka ściąga z klawiszy, pokazywana tylko przy pierwszej otwartej stronie. */
@Composable
private fun CursorHint(browser: Browser, modifier: Modifier) {
    var isVisible by remember { mutableStateOf(!browser.settings.cursorHintShown) }
    if (!isVisible) return
    LaunchedEffect(Unit) {
        delay(9_000)
        browser.settings.cursorHintShown = true
        isVisible = false
    }
    Text(
        "Strzałki: kursor  •  OK: kliknij  •  Przytrzymaj OK: menu  •  Wstecz: cofnij\n" +
            "Dojedź kursorem do krawędzi, żeby przewinąć stronę",
        modifier.padding(24.dp).glass(RoundedCornerShape(26.dp), GlassTone.Dialog)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        color = Kx.Text, textAlign = TextAlign.Center, lineHeight = 24.sp,
    )
}
