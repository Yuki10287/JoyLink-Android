package com.joylink.android.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class Game(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val categoryName: String,
    val coverUrl: String,
    val minPlayers: Int,
    val maxPlayers: Int,
    val languages: String,
    val dailyRent: String,
    val deposit: String,
    val availableStock: Int,
    val catalogOrder: Int,
    val savedAt: Long
) {
    val playersLabel: String get() = if (minPlayers == maxPlayers) "$minPlayers 人" else "$minPlayers–$maxPlayers 人"
    val languageLabel: String get() = if ("zh-CN" in languages.split(',')) "简体中文" else "其他语言"
}

// Independent snapshot: clearing/replacing the catalogue never deletes a personal wishlist.
@Entity(tableName = "wishlist", primaryKeys = ["scopeId", "gameId"])
data class WishlistEntry(
    val scopeId: String,
    val gameId: String,
    @Embedded(prefix = "saved_") val game: Game,
    val note: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "catalog_metadata")
data class CatalogMetadata(@PrimaryKey val key: String = "catalog", val updatedAt: Long)

data class GameCard(val game: Game, val favorite: Boolean, val inCart: Boolean)
