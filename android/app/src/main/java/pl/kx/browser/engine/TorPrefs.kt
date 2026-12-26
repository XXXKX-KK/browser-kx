package pl.kx.browser.engine

import androidx.annotation.OptIn
import java.io.IOException
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoPreferenceController.SetGeckoPreference
import org.mozilla.geckoview.GeckoRuntime
import pl.kx.browser.data.Settings

/**
 * Ustawienia silnika w trybie Tor. Zapisują się w jego profilu, więc [Settings.hasTorPrefs] pamięta, że trzeba je
 * cofnąć, także wtedy, gdy system zamknie przeglądarkę w trakcie.
 */
@OptIn(ExperimentalGeckoViewApi::class)
class TorPrefs(private val runtime: GeckoRuntime, private val settings: Settings) : TorNetwork {
    override suspend fun routeThrough(port: Int) {
        settings.hasTorPrefs = true
        // Strony nie dowiadują się, że to przeglądarka z Polski.
        runtime.settings.setLocales(arrayOf("en-US"))
        val branch = GeckoPreferenceController.PREF_BRANCH_USER
        val wanted = torPrefs(port).map { (name, value) ->
            when (value) {
                is Boolean -> SetGeckoPreference.setBoolPref(name, value, branch)
                is Int -> SetGeckoPreference.setIntPref(name, value, branch)
                else -> SetGeckoPreference.setStringPref(name, value.toString(), branch)
            }
        }
        val refused = GeckoPreferenceController.setGeckoPrefs(wanted).await().orEmpty().let { set -> wanted.filter { set[it.pref] != true } }
        if (refused.isNotEmpty()) throw IOException("Silnik odrzucił ustawienia: ${refused.map { it.pref }}")
    }

    override suspend fun restore() {
        torPrefs(Tor.BLOCKED_PORT).keys.forEach { GeckoPreferenceController.clearGeckoUserPref(it).await() }
        runtime.settings.setLocales(Engine.LOCALES)
        settings.hasTorPrefs = false
    }
}

internal fun torPrefs(port: Int): Map<String, Any> = mapOf(
    // Wszystko przez Tora, także adresy tego urządzenia. Gdy Tor nie działa, nie ma drogi naokoło.
    "network.proxy.type" to 1,
    "network.proxy.socks" to "127.0.0.1",
    "network.proxy.socks_port" to port,
    "network.proxy.socks_version" to 5,
    "network.proxy.no_proxies_on" to "",
    "network.proxy.allow_hijacking_localhost" to true,
    "network.proxy.failover_direct" to false,
    "network.proxy.allow_bypass" to false,

    // Nazwy stron też zamienia na adresy Tor, a nie dostawca internetu.
    "network.proxy.socks_remote_dns" to true,
    "network.proxy.socks5_remote_dns" to true,
    "network.dns.disabled" to true,
    "network.dns.disablePrefetch" to true,

    // Połączenia, które omijają pośrednika albo zdradzają adres: rozmowy wideo, HTTP/3, sprawdzanie łącza.
    "media.peerconnection.enabled" to false,
    "network.http.http3.enable" to false,
    "network.webtransport.enabled" to false,
    "network.captive-portal-service.enabled" to false,
    "network.connectivity-service.enabled" to false,
    // Filmy z zabezpieczeniem DRM pobierają klucze poza silnikiem, a czytanie na głos wysyła tekst usłudze systemu.
    "media.eme.enabled" to false,
    "media.webspeech.synth.enabled" to false,
    "geo.enabled" to false,

    // Wszyscy w trybie Tor mają wyglądać dla stron tak samo.
    "privacy.resistFingerprinting" to true,
    "privacy.spoof_english" to 2,

    // Strony .onion.
    "network.dns.blockDotOnion" to false,
    "dom.securecontext.allowlist_onions" to true,
    "network.http.referer.hideOnionSource" to true,
)
