package com.joylink.android.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderSummary
import com.joylink.android.databinding.ItemOrderBinding

internal data class InlineOrderState(
    val details: OrderDetails? = null,
    @StringRes val message: Int? = R.string.orders_loading,
    val retry: Boolean = false,
    val busy: Boolean = false,
)

internal data class OrderRow(val summary: OrderSummary, val expanded: InlineOrderState? = null)

internal class OrderAdapter(
    private val onToggle: (String) -> Unit,
    private val onAction: (String, OrderAction) -> Unit = { _, _ -> },
    private val onRetry: (String) -> Unit = {},
    private val onDetailsShown: (OrderDetails) -> Unit = {},
) : ListAdapter<OrderRow, OrderAdapter.Holder>(Diff) {

    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val holder = Holder(binding)
        binding.root.setOnClickListener { holder.row?.let { onToggle(it.summary.id) } }
        binding.orderRowCovers.setOnClickListener { binding.root.performClick() }
        binding.orderRowDetails.orderDetailRetry.setOnClickListener {
            holder.row?.let { onRetry(it.summary.id) }
        }
        binding.orderRowDetails.orderDetailPrimary.setOnClickListener {
            holder.row?.let { row ->
                val action = row.expanded?.details?.summary?.status?.let(::primaryOrderAction)
                if (action != null) onAction(row.summary.id, action)
            }
        }
        binding.orderRowDetails.orderDetailCancel.setOnClickListener {
            holder.row?.let { onAction(it.summary.id, OrderAction.CANCEL) }
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = bind(holder, getItem(position), animate = false)

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) =
        bind(holder, getItem(position), animate = payloads.isNotEmpty())

    private fun bind(holder: Holder, row: OrderRow, animate: Boolean) {
        val previous = holder.row
        val binding = holder.binding
        val sameGames = previous?.summary?.let { summary ->
            summary.id == row.summary.id && sameCartridges(binding.root.context, summary.games, row.summary.games)
        } == true
        val expanded = row.expanded != null
        val wasExpanded = previous?.expanded != null
        val disclosureChanged = expanded != wasExpanded

        fun render() {
            holder.row = row
            bindSummary(holder, row.summary, updateCovers = !sameGames)
            binding.orderRowCovers.isVisible = !expanded && row.summary.games.isNotEmpty()
            binding.orderRowDisclosure.rotation = if (expanded) -90f else 90f
            val context = binding.root.context
            val actionLabel = context.getString(
                if (expanded) R.string.order_collapse_details else R.string.order_expand_details,
                row.summary.id,
            )
            binding.orderRowCovers.contentDescription = actionLabel
            ViewCompat.replaceAccessibilityAction(
                binding.root, AccessibilityActionCompat.ACTION_CLICK, actionLabel,
            ) { view, _ -> view.performClick() }
            binding.orderRowCartridges.isVisible = expanded && row.summary.games.isNotEmpty()
            if (!sameGames || disclosureChanged) {
                binding.orderRowCartridges.showOrderCartridgeGallery(
                    if (expanded) row.summary.games else emptyList(),
                    holder.previewCovers,
                )
            }
            binding.orderRowDetails.showInlineOrder(row.expanded)
            val detail = row.expanded?.details
            if (detail != null && detail != previous?.expanded?.details) {
                binding.orderRowDetails.root.doOnPreDraw {
                    if (holder.row?.expanded?.details == detail && binding.orderRowDetails.root.isShown) {
                        onDetailsShown(detail)
                    }
                }
            }
        }

        if (animate && sameGames && disclosureChanged) {
            holder.motion.play(
                departing = holder.artwork(wasExpanded),
                arriving = { holder.artwork(expanded) },
                appearing = {
                    if (expanded) {
                        (0 until binding.orderRowCartridges.childCount).mapNotNull { index ->
                            binding.orderRowCartridges.getChildAt(index).findViewById<View>(R.id.cartridge_name)
                        } + binding.orderRowDetails.root
                    } else emptyList()
                },
                render = ::render,
            )
        } else {
            if (!animate || !sameGames) holder.motion.cancel()
            render()
        }
    }

    private fun sameCartridges(context: Context, before: List<OrderGame>, after: List<OrderGame>): Boolean {
        if (before == after) return true
        if (before.size != after.size) return false
        return before.indices.all { index ->
            val old = before[index]
            val new = after[index]
            old.id == new.id && old.name == new.name &&
                context.orderCartridgeCoverSource(old) == context.orderCartridgeCoverSource(new)
        }
    }

    private fun bindSummary(holder: Holder, order: OrderSummary, updateCovers: Boolean) {
        val binding = holder.binding
        val context = binding.root.context
        binding.orderRowMetadata.text = context.getString(
            R.string.order_meta, order.id, orderTime(order.createdAt).substringBefore('.'),
        )
        binding.orderRowStatus.showOrderStatus(order.status)
        binding.orderRowGames.text = order.games.singleOrNull()?.name
            ?: context.getString(R.string.order_cartridge_count, order.games.size)
        binding.orderRowDays.text = context.getString(R.string.checkout_days, order.days)
        binding.orderRowTotal.text = context.getString(R.string.rental_currency, order.total)
        if (!updateCovers) return
        val previewCount = minOf(order.games.size, holder.previewCovers.size)
        val density = context.resources.displayMetrics.density
        binding.orderRowCovers.updateLayoutParams {
            width = ((62 + 25 * (previewCount.coerceAtLeast(1) - 1)) * density).toInt()
        }
        holder.previewCovers.forEachIndexed { index, cover ->
            val game = order.games.getOrNull(index)
            cover.isVisible = game != null
            if (game != null) {
                cover.rotation = (index - (previewCount - 1) / 2f) * 14f
                cover.showOrderCartridgeCover(game)
            }
        }
    }

    override fun onViewDetachedFromWindow(holder: Holder) {
        holder.motion.cancel()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.motion.cancel()
        holder.row = null
        super.onViewRecycled(holder)
    }

    class Holder(val binding: ItemOrderBinding) : RecyclerView.ViewHolder(binding.root) {
        val previewCovers = listOf(binding.orderCoverFirst.root, binding.orderCoverSecond.root, binding.orderCoverThird.root)
        val motion = OrderCartridgeMotion(binding.root)
        var row: OrderRow? = null

        fun artwork(expanded: Boolean): List<ImageView> = if (expanded) {
            val gallery = binding.orderRowCartridges
            (0 until gallery.childCount).mapNotNull { index ->
                gallery.getChildAt(index).findViewById<ImageView>(R.id.cartridge_art)
            }
        } else {
            previewCovers.filter { it.isVisible }
        }
    }

    private object Diff : DiffUtil.ItemCallback<OrderRow>() {
        override fun areItemsTheSame(oldItem: OrderRow, newItem: OrderRow) = oldItem.summary.id == newItem.summary.id
        override fun areContentsTheSame(oldItem: OrderRow, newItem: OrderRow) = oldItem == newItem
        override fun getChangePayload(oldItem: OrderRow, newItem: OrderRow): Any = Unit
    }
}
