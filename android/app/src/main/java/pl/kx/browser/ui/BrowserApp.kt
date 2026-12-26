package pl.kx.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.kx.browser.Browser
import pl.kx.browser.Panel
import pl.kx.browser.tv.RemoteControl

@Composable
fun BrowserApp(browser: Browser, remote: RemoteControl, onExit: () -> Unit) = KxTheme {
    GlassTheme(browser.settings.glassMode, browser.isTv) { Screens(browser, remote, onExit) }
}

@Composable
private fun Screens(browser: Browser, remote: RemoteControl, onExit: () -> Unit) {
    BackHandler { if (!browser.goBack()) onExit() }

    Box(Modifier.fillMaxSize().background(Kx.Background)) {
        val tab = browser.current
        Wallpaper(tab.isPrivate, tab.isTor, Modifier.fillMaxSize())
        // Widok strony zostaje w pamięci także pod ekranem startowym, żeby powrót był natychmiastowy.
        PageScreen(browser, remote)
        if (tab.showsHome || browser.isWaitingForTor(tab)) HomeScreen(browser)
        MessageBar(browser.message, Modifier.align(Alignment.BottomCenter))
    }

    val isListening = browser.panel == Panel.Voice
    LaunchedEffect(isListening) { if (isListening) browser.voice.start(browser::submit) else browser.voice.stop() }

    val close = { browser.panel = null }
    PanelHost(browser.panel, browser.isTv, isLarge = { it !is Panel.Menu && it != Panel.Voice }, close) { panel ->
        when (panel) {
            is Panel.Menu -> MenuPanel(browser, panel.element, close)
            Panel.Address -> AddressPanel(browser, close)
            Panel.Voice -> VoicePanel(browser, close)
            Panel.Tabs -> TabsPanel(browser, close)
            Panel.History -> HistoryPanel(browser, close)
            Panel.Downloads -> DownloadsPanel(browser, close)
            Panel.Settings -> SettingsPanel(browser, close)
        }
    }

    browser.prompts.firstOrNull()?.let { prompt -> PromptDialog(prompt) { browser.prompts.remove(prompt) } }
}

@Composable
private fun MessageBar(message: String?, modifier: Modifier) = AnimatedVisibility(
    visible = message != null,
    modifier = modifier.safeDrawingPadding().padding(24.dp),
    enter = fadeIn(),
    exit = fadeOut(),
) {
    Text(
        message.orEmpty(),
        Modifier.glass(RoundedCornerShape(26.dp), GlassTone.Dialog).padding(horizontal = 22.dp, vertical = 14.dp),
        color = Kx.Text,
    )
}
