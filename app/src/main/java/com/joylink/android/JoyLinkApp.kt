package com.joylink.android

import android.app.Application
import androidx.room.Room
import com.joylink.android.data.JoyLinkDatabase
import com.joylink.android.data.JoyLinkRepository
import com.joylink.android.data.RentalCart
import com.joylink.android.data.RentalOrdersRepository
import org.json.JSONObject

class JoyLinkApp : Application() {
    val database by lazy { Room.databaseBuilder(this, JoyLinkDatabase::class.java, "joylink.db").build() }
    val repository by lazy { JoyLinkRepository(this, database) }
    internal val coverAssets by lazy { assets.list("covers").orEmpty().toSet() }
    internal val squareCoverAssets by lazy { assets.list("square-covers").orEmpty().toSet() }
    internal val catalogueCoverUrls by lazy {
        val snapshot = assets.open("catalog-snapshot.json").bufferedReader().use { it.readText() }
        val games = JSONObject(snapshot).getJSONArray("games")
        buildMap {
            for (index in 0 until games.length()) {
                val game = games.getJSONObject(index)
                put(game.getString("id"), game.optString("coverUrl"))
            }
        }
    }
    internal val rentalCart by lazy { RentalCart(getSharedPreferences("rental-cart", MODE_PRIVATE)) }
    internal val rentalOrders by lazy {
        RentalOrdersRepository(getSharedPreferences("rental-checkout", MODE_PRIVATE), cart = rentalCart)
    }
}
