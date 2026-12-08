package com.joylink.android.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

internal data class CartEntry(val key: String, val gameId: String, val name: String, val selected: Boolean)

internal class RentalCart(private val preferences: SharedPreferences) {
    private val updates = Mutex()
    private val cartEntries = MutableStateFlow(readEntries())
    val entries = cartEntries.asStateFlow()

    suspend fun add(game: Game) = update { current ->
        if (current.any { it.gameId == game.id }) current
        else current + CartEntry(UUID.randomUUID().toString(), game.id, game.name, selected = true)
    }

    suspend fun select(key: String, selected: Boolean) = update { current ->
        current.map { if (it.key == key) it.copy(selected = selected) else it }
    }

    suspend fun remove(keys: Collection<String>) = update { current ->
        val removedKeys = keys.toSet()
        current.filterNot { it.key in removedKeys }
    }

    private suspend fun update(transform: (List<CartEntry>) -> List<CartEntry>) = updates.withLock {
        withContext(Dispatchers.IO) {
            val current = cartEntries.value
            val next = transform(current)
            if (next == current) return@withContext
            val json = JSONArray()
            for (entry in next) {
                json.put(JSONObject()
                    .put("key", entry.key)
                    .put("gameId", entry.gameId)
                    .put("name", entry.name)
                    .put("selected", entry.selected))
            }
            if (!preferences.edit().putString(ENTRIES, json.toString()).commit()) {
                throw IOException("Could not save rental cart")
            }
            cartEntries.value = next
        }
    }

    private fun readEntries(): List<CartEntry> {
        val json = JSONArray(preferences.getString(ENTRIES, "[]"))
        return List(json.length()) { index ->
            val item = json.getJSONObject(index)
            CartEntry(item.getString("key"), item.getString("gameId"), item.getString("name"), item.getBoolean("selected"))
        }
    }

    private companion object {
        const val ENTRIES = "entries"
    }
}
