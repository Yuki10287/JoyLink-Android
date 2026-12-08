package com.joylink.android.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.ImageView
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.min
import kotlin.math.roundToInt

internal class OrderCartridgeMotion(private val row: ViewGroup) {
    private var pending: OneShotPreDrawListener? = null
    private var animator: ValueAnimator? = null

    fun play(
        departing: List<ImageView>,
        arriving: () -> List<ImageView>,
        appearing: () -> List<View>,
        render: () -> Unit,
    ) {
        cancel()
        val list = row.parent as? RecyclerView
        val origins = if (list != null && ValueAnimator.areAnimatorsEnabled()) {
            departing.take(3).map(::capture)
        } else emptyList()
        render()
        if (list == null || origins.all { it == null }) return

        pending = row.doOnPreDraw {
            pending = null
            if (row.parent !== list) return@doOnPreDraw
            val destinations = arriving()
            val travels = origins.zip(destinations).mapNotNull { (origin, cover) ->
                if (origin == null || !cover.isLaidOutCover()) null
                else Travel(origin, frameOf(cover, origin.artwork), cover)
            }
            if (travels.isEmpty()) return@doOnPreDraw

            val paired = travels.map { it.destination }
            val fading = destinations.filter { it.isShown && it !in paired } + appearing()
            val overlay = MovingCovers(row, travels)
            overlay.setBounds(0, 0, list.width, list.height)
            list.overlay.add(overlay)
            (paired + fading).forEach { it.alpha = 0f }

            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 400L
                interpolator = PathInterpolator(.22f, .7f, .2f, 1f)
                addUpdateListener { animation ->
                    val progress = animation.animatedValue as Float
                    overlay.progress = progress
                    overlay.invalidateSelf()
                    fading.forEach { it.alpha = progress }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        list.overlay.remove(overlay)
                        (paired + fading).forEach { it.alpha = 1f }
                        if (animator === animation) animator = null
                    }
                })
            }
            animator?.start()
        }
    }

    fun cancel() {
        pending?.removeListener()
        pending = null
        animator?.cancel()
        animator = null
    }

    private fun capture(cover: ImageView): Snapshot? {
        if (!cover.isLaidOutCover()) return null
        val artwork = cover.drawable?.copyForView(cover.resources) ?: return null
        if (artwork.intrinsicWidth <= 0 || artwork.intrinsicHeight <= 0) return null
        artwork.setBounds(0, 0, artwork.intrinsicWidth, artwork.intrinsicHeight)
        artwork.setFilterBitmap(true)
        return Snapshot(artwork, cover.background?.copyForView(cover.resources), frameOf(cover, artwork))
    }

    private fun View.isLaidOutCover() = isShown && width > 0 && height > 0

    private fun frameOf(cover: ImageView, artwork: Drawable): Frame {
        val bounds = Rect(0, 0, cover.width, cover.height)
        row.offsetDescendantRectToMyCoords(cover, bounds)
        // Fit the same artwork inside the padding at both ends of the motion.
        val width = (cover.width - cover.paddingLeft - cover.paddingRight).coerceAtLeast(0).toFloat()
        val height = (cover.height - cover.paddingTop - cover.paddingBottom).coerceAtLeast(0).toFloat()
        val scale = min(width / artwork.intrinsicWidth, height / artwork.intrinsicHeight)
        val fittedWidth = artwork.intrinsicWidth * scale
        val fittedHeight = artwork.intrinsicHeight * scale
        val left = cover.paddingLeft + (width - fittedWidth) / 2f
        val top = cover.paddingTop + (height - fittedHeight) / 2f
        val fittedArtwork = RectF(left, top, left + fittedWidth, top + fittedHeight)
        return Frame(RectF(bounds), fittedArtwork, cover.rotation)
    }

    private data class Frame(val bounds: RectF, val artwork: RectF, val rotation: Float)
    private data class Snapshot(val artwork: Drawable, val shell: Drawable?, val frame: Frame)
    private data class Travel(val from: Snapshot, val to: Frame, val destination: ImageView)

    private class MovingCovers(private val row: View, private val travels: List<Travel>) : Drawable() {
        private val shellBounds = RectF()
        private val artworkBounds = RectF()
        var progress = 0f

        override fun draw(canvas: Canvas) {
            // Draw back to front, matching the collapsed stack.
            for (travel in travels.asReversed()) {
                val start = travel.from.frame
                val end = travel.to
                interpolate(start.bounds, end.bounds, shellBounds)
                interpolate(start.artwork, end.artwork, artworkBounds)
                val rotation = between(start.rotation, end.rotation)
                val saved = canvas.save()
                canvas.translate(shellBounds.left + row.x, shellBounds.top + row.y)
                canvas.rotate(rotation, shellBounds.width() / 2f, shellBounds.height() / 2f)
                travel.from.shell?.let { shell ->
                    shell.setBounds(0, 0, shellBounds.width().roundToInt(), shellBounds.height().roundToInt())
                    shell.draw(canvas)
                }
                val artwork = travel.from.artwork
                canvas.translate(artworkBounds.left, artworkBounds.top)
                canvas.scale(
                    artworkBounds.width() / artwork.bounds.width(),
                    artworkBounds.height() / artwork.bounds.height(),
                )
                artwork.draw(canvas)
                canvas.restoreToCount(saved)
            }
        }

        private fun interpolate(start: RectF, end: RectF, result: RectF) {
            result.set(
                between(start.left, end.left),
                between(start.top, end.top),
                between(start.right, end.right),
                between(start.bottom, end.bottom),
            )
        }

        private fun between(start: Float, end: Float) = start + (end - start) * progress

        override fun setAlpha(alpha: Int) {
            travels.forEach {
                it.from.artwork.alpha = alpha
                it.from.shell?.alpha = alpha
            }
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            travels.forEach {
                it.from.artwork.colorFilter = colorFilter
                it.from.shell?.colorFilter = colorFilter
            }
            invalidateSelf()
        }

        @Deprecated("Required by Drawable")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
