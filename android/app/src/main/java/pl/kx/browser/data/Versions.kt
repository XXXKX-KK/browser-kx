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
     * Plik do pierwszej instalacji pasuje do każdego urządzenia, bo ma silnik dla obu rodzajów procesora.
     * Działająca aplikacja wie już, którego używa, więc pobiera plik tylko z nim: o połowę mniejszy.
     */
    fun updateName(is64Bit: Boolean) = if (is64Bit) "KX-aktualizacja-64.apk" else "KX-aktualizacja-32.apk"

    private fun parse(version: String): List<Int>? =
        version.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }
}
