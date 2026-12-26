package pl.kx.browser.data

import java.net.URI

/** Znajduje w kodzie strony adresy jej ikon, od najlepszej. */
object IconLinks {
    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val ATTRIBUTE = Regex("([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")

    fun find(html: String, pageUrl: String): List<String> {
        val declared = LINK.findAll(html).mapNotNull { link ->
            val attributes = ATTRIBUTE.findAll(link.value).associate { match ->
                match.groupValues[1].lowercase() to match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
            }
            val rel = attributes["rel"].orEmpty().lowercase().split(' ')
            val href = attributes["href"].orEmpty().replace("&amp;", "&")
            val isTouch = rel.any { it.startsWith("apple-touch-icon") }
            // Rysunków SVG Android nie potrafi wczytać.
            if ((!isTouch && "icon" !in rel) || href.isEmpty() || href.substringBefore('?').endsWith(".svg", true)) return@mapNotNull null
            val size = attributes["sizes"].orEmpty().lowercase().substringBefore('x').toIntOrNull() ?: if (isTouch) 180 else 32
            resolve(pageUrl, href)?.let { it to size }
        }.toList()
        // Większe od 256 niczego nie poprawią na kafelku, a dłużej się pobierają.
        val best = declared.sortedByDescending { (_, size) -> if (size <= 256) size else 256 - size / 100 }
        return (best.map { it.first } + listOfNotNull(resolve(pageUrl, "/favicon.ico"))).distinct()
    }

    private fun resolve(base: String, href: String): String? =
        runCatching { URI(base).resolve(href.trim()).toString() }.getOrNull()?.takeIf { it.startsWith("http") }
}
