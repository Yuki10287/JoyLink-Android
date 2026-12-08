package com.joylink.android.ui

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import com.joylink.android.JoyLinkApp
import com.joylink.android.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class UiMessage(val text: String, val undo: WishlistEntry? = null)
internal data class CatalogViewport(val gameId: String, val topOffset: Int)

data class CatalogState(
    val cards: List<GameCard> = emptyList(),
    val refreshing: Boolean = false,
    val error: String? = null,
    val ready: Boolean = false,
)
data class DetailState(val game: Game?, val favorite: WishlistEntry?, val fromSnapshot: Boolean, val inCart: Boolean)

internal data class WishlistRow(val entry: WishlistEntry, val catalogGame: Game?, val inCart: Boolean) {
    val game get() = catalogGame ?: entry.game
    val canAdd get() = (catalogGame?.availableStock ?: 0) > 0
}

internal data class CartRow(val entry: CartEntry, val game: Game?) {
    val available get() = (game?.availableStock ?: 0) > 0
    val selected get() = available && entry.selected
}

internal data class CartState(val rows: List<CartRow> = emptyList(), val updating: Boolean = false) {
    val selection get() = rows.filter { it.selected }
}

class JoyLinkViewModel internal constructor(
    private val repository: JoyLinkRepository,
    private val saved: SavedStateHandle,
    private val rentalCart: RentalCart,
) : ViewModel() {
    val query = saved.getStateFlow("query", "")
    internal val filters = saved.getStateFlow("catalogFilters", CatalogFilters())
    internal val sort = saved.getStateFlow("catalogSort", CatalogSort.DEFAULT)
    private val initialized = MutableStateFlow(false)
    private val initError = MutableStateFlow<String?>(null)
    private val eventChannel = Channel<UiMessage>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()
    private val busy = mutableSetOf<String>()
    private val cartUpdates = MutableStateFlow(0)
    internal var catalogViewport: CatalogViewport?
        get() {
            val state = saved.get<Bundle>("catalogViewport") ?: return null
            val gameId = state.getString("gameId") ?: return null
            return CatalogViewport(gameId, state.getInt("topOffset"))
        }
        set(value) {
            saved["catalogViewport"] = value?.let { viewport ->
                Bundle().apply {
                    putString("gameId", viewport.gameId)
                    putInt("topOffset", viewport.topOffset)
                }
            }
        }

    internal var cartDaysDraft: String
        get() = saved.get<String>("cartDaysDraft") ?: RentalEstimate.allowedDays.first.toString()
        set(value) { saved["cartDaysDraft"] = value }
    internal fun rentalDaysDraft(gameId: String): String? = saved["rentDays:$gameId"]
    internal fun saveRentalDaysDraft(gameId: String, draft: String) { saved["rentDays:$gameId"] = draft }
    internal val cartEntries = rentalCart.entries
    internal val games = repository.games
    internal suspend fun noteEntry(id: String) = repository.database.wishlist().find(repository.scopeId, id)
    internal val cart = combine(repository.games, cartEntries, cartUpdates) { games, entries, updates ->
        val byId = games.associateBy { it.id }
        CartState(entries.map { CartRow(it, byId[it.gameId]) }, updating = updates > 0)
    }
    val wishlist = repository.wishlist.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    internal val wishlistRows = combine(wishlist, repository.games, cartEntries) { wishes, games, cart ->
        val byId = games.associateBy { it.id }
        val cartIds = cart.mapTo(hashSetOf()) { it.gameId }
        wishes.map { WishlistRow(it, byId[it.gameId], it.gameId in cartIds) }
    }.flowOn(Dispatchers.Default)
    private val filteredGames = combine(repository.games, query, filters, sort) { games, search, filters, sort ->
        val name = search.trim()
        sort.order(games.filter { it.name.contains(name, ignoreCase = true) && filters.includes(it) })
    }
    private val matching = combine(filteredGames, wishlist, cartEntries) { games, wishes, cart ->
        val favoriteIds = wishes.mapTo(hashSetOf()) { it.gameId }
        val cartIds = cart.mapTo(hashSetOf()) { it.gameId }
        games.map { GameCard(it, it.id in favoriteIds, it.id in cartIds) }
    }.flowOn(Dispatchers.Default)
    val catalog = combine(matching, repository.refreshing, repository.message, initialized) { cards, refreshing, error, ready ->
        CatalogState(cards, refreshing, error, ready)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CatalogState())
    val initializationError = initError.asStateFlow()

    init {
        viewModelScope.launch {
            try { repository.initialize(); initialized.value = true; repository.refresh() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { initError.value = "本地目录暂时无法读取，请重新打开应用" }
        }
    }
    fun setQuery(value: String) { saved["query"] = value }
    internal fun setFilters(value: CatalogFilters) { saved["catalogFilters"] = value }
    internal fun setSort(value: CatalogSort) { saved["catalogSort"] = value }
    fun resetSearch() {
        setQuery("")
        setFilters(CatalogFilters())
    }
    fun refresh() { viewModelScope.launch { repository.refresh() } }
    fun detail(id: String): Flow<DetailState> = combine(repository.database.games().observeGame(id), wishlist, cartEntries) { cached, entries, cart ->
        val wish = entries.firstOrNull { it.gameId == id }
        DetailState(cached ?: wish?.game, wish, cached == null && wish != null, cart.any { it.gameId == id })
    }

    internal fun addToCart(game: Game) = editCart { rentalCart.add(game) }
    internal fun selectCartEntry(key: String, selected: Boolean) = editCart { rentalCart.select(key, selected) }
    internal fun removeCartEntry(key: String) = editCart { rentalCart.remove(listOf(key)) }
    internal fun isCurrentCart(state: CartState): Boolean =
        !state.updating && cartUpdates.value == 0 && cartEntries.value == state.rows.map { it.entry }

    private fun editCart(change: suspend () -> Unit) {
        cartUpdates.value++
        viewModelScope.launch {
            try {
                change()
            } catch (_: java.io.IOException) {
                eventChannel.send(UiMessage("购物车更新失败，请重试"))
            } finally {
                cartUpdates.value--
            }
        }
    }

    private fun action(id: String, block: suspend () -> Unit) {
        if (!busy.add(id)) return
        viewModelScope.launch {
            try { block() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { eventChannel.send(UiMessage("保存未完成，请重试")) }
            finally { busy.remove(id) }
        }
    }
    fun add(game: Game) = action(game.id) {
        repository.add(game)
    }
    fun remove(id: String) = action(id) {
        repository.remove(id)?.let { eventChannel.send(UiMessage("已移出心愿单", it)) }
    }
    fun restore(entry: WishlistEntry) = action(entry.gameId) {
        repository.restore(entry)
    }
    suspend fun saveNote(id: String, note: String): Result<Unit> = try {
        repository.saveNote(id, note)
        Result.success(Unit)
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
    } catch (e: Exception) { Result.failure(e) }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as JoyLinkApp
                JoyLinkViewModel(app.repository, createSavedStateHandle(), app.rentalCart)
            }
        }
    }
}
