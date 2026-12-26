package pl.kx.browser.engine

import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import pl.kx.browser.BuildConfig
import pl.kx.browser.data.Versions

data class Update(val version: String, val downloadUrl: String)

/** Sprawdza na GitHubie, czy wyszła nowsza wersja. Wysyła tylko zwykłe zapytanie, bez danych o użytkowniku. */
class UpdateChecker(private val http: GeckoWebExecutor) {
    suspend fun check(): Update? {
        val repo = BuildConfig.UPDATE_REPO
        if (repo.isEmpty()) return null
        return runCatching {
            val request = WebRequest.Builder("https://api.github.com/repos/$repo/releases/latest").build()
            val response = http.fetch(request, GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).await()
            if (response?.statusCode != 200) return null
            val text = withContext(Dispatchers.IO) { response.body?.use { it.readBytes().decodeToString() } }
            parse(JSONObject(text ?: return null), BuildConfig.VERSION_NAME)
        }.getOrNull()
    }

    private fun parse(release: JSONObject, current: String): Update? {
        val tag = release.getString("tag_name")
        if (!Versions.isNewer(tag, current)) return null
        val assets = release.getJSONArray("assets")
        val apk = (0 until assets.length()).map(assets::getJSONObject)
            .firstOrNull { it.getString("name") == Versions.apkName(Process.is64Bit()) } ?: return null
        return Update(tag.removePrefix("v"), apk.getString("browser_download_url"))
    }
}
