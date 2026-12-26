package pl.kx.browser

import android.app.Application
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.kx.browser.engine.Tor
import pl.kx.browser.engine.TorDaemon
import pl.kx.browser.engine.TorNetwork
import pl.kx.browser.engine.TorReport
import pl.kx.browser.engine.TorState
import pl.kx.browser.engine.torPrefs
import pl.kx.browser.engine.torReport

/** Najważniejsze: bez działającego Tora silnik nie ma żadnej drogi do internetu. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class TorTest {
    private val time = TestScope()
    private val log = mutableListOf<String>()
    private var report: TorReport? = null
    private var areSettingsAccepted = true
    private var readyCount = 0

    private val daemon = object : TorDaemon {
        override suspend fun start() { log += "start" }
        override fun stop() { log += "stop" }
        override suspend fun report() = report
    }
    private val network = object : TorNetwork {
        override suspend fun routeThrough(port: Int) {
            log += "port $port"
            if (!areSettingsAccepted) throw IOException("odrzucone")
        }
        override suspend fun restore() { log += "zwykłe" }
    }
    private val tor = Tor(daemon, network, time.backgroundScope, onReady = { readyCount++ }, now = { time.testScheduler.currentTime })

    private fun pass(milliseconds: Long) {
        time.advanceTimeBy(milliseconds)
        time.runCurrent()
    }

    private fun connect() {
        tor.turnOn()
        report = TorReport(41234, 100, hasCircuit = true)
        pass(1_000)
        assertEquals(TorState.Connected, tor.state)
    }

    @Test
    fun `odcina silnik od sieci zanim Tor wystartuje`() {
        tor.turnOn()
        assertFalse(tor.allowsPages)
        pass(0)
        assertEquals(listOf("port ${Tor.BLOCKED_PORT}", "start"), log)
        assertEquals(TorState.Connecting(0), tor.state)
        assertFalse(tor.allowsPages)
    }

    @Test
    fun `strony ruszają dopiero po zbudowaniu połączenia`() {
        tor.turnOn()
        report = TorReport(null, 0, hasCircuit = false)
        pass(1_000)
        report = TorReport(41234, 45, hasCircuit = false)
        pass(1_000)
        assertEquals(TorState.Connecting(45), tor.state)
        report = TorReport(41234, 100, hasCircuit = false)
        pass(1_000)
        assertFalse(tor.allowsPages)
        assertEquals(0, readyCount)
        report = TorReport(41234, 100, hasCircuit = true)
        pass(1_000)
        assertTrue(tor.allowsPages)
        assertEquals(1, readyCount)
        assertEquals(listOf("port 1", "start", "port 41234"), log)
    }

    @Test
    fun `gdy Tor padnie, ruch jest odcięty od razu i nie wraca na zwykłe łącze`() {
        connect()
        log.clear()
        report = null
        pass(Tor.CALM_MS)
        assertEquals(listOf("port 1"), log)
        assertFalse(tor.allowsPages)
        pass(Tor.LOST_MS + 1_000)
        assertEquals(TorState.Failed, tor.state)
        assertTrue(tor.isOn)
        assertEquals(listOf("port 1", "stop"), log)
    }

    @Test
    fun `po chwilowym braku odpowiedzi łączy się dalej`() {
        connect()
        report = null
        pass(Tor.CALM_MS)
        report = TorReport(41234, 100, hasCircuit = true)
        pass(1_000)
        assertEquals(TorState.Connected, tor.state)
        assertEquals("port 41234", log.last())
    }

    @Test
    fun `nowy port po zmianie sieci`() {
        connect()
        report = TorReport(null, 100, hasCircuit = false)
        pass(Tor.CALM_MS)
        assertEquals("port 1", log.last())
        assertFalse(tor.allowsPages)
        report = TorReport(50000, 100, hasCircuit = true)
        pass(1_000)
        assertEquals("port 50000", log.last())
        assertTrue(tor.allowsPages)
    }

    @Test
    fun `mówi, że utknął, a potem że Tor nie wstał`() {
        tor.turnOn()
        report = TorReport(41234, 10, hasCircuit = false)
        pass(Tor.STUCK_MS + 2_000)
        assertEquals(TorState.Connecting(10, isStuck = true), tor.state)
        report = TorReport(41234, 25, hasCircuit = false)
        pass(1_000)
        assertEquals(TorState.Connecting(25), tor.state)
        tor.turnOff()
        report = null
        tor.turnOn()
        pass(Tor.START_MS + 2_000)
        assertEquals(TorState.Failed, tor.state)
    }

    @Test
    fun `gdy silnik odrzuci ustawienia, Tor nie rusza, a strony zostają zablokowane`() {
        areSettingsAccepted = false
        tor.turnOn()
        pass(1_000)
        assertEquals(TorState.Failed, tor.state)
        assertFalse(tor.allowsPages)
        assertFalse("start" in log)
    }

    @Test
    fun `po awarii czeka na kliknięcie, a strony zostają zablokowane`() {
        tor.waitForRetry()
        assertEquals(TorState.Failed, tor.state)
        pass(Tor.START_MS)
        assertEquals(listOf("port 1"), log)
        assertFalse(tor.allowsPages)
        connect()
        assertEquals(listOf("port 1", "port 1", "start", "port 41234"), log)
    }

    @Test
    fun `wyłączenie zatrzymuje Tora i dopiero potem przywraca zwykłe połączenie`() {
        connect()
        log.clear()
        tor.turnOff()
        assertFalse(tor.allowsPages)
        pass(0)
        assertEquals(listOf("stop", "zwykłe"), log)
        assertEquals(TorState.Off, tor.state)
        assertEquals(2, readyCount)
    }

    @Test
    fun `szybkie przełączanie kończy się na ostatnim wyborze`() {
        tor.turnOn()
        tor.turnOff()
        tor.turnOn()
        report = TorReport(41234, 100, hasCircuit = true)
        pass(1_000)
        assertEquals(TorState.Connected, tor.state)
        assertEquals("port 41234", log.last())
        tor.turnOn()
        tor.turnOff()
        pass(1_000)
        assertEquals(TorState.Off, tor.state)
        assertEquals("zwykłe", log.last())
    }

    @Test
    fun `czyta odpowiedzi Tora`() {
        val phase = """NOTICE BOOTSTRAP PROGRESS=75 TAG=enough_dirinfo SUMMARY="Loaded enough directory info to build circuits""""
        assertEquals(TorReport(35519, 75, hasCircuit = false), torReport("\"127.0.0.1:35519\"", phase, "0"))
        assertEquals(TorReport(null, 0, hasCircuit = true), torReport("", "", "1"))
        assertNull(torReport("\"127.0.0.1:0\"", null, null).port)
    }

    @Test
    fun `ustawienia silnika nie zostawiają drogi obok Tora`() {
        val prefs = torPrefs(41234)
        assertEquals(1, prefs["network.proxy.type"])
        assertEquals("127.0.0.1", prefs["network.proxy.socks"])
        assertEquals(41234, prefs["network.proxy.socks_port"])
        listOf("network.proxy.socks_remote_dns", "network.proxy.socks5_remote_dns", "network.dns.disabled").forEach { assertEquals(it, true, prefs[it]) }
        listOf(
            "network.proxy.failover_direct", "network.proxy.allow_bypass", "media.peerconnection.enabled",
            "network.http.http3.enable", "media.eme.enabled",
        ).forEach { assertEquals(it, false, prefs[it]) }
    }
}
