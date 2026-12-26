package pl.kx.browser.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class DeviceMode(val label: String) { AUTO("Automatycznie"), TV("Telewizor (pilot)"), TOUCH("Telefon (dotyk)") }

enum class GlassMode(val label: String) {
    AUTO("Automatycznie"), ON("Włączony"), OFF("Wyłączony");

    /** Rozmywanie obrazu działa od Androida 12, a na urządzeniach z małą pamięcią przycinałoby menu. */
    fun isGlassOn(sdk: Int, isLowRam: Boolean) = when (this) {
        AUTO -> sdk >= 31 && !isLowRam
        ON -> true
        OFF -> false
    }
}

/** Ustawienia zapisane na urządzeniu. Każda zmiana od razu odświeża ekran. */
class Settings(context: Context, tvByDefault: Boolean) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var searchEngine by enumPref("searchEngine", SearchEngine.DUCKDUCKGO, SearchEngine::valueOf)
    var deviceMode by enumPref("deviceMode", DeviceMode.AUTO, DeviceMode::valueOf)
    var glassMode by enumPref("glassMode", GlassMode.AUTO, GlassMode::valueOf)
    var adBlock by pref("adBlock", true, { getBoolean(it, true) }, { k, v -> putBoolean(k, v) })
    var httpsOnly by pref("httpsOnly", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })
    var restoreTabs by pref("restoreTabs", true, { getBoolean(it, true) }, { k, v -> putBoolean(k, v) })
    var desktopSites by pref("desktopSites", tvByDefault, { getBoolean(it, tvByDefault) }, { k, v -> putBoolean(k, v) })
    var zoomPercent by pref("zoomPercent", 100, { getInt(it, 100) }, { k, v -> putInt(k, v) })
    var cursorSpeedPercent by pref("cursorSpeed", 100, { getInt(it, 100) }, { k, v -> putInt(k, v) })
    var cursorHintShown by pref("cursorHintShown", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })
    var voiceNoticeShown by pref("voiceNoticeShown", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })

    var torNoticeShown by pref("torNoticeShown", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })

    /** Tor zostaje włączony także po ponownym uruchomieniu. Inaczej strony poszłyby zwykłym łączem, choć nikt go nie wyłączył. */
    var isTorOn by pref("torOn", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })

    /** Silnik ma zapisane ustawienia Tora. */
    var hasTorPrefs by pref("torPrefs", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })

    /** Zostaje włączone, gdy poprzednie uruchomienie urwało się, zanim aplikacja zdążyła popracować. */
    var isStartUnfinished by pref("startUnfinished", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })
    var defaultsAdded by pref("defaultsAdded", false, { getBoolean(it, false) }, { k, v -> putBoolean(k, v) })

    private fun <E : Enum<E>> enumPref(key: String, default: E, parse: (String) -> E) = pref(
        key, default,
        { name -> getString(name, null)?.let { runCatching { parse(it) }.getOrNull() } ?: default },
        { name, value -> putString(name, value.name) },
    )

    private fun <T : Any> pref(
        key: String,
        default: T,
        read: android.content.SharedPreferences.(String) -> T,
        write: android.content.SharedPreferences.Editor.(String, T) -> Unit,
    ): ReadWriteProperty<Any?, T> = object : ReadWriteProperty<Any?, T> {
        private var state by mutableStateOf(runCatching { prefs.read(key) }.getOrDefault(default))

        override fun getValue(thisRef: Any?, property: KProperty<*>) = state

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state = value
            prefs.edit { write(key, value) }
        }
    }

    companion object {
        val ZOOM_STEPS = listOf(50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200)
        val CURSOR_SPEED_STEPS = listOf(50, 75, 100, 125, 150, 200)
    }
}
