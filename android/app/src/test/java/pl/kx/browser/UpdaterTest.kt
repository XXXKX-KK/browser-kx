package pl.kx.browser

import android.app.Application
import android.content.pm.PackageInstaller
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.kx.browser.engine.Update
import pl.kx.browser.engine.UpdateState
import pl.kx.browser.engine.Updater
import pl.kx.browser.engine.installFailure
import pl.kx.browser.ui.updateTexts

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class UpdaterTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val folder get() = File(temporary.root, "updates")
    private val update = Update("0.3.0", "https://github.com/KX-aktualizacja-32.apk")
    private val installed = mutableListOf<String>()
    private val seen = mutableListOf<UpdateState>()
    private var release: String? = release("v0.3.0")
    private var isDownloadWorking = true

    private fun release(tag: String, file: String = "KX-aktualizacja-32.apk") =
        """{"tag_name":"$tag","assets":[{"name":"Inny.apk","browser_download_url":"https://x"},
           {"name":"$file","browser_download_url":"https://github.com/$file"}]}"""

    private fun updater(): Updater {
        lateinit var updater: Updater
        updater = Updater(
            isEnabled = true, folder, "0.2.2", "KX-aktualizacja-32.apk",
            fetchRelease = { release ?: throw IOException("brak sieci") },
            download = { url, target, onProgress ->
                assertEquals(update.downloadUrl, url)
                target.writeText("początek")
                onProgress(50)
                seen += updater.state
                if (!isDownloadWorking) throw IOException("zerwane")
            },
            install = {
                assertEquals(UpdateState.Installing(update), updater.state)
                // Niecierpliwe drugie kliknięcie nic nie robi.
                updater.next()
                installed += it.name
            },
        )
        return updater
    }

    // Osobno, bo z runBlocking w teście powstałby plik z polskimi znakami w nazwie.
    private fun Updater.click() = runBlocking { next() }
    private fun Updater.launchApp() = runBlocking { start() }

    @Test
    fun `sprawdza, pobiera i otwiera instalację`() {
        val updater = updater()
        updater.click()
        assertEquals(UpdateState.Available(update), updater.state)
        assertTrue(updater.hasUpdate)
        updater.click()
        assertEquals(listOf(UpdateState.Downloading(update, 50)), seen)
        assertEquals(UpdateState.Ready(update, File(folder, "0.3.0.apk")), updater.state)
        assertEquals(listOf("0.3.0.apk"), installed)
        // Ktoś cofnął się z instalacji: plik nie pobiera się drugi raz.
        updater.click()
        assertEquals(2, installed.size)
        assertEquals(1, seen.size)
    }

    @Test
    fun `ta sama, starsza albo niekompletna wersja to nie aktualizacja`() {
        for (answer in listOf(release("v0.2.2"), release("v0.1.0"), release("v0.3.0", "BrowserKX.apk"))) {
            release = answer
            val updater = updater()
            updater.click()
            assertEquals(UpdateState.UpToDate, updater.state)
            assertFalse(updater.hasUpdate)
        }
    }

    @Test
    fun `brak internetu widać tylko po kliknięciu`() {
        release = null
        val updater = updater()
        updater.launchApp()
        assertEquals(UpdateState.Unknown, updater.state)
        updater.click()
        assertEquals(UpdateState.CheckFailed, updater.state)
        release = release("v0.3.0")
        updater.click()
        assertEquals(UpdateState.Available(update), updater.state)
    }

    @Test
    fun `zerwane pobieranie można powtórzyć i nie zostawia śmieci`() {
        isDownloadWorking = false
        val updater = updater()
        updater.click()
        updater.click()
        assertEquals(UpdateState.Available(update, hasFailed = true), updater.state)
        assertEquals(emptyList<String>(), folder.list()!!.toList())
        assertEquals(emptyList<String>(), installed)
        isDownloadWorking = true
        updater.click()
        assertEquals(listOf("0.3.0.apk"), installed)
    }

    @Test
    fun `po uruchomieniu zostaje tylko plik, który jeszcze się przyda`() {
        folder.mkdirs()
        for (name in listOf("0.2.2.apk", "0.2.1.apk", "0.3.0.part", "0.3.0.apk")) File(folder, name).writeText("x")
        val updater = updater()
        updater.launchApp()
        assertEquals(listOf("0.3.0.apk"), folder.list()!!.toList())
        assertEquals(UpdateState.Ready(update, File(folder, "0.3.0.apk")), updater.state)
    }

    @Test
    fun `napisy mówią, co zrobi kliknięcie`() {
        assertEquals("Sprawdź aktualizację" to "Masz najnowszą wersję 0.2.2", updateTexts(UpdateState.UpToDate, "0.2.2"))
        assertEquals("Jest nowa wersja 0.3.0" to "Kliknij, żeby pobrać i zainstalować", updateTexts(UpdateState.Available(update), "0.2.2"))
    }

    @Test
    fun `odmowa instalacji podaje powód`() {
        assertEquals("Instalacja została przerwana.", installFailure(PackageInstaller.STATUS_FAILURE_ABORTED, "User rejected"))
        assertEquals("Nie udało się zainstalować nowej wersji: INSTALL_X", installFailure(PackageInstaller.STATUS_FAILURE_INVALID, "INSTALL_X"))
        assertEquals("Nie udało się zainstalować nowej wersji.", installFailure(PackageInstaller.STATUS_FAILURE, null))
    }
}
