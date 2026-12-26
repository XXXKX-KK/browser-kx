package pl.kx.browser

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.kx.browser.engine.SiteIcons

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class SiteIconsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val asked = mutableListOf<String>()
    private var beforeAnswer: (String) -> Unit = {}
    private val page = "https://www.onet.pl/"

    private fun icons(vararg files: Pair<String, ByteArray>) = SiteIcons(folder.root) { url, _ ->
        asked += url
        beforeAnswer(url)
        files.toMap()[url]
    }

    private fun offline() = SiteIcons(folder.root) { url, _ ->
        asked += url
        throw IOException("brak sieci")
    }

    // Osobno, bo z runBlocking w teście powstałby plik z polskimi znakami w nazwie, a nie każdy system go zapisze.
    private fun load(icons: SiteIcons, url: String) = runBlocking { icons.load(url) }
    private fun cancelDuringDownload(icons: SiteIcons) = runBlocking {
        val job = launch(start = CoroutineStart.LAZY) { icons.load(page) }
        beforeAnswer = { if (it.endsWith("dobra.png")) job.cancel() }
        job.join()
        beforeAnswer = {}
    }
    private fun keepOnly(icons: SiteIcons, urls: List<String>) = runBlocking { icons.keepOnly(urls) }

    private fun png(size: Int, color: Int = Color.RED): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private val html = """<link rel="icon" sizes="192x192" href="/zla.png"><link rel="icon" sizes="96x96" href="/dobra.png">""".toByteArray()

    @Test
    fun `bierze pierwszą ikonę, którą da się wczytać`() {
        val icons = icons(page to html, "${page}zla.png" to "to nie obrazek".toByteArray(), "${page}dobra.png" to png(96))
        load(icons, page)
        assertEquals(96, icons[page]!!.image.width)
        assertTrue(icons[page]!!.isFull)
    }

    @Test
    fun `następnym razem ikona jest z pamięci urządzenia`() {
        load(icons(page to html, "${page}dobra.png" to png(96)), page)
        asked.clear()
        val later = icons()
        load(later, page)
        assertNotNull(later[page])
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `gdy strona nie działa, zostaje litera i nie ma kolejnych prób`() {
        val icons = offline()
        load(icons, page)
        load(icons, page)
        assertNull(icons[page])
        assertEquals(listOf(page), asked)
    }

    @Test
    fun `przerwane pobieranie powtarza się później`() {
        val icons = icons(page to html, "${page}dobra.png" to png(96))
        cancelDuringDownload(icons)
        assertNull(icons[page])
        load(icons, page)
        assertNotNull(icons[page])
    }

    @Test
    fun `olbrzymia ikona jest zmniejszana, a maleńka pomijana`() {
        val big = icons(page to html, "${page}dobra.png" to png(2000))
        load(big, page)
        assertTrue(big[page]!!.image.width in 96..192)

        val small = icons("https://wp.pl/" to ByteArray(0), "https://wp.pl/favicon.ico" to png(16))
        load(small, "https://wp.pl/")
        assertNull(small["https://wp.pl/"])
    }

    @Test
    fun `znak z przezroczystymi rogami leży na szkle`() {
        val icons = icons(page to html, "${page}dobra.png" to png(96, Color.TRANSPARENT))
        load(icons, page)
        assertFalse(icons[page]!!.isFull)
    }

    @Test
    fun `usuwa ikony stron, których nie ma w ulubionych`() {
        val icons = icons(page to html, "${page}dobra.png" to png(96))
        load(icons, page)
        keepOnly(icons, listOf(page))
        assertEquals(1, folder.root.list()!!.size)
        keepOnly(icons, emptyList())
        assertEquals(0, folder.root.list()!!.size)
    }
}
