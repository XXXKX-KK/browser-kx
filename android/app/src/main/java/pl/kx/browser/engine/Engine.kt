package pl.kx.browser.engine

import android.content.Context
import androidx.annotation.OptIn
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoWebExecutor
import pl.kx.browser.data.Settings
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Silnik Firefoksa (GeckoView) skonfigurowany pod Browser KX. Jeden na cały proces. */
class Engine(
    context: Context,
    private val settings: Settings,
    private val isTv: Boolean,
    private val isLowMemory: Boolean,
) {
    private val metrics = context.resources.displayMetrics
    private var appliedDensity = pageDensity()

    val runtime: GeckoRuntime = GeckoRuntime.create(
        context.applicationContext,
        GeckoRuntimeSettings.Builder()
            .locales(LOCALES)
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.STRICT)
                    .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
                    .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                    .build(),
            )
            .globalPrivacyControlEnabled(true)
            .allowInsecureConnections(insecurePolicy())
            .extensionsWebAPIEnabled(false)
            .aboutConfigEnabled(false)
            // Podwójne stuknięcie opóźniałoby każde kliknięcie pilotem.
            .doubleTapZoomingEnabled(!isTv)
            .displayDensityOverride(appliedDensity)
            // Osobny proces dla każdej ramki i reklamy: na telewizorze z 2 GB jedna strona zajmowała ponad 1 GB.
            .apply { if (isLowMemory) fissionEnabled(false) }
            .build(),
    )

    val adBlock = AdBlock(runtime, settings)
    val http = GeckoWebExecutor(runtime)

    /** [container]: karty z różnych pojemników nie widzą nawzajem swoich ciasteczek ani danych. */
    fun newSession(isPrivate: Boolean, container: String?) = GeckoSession(
        GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .contextId(container)
            .useTrackingProtection(true)
            .suspendMediaWhenInactive(true)
            .userAgentMode(userAgentMode())
            .viewportMode(viewportMode())
            .build(),
    )

    fun applySiteMode(session: GeckoSession) {
        session.settings.userAgentMode = userAgentMode()
        session.settings.viewportMode = viewportMode()
        session.reload()
    }

    fun applyHttpsOnly() {
        runtime.settings.setAllowInsecureConnections(insecurePolicy())
    }

    /**
     * Na urządzeniach z małą pamięcią wszystkie strony korzystają z jednego procesu, silnik nie trzyma drugiego na zapas,
     * a pliki tymczasowe zajmują najwyżej [DISK_CACHE_KB].
     * Zapisuje się na stałe, więc przy następnym uruchomieniu działa od początku.
     */
    @OptIn(ExperimentalGeckoViewApi::class)
    suspend fun saveMemory() {
        if (!isLowMemory) return
        runCatching {
            val branch = GeckoPreferenceController.PREF_BRANCH_USER
            GeckoPreferenceController.setGeckoPref("dom.ipc.processPrelaunch.enabled", false, branch).await()
            GeckoPreferenceController.setGeckoPref("dom.ipc.processCount", 1, branch).await()
            GeckoPreferenceController.setGeckoPref("browser.cache.disk.smart_size.enabled", false, branch).await()
            GeckoPreferenceController.setGeckoPref("browser.cache.disk.capacity", DISK_CACHE_KB, branch).await()
        }
    }

    /** Zmienia powiększenie wszystkich stron od razu, bez ponownego uruchamiania. */
    @OptIn(ExperimentalGeckoViewApi::class)
    fun applyZoom() {
        val density = pageDensity()
        if (density == appliedDensity) return
        appliedDensity = density
        GeckoPreferenceController.setGeckoPref(
            "layout.css.devPixelsPerPx",
            density.toString(),
            GeckoPreferenceController.PREF_BRANCH_USER,
        ).accept({ }, { })
    }

    /**
     * Na telewizorze strona ma szerokość [TV_PAGE_WIDTH] jak na laptopie, niezależnie od tego,
     * czy ekran aplikacji ma 1080p czy 4K. Na telefonie zostaje systemowa gęstość.
     */
    private fun pageDensity(): Float {
        val base = if (isTv) maxOf(metrics.widthPixels, metrics.heightPixels) / TV_PAGE_WIDTH else metrics.density
        return base * settings.zoomPercent / 100f
    }

    private fun userAgentMode() =
        if (settings.desktopSites) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        else GeckoSessionSettings.USER_AGENT_MODE_MOBILE

    private fun viewportMode() =
        if (settings.desktopSites) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        else GeckoSessionSettings.VIEWPORT_MODE_MOBILE

    private fun insecurePolicy() =
        if (settings.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE

    companion object {
        val LOCALES = arrayOf("pl-PL", "en-US")
        private const val TV_PAGE_WIDTH = 1280f
        private const val DISK_CACHE_KB = 64 * 1024
    }
}

suspend fun <T> GeckoResult<T>.await(): T? = suspendCancellableCoroutine { continuation ->
    accept(
        { value -> if (continuation.isActive) continuation.resume(value) },
        { error -> if (continuation.isActive) continuation.resumeWithException(error ?: RuntimeException("Gecko")) },
    )
}
