package pl.kx.browser.engine

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.WebResponse
import pl.kx.browser.data.FileNames
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class DownloadedFile(val uri: Uri, val name: String, val mime: String, val size: Long)

/** Pobieranie w toku. */
class ActiveDownload(val name: String, val totalBytes: Long?) {
    var receivedBytes by mutableLongStateOf(0L)
    var error by mutableStateOf<String?>(null)
    internal var job: Job? = null

    fun cancel() {
        job?.cancel()
    }
}

/**
 * Zapisuje pliki do folderu „Pobrane”. Dane zawsze idą przez silnik przeglądarki, nigdy przez systemowe
 * pobieranie, dzięki czemu Tor i VPN obejmą też pliki.
 */
class Downloads(private val context: Context, private val scope: CoroutineScope) {
    val active = mutableStateListOf<ActiveDownload>()

    fun describe(response: WebResponse): Pair<String, Long?> {
        val mime = mimeOf(response)
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        val name = FileNames.choose(response.uri, response.header("Content-Disposition"), extension)
        // Przy kompresji nagłówek podaje rozmiar spakowany, a zapisujemy już rozpakowany plik.
        val isEncoded = response.header("Content-Encoding")?.let { it != "identity" } == true
        val size = response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 && !isEncoded }
        return name to size
    }

    fun start(response: WebResponse, onFinished: (Result<DownloadedFile>) -> Unit) {
        val (name, size) = describe(response)
        val download = ActiveDownload(name, size)
        active.add(0, download)
        download.job = scope.launch {
            val result = runCatching {
                val body = response.body ?: throw IOException("Pusta odpowiedź serwera")
                withContext(Dispatchers.IO) { body.use { save(it, name, mimeForSaving(name, response), download) } }
            }
            active.remove(download)
            if (result.exceptionOrNull() !is kotlinx.coroutines.CancellationException) onFinished(result)
        }
    }

    suspend fun finished(): List<DownloadedFile> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) queryMediaStore() else listPrivateFolder()
    }

    suspend fun delete(file: DownloadedFile) {
        withContext(Dispatchers.IO) { runCatching { context.contentResolver.delete(file.uri, null, null) } }
    }

    fun openIntent(file: DownloadedFile): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, file.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(file: File) = openIntent(DownloadedFile(uriFor(file), file.name, APK_MIME, file.length()))

    private fun mimeOf(response: WebResponse) =
        response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()

    /** Serwery często podają ogólny typ; rozszerzenie nazwy mówi wtedy więcej. */
    private fun mimeForSaving(name: String, response: WebResponse): String {
        val fromName = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        return fromName ?: mimeOf(response) ?: "application/octet-stream"
    }

    private suspend fun save(
        input: InputStream,
        name: String,
        mime: String,
        download: ActiveDownload,
    ): DownloadedFile {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return saveToMediaStore(input, name, mime, download)
        val file = freeFile(name)
        try {
            val size = file.outputStream().use { input.copyTracked(it, download) }
            return DownloadedFile(uriFor(file), file.name, mime, size)
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun saveToMediaStore(
        input: InputStream,
        name: String,
        mime: String,
        download: ActiveDownload,
    ): DownloadedFile {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Nie można zapisać w folderze Pobrane")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Nie można zapisać pliku")
            val size = output.use { input.copyTracked(it, download) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return DownloadedFile(uri, name, mime, size)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private suspend fun InputStream.copyTracked(output: OutputStream, download: ActiveDownload): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val read = read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            total += read
            download.receivedBytes = total
        }
        // Zerwane połączenie wygląda jak zwykły koniec pliku, więc sprawdzamy długość.
        val expected = download.totalBytes
        if (expected != null && total < expected) throw IOException("Połączenie zostało przerwane")
        return total
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryMediaStore(): List<DownloadedFile> {
        val columns = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
        )
        // Bez uprawnień do pamięci widać tylko pliki pobrane przez tę aplikację.
        val cursor = context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns, "${MediaStore.MediaColumns.IS_PENDING} = 0", null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )
        return cursor?.use {
            buildList {
                while (it.moveToNext()) {
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, it.getLong(0))
                    add(DownloadedFile(uri, it.getString(1).orEmpty(), it.getString(2) ?: "*/*", it.getLong(3)))
                }
            }
        }.orEmpty()
    }

    private fun privateFolder(): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "Pobrane").apply { mkdirs() }

    private fun listPrivateFolder(): List<DownloadedFile> =
        privateFolder().listFiles().orEmpty().sortedByDescending { it.lastModified() }.map { file ->
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
            DownloadedFile(uriFor(file), file.name, mime, file.length())
        }

    private fun freeFile(name: String): File {
        val folder = privateFolder()
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        return generateSequence(0) { it + 1 }
            .map { File(folder, if (it == 0) name else "$base ($it)$extension") }
            .first { !it.exists() }
    }

    private fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}

fun WebResponse.header(name: String): String? =
    headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1048576.0)
    else -> "%.2f GB".format(bytes / 1073741824.0)
}
