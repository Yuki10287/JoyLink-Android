package com.joylink.android.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.widget.ImageView
import android.widget.EditText
import coil.load
import coil.request.SuccessResult
import coil.result
import coil.size.Scale
import coil.size.Size
import coil.transform.Transformation
import com.joylink.android.JoyLinkApp
import com.joylink.android.R
import com.joylink.android.data.CatalogApi
import com.joylink.android.data.Game
import com.joylink.android.data.OrderGame
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val ORDER_CARTRIDGE_ARTWORK_DP = 108

internal fun EditText.showDraft(value: String) {
    if (text.toString() != value) {
        setText(value)
        setSelection(length())
    }
}
private const val SQUARE_COVER_ASSET = "file:///android_asset/square-covers/"

private val orderSquareCrop = object : Transformation {
    override val cacheKey = "com.joylink.android.order-square-crop"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val side = minOf(input.width, input.height)
        if (input.width == side && input.height == side) return input
        return Bitmap.createBitmap(input, (input.width - side) / 2, (input.height - side) / 2, side, side)
    }
}

fun ImageView.showCover(game: Game, animate: Boolean = false, onReady: (() -> Unit)? = null) =
    showGameCover(game.id, game.coverUrl, animate = animate, onReady = onReady)

internal fun ImageView.showSquareCover(game: Game) = showSquareCover(game.id, game.coverUrl)

internal fun ImageView.showSquareCover(gameId: String?, coverUrl: String?) =
    showGameCover(gameId, coverUrl, preferSquare = true)

internal fun ImageView.showOrderCartridgeCover(game: OrderGame, preview: ImageView? = null) =
    loadCover(
        source = context.orderCartridgeCoverSource(game),
        orderArtworkSize = (ORDER_CARTRIDGE_ARTWORK_DP * resources.displayMetrics.density).roundToInt(),
        previousResult = preview?.result as? SuccessResult,
    )

internal fun Context.orderCartridgeCoverSource(game: OrderGame): String? {
    val app = applicationContext as JoyLinkApp
    return app.bundledSquareCover(game.id?.let(app.catalogueCoverUrls::get))
        ?: app.bundledSquareCover(game.coverUrl)
        ?: app.bannerCover(game.id, game.coverUrl)
}

internal fun Drawable.copyForView(resources: Resources): Drawable? =
    constantState?.newDrawable(resources)?.mutate()

private fun ImageView.showGameCover(
    gameId: String?,
    coverUrl: String?,
    preferSquare: Boolean = false,
    animate: Boolean = false,
    onReady: (() -> Unit)? = null,
) {
    val app = context.applicationContext as JoyLinkApp
    val bannerUrl = coverUrl?.takeUnless { it.isBlank() }
    val squareSource = if (preferSquare) {
        app.bundledSquareCover(bannerUrl ?: gameId?.let(app.catalogueCoverUrls::get))
    } else null
    loadCover(squareSource ?: app.bannerCover(gameId, bannerUrl), animate, onReady)
}

private fun JoyLinkApp.bundledSquareCover(url: String?): String? =
    url?.substringBefore('?')?.substringBefore('#')?.substringAfterLast('/')
        ?.takeIf { it in squareCoverAssets }
        ?.let { SQUARE_COVER_ASSET + it }

private fun JoyLinkApp.bannerCover(gameId: String?, url: String?): String? =
    gameId?.let { "$it.jpg" }?.takeIf { it in coverAssets }
        ?.let { "file:///android_asset/covers/$it" }
        ?: url?.takeUnless { it.isBlank() }?.let(CatalogApi::coverAddress)

private fun ImageView.loadCover(
    source: String?,
    animate: Boolean = false,
    onReady: (() -> Unit)? = null,
    orderArtworkSize: Int? = null,
    previousResult: SuccessResult? = null,
) {
    val previousArtwork = previousResult
        ?.takeIf { it.request.data == source }
        ?.drawable?.copyForView(resources)
    load(source) {
        // Fragment transitions can draw cover images into a software snapshot.
        allowHardware(false)
        crossfade(animate)
        if (orderArtworkSize != null) {
            size(orderArtworkSize)
            if (source != null && !source.startsWith(SQUARE_COVER_ASSET)) {
                scale(Scale.FILL)
                transformations(orderSquareCrop)
            }
        }
        if (previousArtwork == null) {
            placeholder(R.drawable.ic_placeholder)
            error(R.drawable.ic_placeholder)
        } else {
            placeholder(previousArtwork)
            error(previousArtwork)
        }
        fallback(R.drawable.ic_placeholder)
        if (onReady != null) listener(onSuccess = { _, _ -> onReady() }, onError = { _, _ -> onReady() })
    }
}
internal fun coverTransitionName(gameId: String): String = "game-cover-$gameId"
fun formatTime(time: Long): String = if(time == 0L) "尚未更新" else SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(time))
