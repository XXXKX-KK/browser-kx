package pl.kx.browser.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import pl.kx.browser.data.Versions

data class Update(val version: String, val downloadUrl: String)

/** Na jakim etapie jest aktualizacja przeglądarki. */
sealed interface UpdateState {
    data object Unknown : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object CheckFailed : UpdateState
    data class Available(val update: Update, val hasFailed: Boolean = false) : UpdateState
    data class Downloading(val update: Update, val percent: Int) : UpdateState
    data class Ready(val update: Update, val file: File) : UpdateState
    data class Installing(val update: Update) : UpdateState
}

/**
 * Sprawdza, pobiera i podaje do instalacji nową wersję przeglądarki. O zgodę na instalację zawsze pyta system,
 * i to on odrzuca plik podpisany innym kluczem.
 */
class Updater(
    /** W wersji bez podanego adresu wydań przycisku nie widać. */
    val isEnabled: Boolean,
    private val folder: File,
    val currentVersion: String,
    private val apkName: String,
    private val fetchRelease: suspend () -> String,
    private val download: suspend (url: String, target: File, onProgress: (percent: Int) -> Unit) -> Unit,
    private val install: suspend (File) -> Unit,
) {
    var state by mutableStateOf<UpdateState>(UpdateState.Unknown)
        private set

    val hasUpdate get() = state is UpdateState.Available || state is UpdateState.Downloading || state is UpdateState.Ready ||
        state is UpdateState.Installing

    /** Przy uruchomieniu: sprząta po poprzedniej aktualizacji i sprawdza po cichu, bez zgłaszania braku internetu. */
    suspend fun start() {
        withContext(Dispatchers.IO) {
            folder.listFiles()?.filterNot { it.extension == "apk" && Versions.isNewer(it.nameWithoutExtension, currentVersion) }
                ?.forEach { it.delete() }
        }
        check()
        if (state == UpdateState.CheckFailed) state = UpdateState.Unknown
    }

    /** Jeden przycisk robi zawsze następny krok: sprawdza, pobiera albo instaluje. */
    suspend fun next() = when (val now = state) {
        UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
        is UpdateState.Available -> fetch(now.update)
        is UpdateState.Ready -> if (now.file.exists()) handOver(now) else fetch(now.update)
        UpdateState.Unknown, UpdateState.UpToDate, UpdateState.CheckFailed -> check()
    }

    private suspend fun check() {
        state = UpdateState.Checking
        state = try {
            val update = parse(JSONObject(fetchRelease()))
            when {
                update == null -> UpdateState.UpToDate
                // Pobrana wcześniej, np. gdy system zamknął przeglądarkę podczas nadawania zgody na instalację.
                fileOf(update).exists() -> UpdateState.Ready(update, fileOf(update))
                else -> UpdateState.Available(update)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateState.CheckFailed
        }
    }

    private suspend fun fetch(update: Update) {
        state = UpdateState.Downloading(update, 0)
        val file = fileOf(update)
        val part = File(folder, "${update.version}.part")
        try {
            withContext(Dispatchers.IO) {
                folder.deleteRecursively()
                folder.mkdirs()
            }
            download(update.downloadUrl, part) { state = UpdateState.Downloading(update, it) }
            withContext(Dispatchers.IO) { if (!part.renameTo(file)) throw IOException("Nie można zapisać aktualizacji") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { part.delete() }
            state = UpdateState.Available(update, hasFailed = true)
            return
        }
        handOver(UpdateState.Ready(update, file))
    }

    /** Kopiowanie pliku do systemu trwa chwilę, więc drugie kliknięcie w tym czasie nie może zacząć go od nowa. */
    private suspend fun handOver(ready: UpdateState.Ready) {
        state = UpdateState.Installing(ready.update)
        try {
            install(ready.file)
        } finally {
            state = ready
        }
    }

    private fun fileOf(update: Update) = File(folder, "${update.version}.apk")

    private fun parse(release: JSONObject): Update? {
        val tag = release.getString("tag_name")
        if (!Versions.isNewer(tag, currentVersion)) return null
        val assets = release.getJSONArray("assets")
        val apk = (0 until assets.length()).map(assets::getJSONObject).firstOrNull { it.getString("name") == apkName } ?: return null
        return Update(tag.removePrefix("v"), apk.getString("browser_download_url"))
    }
}

/** Zwykłe zapytanie bez ciasteczek i bez danych o użytkowniku. */
suspend fun GeckoWebExecutor.fetchText(url: String): String {
    val response = fetch(WebRequest(url), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).await()
    val body = response?.body ?: throw IOException("Brak odpowiedzi")
    return withContext(Dispatchers.IO) {
        body.use { if (response.statusCode == 200) it.readBytes().decodeToString() else throw IOException("Błąd ${response.statusCode}") }
    }
}

suspend fun GeckoWebExecutor.downloadTo(url: String, target: File, onProgress: (percent: Int) -> Unit) {
    val response = fetch(WebRequest(url), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).await()
    val body = response?.body ?: throw IOException("Brak odpowiedzi")
    withContext(Dispatchers.IO) {
        body.use { input ->
            if (response.statusCode != 200) throw IOException("Błąd ${response.statusCode}")
            val size = response.headers.entries.firstOrNull { it.key.equals("Content-Length", true) }?.value?.toLongOrNull() ?: 0
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            var percent = 0
            target.outputStream().use { output ->
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    total += read
                    val now = if (size > 0) (total * 100 / size).toInt().coerceAtMost(100) else 0
                    if (now != percent) onProgress(now)
                    percent = now
                }
            }
            // Zerwane połączenie wygląda jak zwykły koniec pliku.
            if (total < size) throw IOException("Połączenie zostało przerwane")
        }
    }
}
