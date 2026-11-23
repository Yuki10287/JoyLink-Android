package com.joylink.android.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

class JoyLinkRepository(private val context: Context, val database: JoyLinkDatabase, private val api: CatalogApi = CatalogApi()) {
    // This milestone uses a device-local profile. Real account binding is a later milestone.
    val scopeId = "device-local"
    val games = database.games().observeGames()
    val wishlist = database.wishlist().observeEntries(scopeId)
    val metadata = database.games().observeMetadata()
    private val refreshMutex = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        database.withTransaction {
            if (database.games().metadata() == null) {
                val root = JSONObject(context.assets.open("catalog-snapshot.json").bufferedReader().use { it.readText() })
                val time = root.getLong("capturedAt")
                val items = root.getJSONArray("games")
                database.games().insertGames((0 until items.length()).map { CatalogApi.decodeGame(items.getJSONObject(it), it, time) })
                database.games().saveMetadata(CatalogMetadata(updatedAt = time))
            }
        }
    }

    suspend fun refresh() {
        if (!refreshMutex.tryLock()) return
        _refreshing.value = true
        try {
            val time = System.currentTimeMillis()
            val fresh = withContext(Dispatchers.IO) { api.fetchAll(time) }
            database.withTransaction {
                database.games().clear()
                database.games().insertGames(fresh)
                database.games().saveMetadata(CatalogMetadata(updatedAt = time))
            }
            android.util.Log.i("JoyLinkCatalogue", "Refreshed ${fresh.size} games")
            _message.value = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("JoyLinkCatalogue", "Keeping saved catalogue after refresh failure", error)
            _message.value = "暂时无法更新，正在显示已保存的目录"
        } finally { _refreshing.value = false; refreshMutex.unlock() }
    }

    suspend fun add(game: Game): Boolean {
        val now = System.currentTimeMillis()
        return database.wishlist().insert(WishlistEntry(scopeId, game.id, game, createdAt = now, updatedAt = now)) != -1L
    }
    suspend fun saveNote(id: String, note: String) {
        require(note.length <= 200)
        check(database.wishlist().updateNote(scopeId, id, note.trim(), System.currentTimeMillis()) == 1) { "收藏已被移除，请重新收藏后编辑" }
    }
    suspend fun remove(id: String): WishlistEntry? = database.withTransaction {
        val entry = database.wishlist().find(scopeId, id)
        if (entry != null) database.wishlist().delete(scopeId, id)
        entry
    }
    suspend fun restore(entry: WishlistEntry) { database.wishlist().insert(entry) }
}
