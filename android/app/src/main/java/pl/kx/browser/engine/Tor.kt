package pl.kx.browser.engine

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface TorState {
    /** Zwykłe połączenie. */
    data object Off : TorState

    /** Silnik wraca do zwykłego połączenia. */
    data object Leaving : TorState

    /** [isStuck]: od dłuższego czasu nic się nie posuwa. */
    data class Connecting(val percent: Int, val isStuck: Boolean = false) : TorState
    data object Connected : TorState
    data object Failed : TorState
}

/** Co Tor mówi o sobie. [port]: gdzie czeka na ruch przeglądarki. */
data class TorReport(val port: Int?, val percent: Int, val hasCircuit: Boolean)

/** Program Tor. */
interface TorDaemon {
    suspend fun start()
    fun stop()

    /** Null, gdy Tor jeszcze nie wstał albo już nie działa. */
    suspend fun report(): TorReport?
}

/** Połączenia silnika. */
interface TorNetwork {
    /** Cały ruch silnika idzie do Tora na tym porcie i nie ma innej drogi. */
    suspend fun routeThrough(port: Int)

    /** Przywraca zwykłe połączenie. */
    suspend fun restore()
}

/**
 * Włącza Tora i pilnuje, żeby bez niego nic się nie wczytało. Ruch silnika jest odcięty, zanim Tor wystartuje,
 * dostaje drogę dopiero przez działającego Tora i traci ją od razu, gdy Tor padnie.
 */
class Tor(
    private val daemon: TorDaemon,
    private val network: TorNetwork,
    private val scope: CoroutineScope,
    /** Od teraz wolno wczytywać strony: przez Tora albo zwykłym połączeniem. */
    private val onReady: () -> Unit,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    var state by mutableStateOf<TorState>(TorState.Off)
        private set

    val isOn get() = state != TorState.Off && state != TorState.Leaving
    val allowsPages get() = state == TorState.Off || state == TorState.Connected

    private var job: Job? = null

    fun turnOn() {
        state = TorState.Connecting(0)
        relaunch {
            try {
                network.routeThrough(BLOCKED_PORT)
                daemon.start()
                watch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("BrowserKX", "Tor: $e")
            }
            daemon.stop()
            state = TorState.Failed
        }
    }

    /** Strony są zablokowane, a Tor czeka, aż ktoś kliknie „Spróbuj ponownie”. */
    fun waitForRetry() {
        state = TorState.Failed
        relaunch { runCatching { network.routeThrough(BLOCKED_PORT) } }
    }

    fun turnOff() {
        state = TorState.Leaving
        relaunch {
            daemon.stop()
            // Gdyby się nie udało, silnik zostaje odcięty od sieci, a naprawi to następne uruchomienie.
            runCatching { network.restore() }
            state = TorState.Off
            onReady()
        }
    }

    /** Szybkie przełączanie tam i z powrotem: następna zmiana czeka, aż poprzednia się wycofa. */
    private fun relaunch(change: suspend () -> Unit) {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            change()
        }
    }

    /** Kończy się dopiero wtedy, gdy Tor przestanie odpowiadać. Ruch jest już wtedy odcięty. */
    private suspend fun watch() {
        var port = BLOCKED_PORT
        var hasAnswered = false
        var answeredAt = now()
        var percent = 0
        var movedAt = now()
        while (true) {
            val report = daemon.report()
            val time = now()
            if (report == null) {
                if (hasAnswered && port != BLOCKED_PORT) {
                    network.routeThrough(BLOCKED_PORT)
                    port = BLOCKED_PORT
                    state = TorState.Connecting(0)
                }
                if (time - answeredAt > if (hasAnswered) LOST_MS else START_MS) return
            } else {
                hasAnswered = true
                answeredAt = time
                val target = report.port ?: BLOCKED_PORT
                if (target != port) {
                    network.routeThrough(target)
                    port = target
                }
                if (report.percent != percent) {
                    percent = report.percent
                    movedAt = time
                }
                if (port != BLOCKED_PORT && report.percent == 100 && report.hasCircuit) {
                    movedAt = time
                    if (state != TorState.Connected) {
                        state = TorState.Connected
                        onReady()
                    }
                } else {
                    // Setka bez połączenia to Tor, który zgubił sieć i łączy się od nowa.
                    state = TorState.Connecting(report.percent.coerceAtMost(99), isStuck = time - movedAt > STUCK_MS)
                }
            }
            delay(if (state == TorState.Connected) CALM_MS else BUSY_MS)
        }
    }

    internal companion object {
        /** Nic tu nie słucha, a zwykła aplikacja nie może zająć portu poniżej 1024. */
        const val BLOCKED_PORT = 1
        const val START_MS = 60_000L

        /** Zajęty telewizor potrafi raz nie odpowiedzieć na czas. */
        const val LOST_MS = 20_000L
        const val STUCK_MS = 45_000L
        const val CALM_MS = 3_000L
        const val BUSY_MS = 500L
    }
}

/** Odpowiedzi Tora na pytania `net/listeners/socks`, `status/bootstrap-phase` i `status/circuit-established`. */
internal fun torReport(listeners: String?, phase: String?, circuit: String?) = TorReport(
    port = listeners?.let { Regex(""":(\d+)"?""").find(it)?.groupValues?.get(1)?.toIntOrNull() }?.takeIf { it > 0 },
    percent = phase?.let { Regex("""PROGRESS=(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }?.coerceIn(0, 100) ?: 0,
    hasCircuit = circuit == "1",
)
