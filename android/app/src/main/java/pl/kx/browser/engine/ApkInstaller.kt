package pl.kx.browser.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Instaluje nową wersję przeglądarki. Kopiuje plik prosto do systemu i sama odbiera wynik: instalator otwierany
 * jak zwykły plik odrzucał na jednym z telefonów dobry plik i nie mówił dlaczego.
 *
 * [ask] otwiera systemowe pytanie o zgodę. Po udanej instalacji system zamyka przeglądarkę, więc wraca tylko odmowa.
 */
class ApkInstaller(private val context: Context, private val ask: (Intent) -> Unit, private val onFailure: (String) -> Unit) {
    private val action = "${context.packageName}.INSTALACJA"

    init {
        val results = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onResult(intent)
        }
        ContextCompat.registerReceiver(context, results, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    suspend fun install(file: File) {
        try {
            withContext(Dispatchers.IO) { handOver(file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(installFailure(PackageInstaller.STATUS_FAILURE, e.message))
        }
    }

    private fun handOver(file: File) {
        val installer = context.packageManager.packageInstaller
        // Kopie po próbach, których ktoś nie potwierdził, zajmowałyby miejsce.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { output ->
                file.inputStream().use { it.copyTo(output, 256 * 1024) }
                session.fsync(output)
            }
            // System dopisuje wynik do tej intencji, więc musi móc ją zmienić.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val result = Intent(action).setPackage(context.packageName)
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).intentSender)
        }
    }

    private fun onResult(intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let(ask)
            else -> onFailure(installFailure(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)))
        }
    }
}

/** Co powiedzieć, gdy system nie zainstalował nowej wersji. Nieznany powód podaje jego słowami. */
fun installFailure(status: Int, reason: String?): String = when (status) {
    PackageInstaller.STATUS_FAILURE_ABORTED -> "Instalacja została przerwana."
    PackageInstaller.STATUS_FAILURE_STORAGE -> "Za mało wolnego miejsca, żeby zainstalować nową wersję."
    PackageInstaller.STATUS_FAILURE_BLOCKED -> "To urządzenie zablokowało instalację."
    else -> "Nie udało się zainstalować nowej wersji" + if (reason.isNullOrBlank()) "." else ": $reason"
}
