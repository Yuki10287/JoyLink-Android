package com.joylink.android

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.joylink.android.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DatabaseContractTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val filename = "contract-${UUID.randomUUID()}.db"
    private lateinit var db: JoyLinkDatabase
    private val game = Game("test-game", "测试卡带", "保留的离线资料", "动作冒险", "", 1, 2, "zh-CN", "1.20", "200.00", 3, 0, 1000)
    private fun entry(scope: String = "local") = WishlistEntry(scope, game.id, game, "原始备注", 1000, 1000)
    private fun open() = Room.databaseBuilder(context, JoyLinkDatabase::class.java, filename).build()
    @Before fun prepare() { db = open() }
    @After fun finish() { db.close(); context.deleteDatabase(filename) }

    @Test fun diskReopenPreservesNoteAndRemoval() = runBlocking {
        db.wishlist().insert(entry())
        assertEquals(1, db.wishlist().updateNote("local", game.id, "改过的备注\n第二行", 2000))
        db.close(); db = open()
        assertEquals("改过的备注\n第二行", db.wishlist().find("local", game.id)?.note)
        assertEquals(1, db.wishlist().delete("local", game.id))
        db.close(); db = open()
        assertNull(db.wishlist().find("local", game.id))
    }
    @Test fun duplicateFavoriteNeverOverwritesNote() = runBlocking {
        db.wishlist().insert(entry())
        assertEquals(-1L, db.wishlist().insert(entry().copy(note = "", createdAt = 3000)))
        assertEquals("原始备注", db.wishlist().find("local", game.id)?.note)
        assertEquals(1, db.wishlist().observeEntries("local").first().size)
    }
    @Test fun scopesRemainIsolated() = runBlocking {
        db.wishlist().insert(entry("alice")); db.wishlist().insert(entry("bob").copy(note = "另一位的备注"))
        db.wishlist().delete("alice", game.id)
        assertNull(db.wishlist().find("alice", game.id))
        assertEquals("另一位的备注", db.wishlist().find("bob", game.id)?.note)
        assertEquals(0, db.wishlist().updateNote("stranger", game.id, "不能修改", 4000))
    }
    @Test fun catalogueReplacementKeepsWishlistSnapshot() = runBlocking {
        db.games().insertGames(listOf(game)); db.wishlist().insert(entry())
        db.games().clear()
        assertEquals(0, db.games().count())
        val saved = db.wishlist().find("local", game.id)!!
        assertEquals(game.name, saved.game.name); assertEquals(game.description, saved.game.description)
        assertEquals("原始备注", saved.note)
    }
    @Test fun failedRefreshRollsBackCatalogue() = runBlocking {
        db.games().insertGames(listOf(game))
        try { db.withTransaction { db.games().clear(); error("模拟刷新失败") } } catch (_: IllegalStateException) { }
        assertEquals(1, db.games().count()); assertEquals(game, db.games().observeGame(game.id).first())
    }
    @Test fun repositoryRemovalUndoRestoresFullRecord() = runBlocking {
        val repo = JoyLinkRepository(context, db)
        assertTrue(repo.add(game)); repo.saveNote(game.id, "撤销后应恢复")
        val removed = repo.remove(game.id)!!
        assertNull(db.wishlist().find(repo.scopeId, game.id))
        repo.restore(removed)
        assertEquals(removed, db.wishlist().find(repo.scopeId, game.id))
        repo.saveNote(game.id, "新备注")
        repo.restore(removed)
        assertEquals("新备注", db.wishlist().find(repo.scopeId, game.id)?.note)
    }
    @Test fun initializedEmptyCatalogueDoesNotResurrectBundledGames() = runBlocking {
        db.games().saveMetadata(CatalogMetadata(updatedAt = 3000))
        JoyLinkRepository(context, db).initialize()
        assertEquals(0, db.games().count())
        assertEquals(3000L, db.games().metadata()?.updatedAt)
    }
}
