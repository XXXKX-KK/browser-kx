package pl.kx.browser.data

import java.net.URI
import java.net.URLEncoder

enum class SearchEngine(val label: String, private val template: String, private val options: String = "") {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", DUCKDUCKGO_COLORS),
    GOOGLE("Google", "https://www.google.com/search?q="),
    BRAVE("Brave Search", "https://search.brave.com/search?q="),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query="),
    BING("Bing", "https://www.bing.com/search?q=");

    fun urlFor(query: String): String = template + URLEncoder.encode(query, "UTF-8") + options
}

/**
 * Wyniki w kolorach Browser KX: ciemny motyw, tło, nagłówek, tekst, linki, odwiedzone linki i adresy.
 * Opis: duckduckgo.com/duckduckgo-help-pages/settings/params
 */
private const val DUCKDUCKGO_COLORS = "&kae=d&k7=0b0a10&kj=16131f&k8=f2eefb&k9=be9eff&kaa=9c86cc&kx=b9b1cc"

/** Zamienia to, co wpisał użytkownik, na adres strony albo na wyszukiwanie. */
object UrlInput {
    private const val ONION = ".onion"
    private val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    private val label = Regex("""^[\p{L}\p{N}_]([\p{L}\p{N}_-]*[\p{L}\p{N}_])?$""")
    private val topLevel = Regex("""^(\p{L}{2,}|xn--[a-z0-9-]+)$""", RegexOption.IGNORE_CASE)

    fun resolve(input: String, engine: SearchEngine): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (text.any(Char::isWhitespace)) return engine.urlFor(text)

        val lower = text.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val afterScheme = text.substringAfter("://")
            return if (afterScheme.isEmpty() || afterScheme.startsWith("/")) engine.urlFor(text) else text
        }

        val host = hostOf(text) ?: return engine.urlFor(text)
        return if (isLocalHost(host) || host.endsWith(ONION)) "http://$text" else "https://$text"
    }

    /** Strona istniejąca tylko w sieci Tor. */
    fun isOnion(url: String) = displayHost(url).lowercase().endsWith(ONION)

    /** Nazwa strony do pokazania na kafelku i na pasku, bez `www.`. */
    fun displayHost(url: String): String {
        val host = runCatching { URI(url).host }.getOrNull()
            ?: url.substringAfter("://", "").substringBefore('/').substringBefore('?')
        return host.removePrefix("www.").ifEmpty { url }
    }

    /** Zwraca hosta, jeżeli tekst bez protokołu wygląda na adres. */
    private fun hostOf(text: String): String? {
        val authority = text.takeWhile { it != '/' && it != '?' && it != '#' }
        if (authority.isEmpty() || '@' in authority) return null

        if (authority.startsWith("[")) {
            val end = authority.indexOf(']')
            val rest = if (end > 0) authority.substring(end + 1) else return null
            return authority.substring(0, end + 1).takeIf { ':' in it && isPort(rest) }
        }

        val host = authority.substringBefore(':').lowercase()
        if (!isPort(authority.removePrefix(authority.substringBefore(':')))) return null
        if (host == "localhost") return host
        ipv4.matchEntire(host)?.let { match ->
            return host.takeIf { match.groupValues.drop(1).all { it.toInt() <= 255 } }
        }

        val labels = host.removeSuffix(".").split('.')
        val looksLikeDomain = labels.size >= 2 && labels.all(label::matches) && topLevel.matches(labels.last())
        return host.takeIf { looksLikeDomain }
    }

    private fun isPort(text: String) =
        text.isEmpty() || (text.startsWith(":") && text.drop(1).toIntOrNull() in 1..65535)

    private fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.startsWith("[") || host.endsWith(".local")) return true
        return ipv4.matches(host)
    }
}
