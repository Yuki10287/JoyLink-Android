package com.joylink.android.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY catalogOrder") fun observeGames(): Flow<List<Game>>
    @Query("SELECT * FROM games WHERE id = :id") fun observeGame(id: String): Flow<Game?>
    @Query("SELECT COUNT(*) FROM games") suspend fun count(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGames(games: List<Game>)
    @Query("DELETE FROM games") suspend fun clear()
    @Query("SELECT * FROM catalog_metadata WHERE `key` = 'catalog'") fun observeMetadata(): Flow<CatalogMetadata?>
    @Query("SELECT * FROM catalog_metadata WHERE `key` = 'catalog'") suspend fun metadata(): CatalogMetadata?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveMetadata(metadata: CatalogMetadata)
}

@Dao
interface WishlistDao {
    @Query("SELECT * FROM wishlist WHERE scopeId = :scope ORDER BY createdAt DESC, gameId")
    fun observeEntries(scope: String): Flow<List<WishlistEntry>>
    @Query("SELECT * FROM wishlist WHERE scopeId = :scope AND gameId = :id")
    suspend fun find(scope: String, id: String): WishlistEntry?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(entry: WishlistEntry): Long
    @Query("UPDATE wishlist SET note = :note, updatedAt = :time WHERE scopeId = :scope AND gameId = :id")
    suspend fun updateNote(scope: String, id: String, note: String, time: Long): Int
    @Query("DELETE FROM wishlist WHERE scopeId = :scope AND gameId = :id")
    suspend fun delete(scope: String, id: String): Int
}

@Database(entities = [Game::class, WishlistEntry::class, CatalogMetadata::class], version = 1, exportSchema = true)
abstract class JoyLinkDatabase : RoomDatabase() {
    abstract fun games(): GameDao
    abstract fun wishlist(): WishlistDao
}
