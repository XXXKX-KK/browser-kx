package pl.kx.browser.data

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.core.content.getSystemService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ile pamięci ma urządzenie i dlaczego przeglądarka ostatnio sama się zamknęła. Nic nie wychodzi na zewnątrz. */
class DeviceReport(private val context: Context) {
    private val manager = context.getSystemService<ActivityManager>()
    private val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }.totalMem

    /** Telewizory z 2 GB: każda strona w pamięci przybliża chwilę, w której system zamknie przeglądarkę. */
    val isLowMemory = memory in 1..<LOW_MEMORY_BYTES

    fun describe(): String {
        val size = String.format(PL, "%.1f", memory / GIGABYTE)
        val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, $size GB pamięci"
        return listOfNotNull(device, lastSuddenExit()).joinToString("\n")
    }

    /** Pomija zamknięcia w tle, bo są zwyczajne i nikt ich nie widzi. */
    private fun lastSuddenExit(): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val exit = manager?.getHistoricalProcessExitReasons(null, 0, 0).orEmpty()
            .firstOrNull { it.processName == context.packageName && it.importance <= IMPORTANCE_VISIBLE && exitCause(it.reason) != null }
            ?: return null
        return "Nagłe zamknięcie ${SimpleDateFormat("d.MM, HH:mm", PL).format(Date(exit.timestamp))}: ${exitCause(exit.reason)}"
    }

    companion object {
        private const val LOW_MEMORY_BYTES = 2_600_000_000
        private const val GIGABYTE = 1024.0 * 1024 * 1024
        private val PL = Locale.forLanguageTag("pl-PL")

        /** Null, gdy aplikację zamknął człowiek albo aktualizacja. */
        fun exitCause(reason: Int): String? = when (reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "zabrakło pamięci"
            // Część telewizorów nie podaje powodu, tylko sam sygnał od systemu.
            ApplicationExitInfo.REASON_SIGNALED -> "zamknął ją system, zwykle z braku pamięci"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "za bardzo obciążała urządzenie"
            ApplicationExitInfo.REASON_CRASH -> "błąd aplikacji"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "błąd silnika stron"
            ApplicationExitInfo.REASON_ANR -> "przestała odpowiadać"
            else -> null
        }
    }
}
