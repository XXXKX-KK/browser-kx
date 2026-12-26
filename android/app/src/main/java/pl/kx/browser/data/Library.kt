package pl.kx.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Bookmark(val id: Long, val url: String, val title: String)

data class HistoryEntry(val id: Long, val url: String, val title: String, val visitedAt: Long)

/** Ulubione i historia w lokalnej bazie. Nic stąd nie wychodzi poza urządzenie. */
class Library(context: Context, private val scope: CoroutineScope) {
    private val db = Database(context)
    private val io = Dispatchers.IO.limitedParallelism(1)

    /** Ulubione w kolejności kafelków na ekranie startowym. */
    val bookmarks = mutableStateListOf<Bookmark>()

    suspend fun load() {
        val loaded = withContext(io) {
            db.readableDatabase.query("bookmarks", null, null, null, null, null, "position").toList {
                Bookmark(long("id"), string("url"), string("title"))
            }
        }
        bookmarks.clear()
        bookmarks.addAll(loaded)
    }

    fun isBookmarked(url: String) = bookmarks.any { it.url == url }

    fun addBookmark(url: String, title: String) {
        if (isBookmarked(url)) return
        val id = (bookmarks.maxOfOrNull { it.id } ?: 0) + 1
        bookmarks.add(Bookmark(id, url, title.ifBlank { UrlInput.displayHost(url) }))
        saveBookmarks()
    }

    fun removeBookmark(url: String) {
        if (bookmarks.removeAll { it.url == url }) saveBookmarks()
    }

    fun renameBookmark(bookmark: Bookmark, title: String) {
        val index = bookmarks.indexOfFirst { it.id == bookmark.id }
        if (index < 0 || title.isBlank()) return
        bookmarks[index] = bookmarks[index].copy(title = title.trim())
        saveBookmarks()
    }

    fun moveBookmark(bookmark: Bookmark, by: Int) {
        val from = bookmarks.indexOfFirst { it.id == bookmark.id }
        val to = from + by
        if (from < 0 || to !in bookmarks.indices) return
        bookmarks.add(to, bookmarks.removeAt(from))
        saveBookmarks()
    }

    private fun saveBookmarks() {
        val snapshot = bookmarks.toList()
        scope.launch(io) {
            db.writableDatabase.inTransaction {
                delete("bookmarks", null, null)
                snapshot.forEachIndexed { position, item ->
                    insert("bookmarks", null, ContentValues().apply {
                        put("id", item.id)
                        put("url", item.url)
                        put("title", item.title)
                        put("position", position)
                    })
                }
            }
        }
    }

    fun recordVisit(url: String) {
        val now = System.currentTimeMillis()
        scope.launch(io) {
            db.writableDatabase.inTransaction {
                // Ta sama strona występuje w historii raz, z datą ostatniej wizyty.
                execSQL(
                    "INSERT OR REPLACE INTO history (url, title, visited_at) " +
                        "VALUES (?, COALESCE((SELECT title FROM history WHERE url = ?), ''), ?)",
                    arrayOf<Any>(url, url, now),
                )
                delete("history", "visited_at < ?", arrayOf((now - HISTORY_LIFETIME_MS).toString()))
            }
        }
    }

    fun updateVisitTitle(url: String, title: String) {
        scope.launch(io) {
            val values = ContentValues().apply { put("title", title) }
            db.writableDatabase.update("history", values, "url = ?", arrayOf(url))
        }
    }

    suspend fun history(query: String = "", limit: Int = 300): List<HistoryEntry> = withContext(io) {
        val like = "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        db.readableDatabase.rawQuery(
            "SELECT * FROM history WHERE url LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\' " +
                "ORDER BY visited_at DESC LIMIT ?",
            arrayOf(like, like, limit.toString()),
        ).toList { HistoryEntry(long("id"), string("url"), string("title"), long("visited_at")) }
    }

    suspend fun visited(urls: Array<out String>): BooleanArray = withContext(io) {
        val db = db.readableDatabase
        BooleanArray(urls.size) { i ->
            db.rawQuery("SELECT 1 FROM history WHERE url = ? LIMIT 1", arrayOf(urls[i])).use { it.moveToFirst() }
        }
    }

    suspend fun removeVisit(id: Long) = withContext(io) {
        db.writableDatabase.delete("history", "id = ?", arrayOf(id.toString()))
        Unit
    }

    suspend fun clearHistory() = withContext(io) {
        db.writableDatabase.delete("history", null, null)
        Unit
    }

    private class Database(context: Context) : SQLiteOpenHelper(context, "library.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE bookmarks (id INTEGER PRIMARY KEY, url TEXT NOT NULL UNIQUE, " +
                    "title TEXT NOT NULL, position INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, " +
                    "title TEXT NOT NULL, visited_at INTEGER NOT NULL)",
            )
            db.execSQL("CREATE INDEX history_visited_at ON history (visited_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val HISTORY_LIFETIME_MS = 90L * 24 * 60 * 60 * 1000
    }
}

private inline fun SQLiteDatabase.inTransaction(block: SQLiteDatabase.() -> Unit) {
    beginTransaction()
    try {
        block()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}

private inline fun <T> Cursor.toList(row: Cursor.() -> T): List<T> = use {
    buildList { while (moveToNext()) add(row()) }
}

private fun Cursor.long(column: String) = getLong(getColumnIndexOrThrow(column))

private fun Cursor.string(column: String) = getString(getColumnIndexOrThrow(column))
