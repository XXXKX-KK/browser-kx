package pl.kx.browser.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedTab(val url: String, val title: String, val state: String?)

data class SavedTabs(val tabs: List<SavedTab>, val selected: Int)

/** Otwarte karty zapisane między uruchomieniami. Karty prywatne nigdy tu nie trafiają. */
class TabStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tabs.json"))

    @Synchronized
    fun save(saved: SavedTabs) {
        val json = JSONObject()
            .put("selected", saved.selected)
            .put("tabs", JSONArray(saved.tabs.map { tab ->
                JSONObject().put("url", tab.url).put("title", tab.title).put("state", tab.state ?: JSONObject.NULL)
            }))
        val stream = file.startWrite()
        try {
            stream.write(json.toString().toByteArray())
            file.finishWrite(stream)
        } catch (e: java.io.IOException) {
            file.failWrite(stream)
        }
    }

    @Synchronized
    fun load(): SavedTabs? = runCatching {
        val json = JSONObject(file.readFully().decodeToString())
        val tabs = json.getJSONArray("tabs")
        SavedTabs(
            (0 until tabs.length()).map(tabs::getJSONObject).map {
                SavedTab(it.getString("url"), it.getString("title"), if (it.isNull("state")) null else it.getString("state"))
            },
            json.getInt("selected"),
        )
    }.getOrNull()

    @Synchronized
    fun clear() = file.delete()
}
