package pl.kx.browser.engine

import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import pl.kx.browser.data.Settings

/** Blokada reklam: dodatek uBlock Origin pobierany z oficjalnego katalogu Mozilli i sprawdzany po podpisie. */
class AdBlock(runtime: GeckoRuntime, private val settings: Settings) {
    enum class State(val label: String) {
        OFF("Wyłączona"),
        PREPARING("Przygotowywanie…"),
        ACTIVE("Włączona (uBlock Origin)"),
        FAILED("Nie udało się pobrać. Spróbuję przy następnym uruchomieniu."),
    }

    var state by mutableStateOf(State.OFF)
        private set

    private val controller = runtime.webExtensionController

    init {
        controller.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val trusted = extension.id == ID
                return GeckoResult.fromValue(WebExtension.PermissionPromptResponse(trusted, trusted, false))
            }

            override fun onUpdatePrompt(
                extension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>,
                newDataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> =
                if (extension.id == ID) GeckoResult.allow() else GeckoResult.deny()
        })
        // Gdy brakuje pamięci, system zamyka proces dodatku, a silnik po kilku razach przestaje go wznawiać.
        controller.setExtensionProcessDelegate(object : WebExtensionController.ExtensionProcessDelegate {
            override fun onDisabledProcessSpawning() = controller.enableExtensionProcessSpawning()
        })
    }

    /** Doprowadza dodatek do stanu wybranego w ustawieniach. */
    suspend fun sync(onFirstInstall: () -> Unit = {}) {
        val wanted = settings.adBlock
        runCatching { removeScriptTimeLimit() }
        state = if (wanted) State.PREPARING else State.OFF
        state = try {
            val installed = controller.list().await().orEmpty().firstOrNull { it.id == ID }
            when {
                installed == null && !wanted -> State.OFF
                installed == null -> {
                    controller.install(URL).await()
                    onFirstInstall()
                    State.ACTIVE
                }
                !wanted -> {
                    controller.disable(installed, WebExtensionController.EnableSource.USER).await()
                    State.OFF
                }
                else -> {
                    val enabled = controller.enable(installed, WebExtensionController.EnableSource.USER).await()
                    // Filtry aktualizują się same; to aktualizuje sam dodatek.
                    runCatching { controller.update(enabled ?: installed).await() }
                    State.ACTIVE
                }
            }
        } catch (e: Exception) {
            Log.w("BrowserKX", "Blokada reklam: $e")
            State.FAILED
        }
    }

    /**
     * Do czasu wczytania filtrów uBlock wstrzymuje wszystkie strony. Na wolnym telewizorze trwa to dłużej niż
     * 20 s, po których silnik przerywa skrypt, a wtedy strony nie wczytałyby się już nigdy. Stąd brak limitu.
     */
    @OptIn(ExperimentalGeckoViewApi::class)
    private suspend fun removeScriptTimeLimit() {
        GeckoPreferenceController
            .setGeckoPref("dom.max_script_run_time", 0, GeckoPreferenceController.PREF_BRANCH_USER)
            .await()
    }

    private companion object {
        const val ID = "uBlock0@raymondhill.net"
        const val URL = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
    }
}
