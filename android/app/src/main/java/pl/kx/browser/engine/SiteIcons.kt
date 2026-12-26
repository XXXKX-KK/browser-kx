package pl.kx.browser.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import pl.kx.browser.data.IconLinks
import pl.kx.browser.data.UrlInput

/** Ikona strony. Zamalowana aż po rogi wypełnia cały kafelek, a pozostałe leżą na szkle. */
class SiteIcon(val image: ImageBitmap, val isFull: Boolean)

/**
 * Ikony stron dodanych do ulubionych. Pobiera je prosto z danej strony, bez ciasteczek i bez pośrednika,
 * a potem trzyma w pamięci urządzenia.
 */
class SiteIcons(private val folder: File, private val fetch: suspend (url: String, limit: Int) -> ByteArray?) {
    private val icons = mutableStateMapOf<String, SiteIcon>()
    private val tried = mutableSetOf<String>()

    operator fun get(url: String): SiteIcon? = icons[UrlInput.displayHost(url)]

    suspend fun load(url: String) {
        val host = UrlInput.displayHost(url)
        // Nieudane pobieranie powtarza dopiero następne uruchomienie.
        if ('/' in host || !tried.add(host)) return
        val file = File(folder, "$host.png")
        val bitmap = try {
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) } ?: download(url)?.also { save(it, file) }
        } catch (e: CancellationException) {
            tried.remove(host)
            throw e
        } catch (e: Exception) {
            null
        }
        if (bitmap != null) icons[host] = SiteIcon(bitmap.asImageBitmap(), bitmap.isFull())
    }

    /** Usuwa ikony stron, których nie ma już w ulubionych. */
    suspend fun keepOnly(urls: List<String>) = withContext(Dispatchers.IO) {
        val kept = urls.map { "${UrlInput.displayHost(it)}.png" }
        folder.listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
    }

    private suspend fun download(url: String): Bitmap? {
        val page = fetch(url, MAX_PAGE) ?: return null
        for (address in IconLinks.find(page.decodeToString(), url).take(MAX_TRIES)) {
            val bytes = runCatching { fetch(address, MAX_ICON) }.getOrNull()
            // Przerwane pobieranie to nie brak ikony: ma się powtórzyć, gdy kafelek znów będzie widoczny.
            currentCoroutineContext().ensureActive()
            if (bytes == null) continue
            val bitmap = withContext(Dispatchers.Default) { decode(bytes) } ?: continue
            if (bitmap.width >= MIN_SIZE) return if (bitmap.width > SIZE) bitmap.scale(SIZE, SIZE * bitmap.height / bitmap.width) else bitmap
        }
        return null
    }

    /** Olbrzymi obrazek wczytuje od razu pomniejszony, żeby nie zapchał pamięci telewizora. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inSampleSize = maxOf(1, maxOf(options.outWidth, options.outHeight) / SIZE)
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private suspend fun save(bitmap: Bitmap, file: File) = withContext(Dispatchers.IO) {
        folder.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val SIZE = 192
        const val MIN_SIZE = 24
        const val MAX_TRIES = 4
        const val MAX_PAGE = 512 * 1024
        const val MAX_ICON = 1024 * 1024
    }
}

/** Pobiera początek pliku bez ciasteczek, więc strona nie wie, kto pyta. */
suspend fun GeckoWebExecutor.fetchStart(url: String, limit: Int): ByteArray? {
    val response = fetch(WebRequest.Builder(url).build(), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).await()
    val body = response?.body ?: return null
    return withContext(Dispatchers.IO) { body.use { if (response.statusCode == 200) it.readAtMost(limit) else null } }
}

private fun InputStream.readAtMost(limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var length = 0
    while (length < limit) {
        val count = read(buffer, length, limit - length)
        if (count < 0) break
        length += count
    }
    return buffer.copyOf(length)
}

/** Sprawdza punkty tuż przy środku każdej krawędzi: na okrągłych i luźnych znakach są przezroczyste rogi. */
private fun Bitmap.isFull(): Boolean {
    val x = width / 12
    val y = height / 12
    return listOf(x to y, width - 1 - x to y, x to height - 1 - y, width - 1 - x to height - 1 - y)
        .all { (px, py) -> getPixel(px, py) ushr 24 > 200 }
}
