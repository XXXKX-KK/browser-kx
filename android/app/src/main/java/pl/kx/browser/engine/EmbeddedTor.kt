package pl.kx.browser.engine

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService

/** Tor wbudowany w przeglądarkę. Działa tak długo, jak jest włączony. */
class EmbeddedTor(private val app: Application) : TorDaemon {
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private var socket: LocalSocket? = null
    private var control: TorControlConnection? = null
    private var isStarted = false
    private var answeredAt = 0L

    private val binding = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) = Unit
        override fun onServiceDisconnected(name: ComponentName) = Unit
    }

    /** Przejście np. z Wi-Fi na sieć komórkową. Tor sam zauważyłby je dopiero po minucie albo dwóch. */
    @Volatile
    private var hasNetworkChanged = false
    private val networkWatcher = object : ConnectivityManager.NetworkCallback() {
        private var last: Network? = null

        override fun onAvailable(network: Network) {
            if (last != null && last != network) hasNetworkChanged = true
            last = network
        }
    }

    override suspend fun start() {
        // Pierwsze użycie tej klasy wczytuje kilkumegabajtową bibliotekę, dlatego poza głównym wątkiem.
        withContext(Dispatchers.IO) { TorService.getTorrc(app).writeText(CONFIG) }
        isStarted = true
        answeredAt = 0
        if (!app.bindService(Intent(app, TorService::class.java), binding, Context.BIND_AUTO_CREATE)) throw IOException("Brak usługi")
        connectivity.registerDefaultNetworkCallback(networkWatcher)
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching { connectivity.unregisterNetworkCallback(networkWatcher) }
        runCatching { app.unbindService(binding) }
        disconnect()
    }

    override suspend fun report(): TorReport? {
        val report = ask { tor ->
            val wasFrozen = answeredAt != 0L && SystemClock.elapsedRealtime() - answeredAt > FROZEN_MS
            if (wasFrozen || hasNetworkChanged) {
                hasNetworkChanged = false
                reconnect(tor)
            }
            torReport(
                tor.getInfo("net/listeners/socks"), tor.getInfo("status/bootstrap-phase"), tor.getInfo("status/circuit-established"),
            )
        }
        if (report != null) answeredAt = SystemClock.elapsedRealtime()
        return report
    }

    /**
     * Po uśpieniu telefonu albo zmianie sieci dawne połączenia Tora są martwe, choć on jeszcze o tym nie wie.
     * To je zrywa i od razu zaczyna nowe.
     */
    private fun reconnect(tor: TorControlConnection) {
        tor.setConf("DisableNetwork", "1")
        tor.setConf("DisableNetwork", "0")
    }

    private suspend fun ask(question: (TorControlConnection) -> TorReport): TorReport? = withTimeoutOrNull(ANSWER_MS) {
        runInterruptible(Dispatchers.IO) {
            try {
                question(control ?: connect())
            } catch (e: IOException) {
                disconnect()
                null
            }
        }
    }

    /** Osobne połączenie sterujące: tego, którego używa sama usługa, nie wolno pytać, zanim ona się nim przywita. */
    private fun connect(): TorControlConnection {
        val path = File(TorService.getTorrc(app).parentFile, "data/ControlSocket").path
        val opened = LocalSocket()
        socket = opened
        opened.connect(LocalSocketAddress(path, LocalSocketAddress.Namespace.FILESYSTEM))
        return TorControlConnection(opened.inputStream, opened.outputStream).apply {
            launchThread(true)
            authenticate(ByteArray(0))
            control = this
        }
    }

    private fun disconnect() {
        control = null
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        /** Biblioteka Tora używa funkcji systemu, których starsze Androidy nie mają. */
        val isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        private const val ANSWER_MS = 10_000L

        /** Odpowiedzi przychodzą co kilka sekund, więc taka przerwa oznacza, że system wstrzymał aplikację. */
        private const val FROZEN_MS = 60_000L

        /** Port wybiera sam Tor i widzi go tylko to urządzenie. Drugie wejście (HTTP) jest niepotrzebne. */
        private val CONFIG = """
            SOCKSPort 127.0.0.1:auto
            HTTPTunnelPort 0
            ClientOnly 1
            AvoidDiskWrites 1
        """.trimIndent() + "\n"
    }
}
