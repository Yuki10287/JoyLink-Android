package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import com.joylink.android.JoyLinkApp
import com.joylink.android.data.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class UiMessage(val text: String, val undo: WishlistEntry? = null)
data class CatalogState(val cards: List<GameCard> = emptyList(), val total: Int = 0, val refreshing: Boolean = false,
    val updatedAt: Long = 0, val error: String? = null, val ready: Boolean = false)
data class DetailState(val game: Game?, val favorite: WishlistEntry?, val fromSnapshot: Boolean)

class JoyLinkViewModel(val repository: JoyLinkRepository, private val saved: SavedStateHandle) : ViewModel() {
    val query = saved.getStateFlow("query", "")
    val category = saved.getStateFlow("category", "全部")
    private val initialized = MutableStateFlow(false)
    private val initError = MutableStateFlow<String?>(null)
    private val eventChannel = Channel<UiMessage>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()
    private val busy = mutableSetOf<String>()
    val wishlist = repository.wishlist.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val matching = combine(repository.games, wishlist, query, category) { games, wishes, q, c ->
        val ids = wishes.mapTo(hashSetOf()) { it.gameId }
        games.filter { matches(it, q, c) }.map { GameCard(it, it.id in ids) } to games.size
    }
    val catalog = combine(matching, repository.refreshing, repository.metadata, repository.message, initialized) { result, refreshing, meta, error, ready ->
        CatalogState(result.first, result.second, refreshing, meta?.updatedAt ?: 0, error, ready)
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
    fun setCategory(value: String) { saved["category"] = value }
    fun resetSearch() { setQuery(""); setCategory("全部") }
    fun refresh() { viewModelScope.launch { repository.refresh() } }
    fun detail(id: String): Flow<DetailState> = combine(repository.database.games().observeGame(id), wishlist) { cached, entries ->
        val wish = entries.firstOrNull { it.gameId == id }
        DetailState(cached ?: wish?.game, wish, cached == null && wish != null)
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
            initializer { JoyLinkViewModel((this[APPLICATION_KEY] as JoyLinkApp).repository, createSavedStateHandle()) }
        }
        fun matches(game: Game, query: String, category: String): Boolean = game.name.contains(query.trim(), ignoreCase = true) && when (category) {
            "冒险" -> game.categoryName.contains("冒险") || game.categoryName.contains("角色")
            "聚会" -> game.categoryName.contains("派对") || game.categoryName.contains("竞速") || game.categoryName.contains("运动")
            "休闲" -> game.categoryName.contains("休闲") || game.categoryName.contains("模拟") || game.categoryName.contains("益智")
            else -> true
        }
    }
}
