package pl.kx.browser.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import pl.kx.browser.Browser
import pl.kx.browser.engine.UpdateState

/** Aktualizacja przeglądarki w jednym wierszu: każde kliknięcie robi następny krok. */
@Composable
fun UpdateRow(browser: Browser, modifier: Modifier = Modifier, isSelected: Boolean = false) {
    val (title, subtitle) = updateTexts(browser.updater.state, browser.updater.currentVersion)
    KxRow(title, browser::continueUpdate, modifier, subtitle, icon = Icons.Default.Refresh, isSelected = isSelected)
}

fun updateTexts(state: UpdateState, current: String): Pair<String, String> = when (state) {
    UpdateState.Unknown -> CHECK to "Masz wersję $current"
    UpdateState.Checking -> CHECK to "Sprawdzam…"
    UpdateState.UpToDate -> CHECK to "Masz najnowszą wersję $current"
    UpdateState.CheckFailed -> CHECK to "Nie udało się sprawdzić. Zobacz, czy działa internet, i kliknij ponownie"
    is UpdateState.Available -> "Jest nowa wersja ${state.update.version}" to
        if (state.hasFailed) "Nie udało się pobrać. Kliknij, żeby spróbować ponownie" else "Kliknij, żeby pobrać i zainstalować"
    is UpdateState.Downloading -> "Pobieram wersję ${state.update.version}" to "${state.percent}%. Nie wychodź z przeglądarki"
    is UpdateState.Ready -> "Zainstaluj wersję ${state.update.version}" to "Kliknij i potwierdź. Przeglądarka się zamknie, więc otwórz ją potem ponownie"
    is UpdateState.Installing -> "Instaluję wersję ${state.update.version}" to "Zaraz pojawi się pytanie systemu"
}

private const val CHECK = "Sprawdź aktualizację"
