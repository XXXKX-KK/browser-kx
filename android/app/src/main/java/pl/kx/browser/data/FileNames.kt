package pl.kx.browser.data

import java.net.URLDecoder

/** Ustala bezpieczną nazwę pobieranego pliku. */
object FileNames {
    private val extended = Regex("""filename\*\s*=\s*([\w-]+)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
    private val quoted = Regex("""filename\s*=\s*"((?:\\.|[^"\\])*)"""", RegexOption.IGNORE_CASE)
    private val plain = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)
    private const val MAX_LENGTH = 120

    fun choose(url: String, contentDisposition: String?, extensionForMime: String?): String {
        val name = sanitize(fromHeader(contentDisposition) ?: fromUrl(url) ?: "")
            .ifEmpty { "pobrany-plik" }
        return if ('.' in name || extensionForMime == null) name else "$name.$extensionForMime"
    }

    private fun fromHeader(header: String?): String? {
        if (header == null) return null
        extended.find(header)?.let { match ->
            val decoded = decode(match.groupValues[2].trim(), match.groupValues[1])
            if (!decoded.isNullOrBlank()) return decoded
        }
        quoted.find(header)?.let { return it.groupValues[1].replace(Regex("""\\(.)"""), "$1") }
        return plain.find(header)?.groupValues?.get(1)?.trim()
    }

    private fun fromUrl(url: String): String? {
        if (!url.startsWith("http")) return null
        val path = url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "")
        return decode(path.substringAfterLast('/'), "UTF-8")
    }

    private fun decode(text: String, charset: String): String? =
        runCatching { URLDecoder.decode(text.replace("+", "%2B"), charset) }.getOrNull()

    /** Usuwa ścieżki, znaki sterujące i wszystko, co mogłoby udawać inną nazwę. */
    private fun sanitize(name: String): String {
        val clean = name.substringAfterLast('/').substringAfterLast('\\')
            .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT || it in "<>:\"|?*" }
            .trim().trimStart('.')
        if (clean.length <= MAX_LENGTH) return clean
        val extension = clean.substringAfterLast('.', "").take(10)
        return clean.take(MAX_LENGTH - extension.length - 1) + if (extension.isEmpty()) "" else ".$extension"
    }
}
