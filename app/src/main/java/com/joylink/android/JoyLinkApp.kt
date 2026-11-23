package com.joylink.android

import android.app.Application
import androidx.room.Room
import com.joylink.android.data.JoyLinkDatabase
import com.joylink.android.data.JoyLinkRepository
import com.joylink.android.data.RentalOrdersRepository

class JoyLinkApp : Application() {
    val database by lazy { Room.databaseBuilder(this, JoyLinkDatabase::class.java, "joylink.db").build() }
    val repository by lazy { JoyLinkRepository(this, database) }
    internal val coverAssets by lazy { assets.list("covers").orEmpty().toSet() }
    internal val rentalOrders by lazy {
        RentalOrdersRepository(getSharedPreferences("rental-checkout", MODE_PRIVATE))
    }
}
