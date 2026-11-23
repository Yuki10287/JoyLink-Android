package com.joylink.android.ui

import android.widget.ImageView
import coil.load
import com.joylink.android.JoyLinkApp
import com.joylink.android.R
import com.joylink.android.data.CatalogApi
import com.joylink.android.data.Game
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun ImageView.showCover(game: Game, animate: Boolean = false) = showCover(game.id, game.coverUrl, animate)

internal fun ImageView.showCover(gameId: String?, coverUrl: String?, animate: Boolean = false) {
    val app = context.applicationContext as JoyLinkApp
    val asset = gameId?.let { "$it.jpg" }
    val source = if (asset != null && asset in app.coverAssets) {
        "file:///android_asset/covers/$asset"
    } else {
        coverUrl?.takeIf { it.isNotBlank() }?.let(CatalogApi::coverAddress)
    }
    load(source) {
        crossfade(animate)
        placeholder(R.drawable.ic_placeholder)
        fallback(R.drawable.ic_placeholder)
        error(R.drawable.ic_placeholder)
    }
}
fun formatTime(time: Long): String = if(time == 0L) "尚未更新" else SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(time))
