package pl.kx.browser.data

object Versions {
    /** Czy [candidate] (np. "v1.2.0") jest nowsza niż [current] (np. "1.1.9"). */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff > 0
        }
        return false
    }

    /**
     * Każdy plik ma silnik tylko dla jednego rodzaju procesora, dlatego jest o połowę mniejszy.
     * Aktualizacja musi być tego samego rodzaju co zainstalowana aplikacja.
     */
    fun apkName(is64Bit: Boolean) = if (is64Bit) "BrowserKX.apk" else "KX-TV.apk"

    private fun parse(version: String): List<Int>? =
        version.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }
}
