package com.joylink.android.ui

import android.widget.ImageView
import coil.load
import com.joylink.android.R
import com.joylink.android.data.CatalogApi
import com.joylink.android.data.Game
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun ImageView.showCover(game: Game) {
    val asset = "covers/${game.id}.jpg"
    val bundled = context.assets.list("covers")?.contains("${game.id}.jpg") == true
    load(if(bundled) "file:///android_asset/$asset" else CatalogApi.coverAddress(game.coverUrl)) {
        crossfade(true); placeholder(R.drawable.ic_placeholder); error(R.drawable.ic_placeholder)
    }
}
fun formatTime(time: Long): String = if(time == 0L) "尚未更新" else SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(time))
