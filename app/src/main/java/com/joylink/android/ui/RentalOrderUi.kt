package com.joylink.android.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.joylink.android.R
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderStatusFilter
import com.joylink.android.data.RentalApiException
import com.joylink.android.databinding.ViewOrderCartridgeBinding
import com.joylink.android.databinding.ViewOrderCartridgeTileBinding
import com.joylink.android.databinding.ViewOrderFactBinding
import com.joylink.android.databinding.ViewOrderShortcutsBinding
import com.joylink.android.databinding.ViewInlineOrderDetailsBinding
import org.json.JSONException
import java.io.IOException

internal fun ViewOrderShortcutsBinding.statusButtons() = mapOf(
    OrderStatusFilter.PENDING_PAYMENT to orderShortcutPayment,
    OrderStatusFilter.PENDING_SHIPMENT to orderShortcutShipment,
    OrderStatusFilter.SHIPPED to orderShortcutReceipt,
    OrderStatusFilter.RENTING to orderShortcutSendBack,
    OrderStatusFilter.RETURNING to orderShortcutReturning,
)

internal suspend fun rentalRequest(onError: (Int) -> Unit, action: suspend () -> Unit) {
    try {
        action()
    } catch (failure: RentalApiException) {
        onError(when (failure.code) {
            "INVALID_CREDENTIALS" -> R.string.account_invalid_credentials
            "USERNAME_ALREADY_EXISTS" -> R.string.account_username_taken
            "CURRENT_PASSWORD_INCORRECT" -> R.string.account_password_incorrect
            "ACCOUNT_ALREADY_SIGNED_IN" -> R.string.account_already_signed_in
            "AUTHENTICATION_REQUIRED", "CSRF_TOKEN_INVALID" -> R.string.account_required
            "CUSTOMER_REQUIRED", "ACCESS_DENIED" -> R.string.account_customer_required
            "INSUFFICIENT_STOCK" -> R.string.order_stock_unavailable
            "GAME_NOT_RENTABLE" -> R.string.order_game_unavailable
            "PAYMENT_DEADLINE_PASSED" -> R.string.order_payment_expired
            "ORDER_STATE_CONFLICT" -> R.string.order_state_conflict
            "RESOURCE_NOT_FOUND" -> R.string.order_data_missing
            "INVALID_REQUEST", "VALIDATION_FAILED" -> R.string.order_request_invalid
            "CONFIRMATION_CONTENT_MISMATCH" -> R.string.order_checkout_mismatch
            "PENDING_CHECKOUT" -> R.string.order_pending_exists
            "CHECKOUT_STORAGE_ERROR" -> R.string.order_checkout_storage
            else -> if (failure.status == 401) R.string.account_required else R.string.order_service_error
        })
    } catch (_: IOException) {
        onError(R.string.order_network_error)
    } catch (_: JSONException) {
        onError(R.string.order_response_error)
    }
}

internal fun TextView.showOrderMessage(@StringRes message: Int?) {
    isVisible = message != null
    if (message != null) setText(message)
}

internal fun TextView.showOrderStatus(status: String) {
    val (fill, foreground) = when (status) {
        "PENDING_PAYMENT" -> R.color.accent_soft to R.color.accent
        "PENDING_SHIPMENT", "SHIPPED", "RENTING", "RETURNING", "COMPLETED" -> R.color.green_soft to R.color.green
        else -> R.color.soft to R.color.muted
    }
    setText(orderStatusLabel(status))
    backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, fill))
    setTextColor(ContextCompat.getColor(context, foreground))
}

internal fun ViewOrderFactBinding.showFact(@StringRes label: Int, value: String?) {
    root.isVisible = value != null
    if (value == null) return
    orderFactLabel.setText(label)
    orderFactValue.text = value
}

internal fun ViewInlineOrderDetailsBinding.showInlineOrder(state: InlineOrderState?) {
    val order = state?.details
    root.isVisible = state != null
    orderDetailContent.isVisible = order != null
    orderDetailRetry.isVisible = state?.retry == true
    orderDetailMessage.showOrderMessage(
        state?.message ?: R.string.order_payment_expired.takeIf { order?.cancelReason == "PAYMENT_TIMEOUT" },
    )
    if (order == null || state == null) return

    val context = root.context
    fun currency(value: String) = context.getString(R.string.rental_currency, value)
    fun deadline(value: String) = context.getString(R.string.order_deadline, orderTime(value))
    val summary = order.summary
    orderDetailRent.showFact(R.string.order_label_rent, currency(summary.rent))
    orderDetailDeposit.showFact(R.string.order_label_deposit, currency(summary.deposit))
    orderDetailTotal.showFact(R.string.order_label_total, currency(summary.total))
    orderDetailTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)
    orderDetailRefund.showFact(R.string.order_label_refund, order.refundAmount?.let(::currency))
    orderDetailPaymentDue.showFact(
        R.string.order_label_payment_due,
        order.paymentDueAt?.takeIf { summary.status == "PENDING_PAYMENT" }?.let(::deadline),
    )
    orderDetailDelivery.text = context.getString(R.string.order_delivery_address, order.recipient, order.phone, order.address)
    orderDetailShipped.showFact(R.string.order_label_shipment, order.shippingTracking)
    orderDetailReturnDue.showFact(R.string.order_label_return_due, order.returnDueAt?.let(::deadline))
    orderDetailReturnTracking.showFact(R.string.order_label_return_tracking, order.returnTracking)

    val primary = primaryOrderAction(summary.status)
    val canCancel = OrderAction.CANCEL.isAvailable(summary.status)
    orderDetailActions.isVisible = primary != null || canCancel
    orderDetailPrimary.isVisible = primary != null
    orderDetailCancel.isVisible = canCancel
    orderDetailPrimary.isEnabled = !state.busy && !state.retry
    orderDetailCancel.isEnabled = !state.busy && !state.retry
    if (primary != null) orderDetailPrimary.setText(orderActionLabel(primary))
}

internal fun primaryOrderAction(status: String) = OrderAction.entries.firstOrNull {
    it != OrderAction.CANCEL && it.isAvailable(status)
}

@StringRes
internal fun orderActionLabel(action: OrderAction) = when (action) {
    OrderAction.PAY -> R.string.order_action_pay
    OrderAction.CANCEL -> R.string.order_action_cancel
    OrderAction.RECEIVE -> R.string.order_action_receive
    OrderAction.RETURN -> R.string.order_action_return
}

internal fun LinearLayout.showOrderCartridges(games: List<OrderGame>) {
    removeAllViews()
    val inflater = LayoutInflater.from(context)
    for (game in games) {
        val cartridge = ViewOrderCartridgeBinding.inflate(inflater, this, true)
        cartridge.cartridgeCover.showSquareCover(game.id, game.coverUrl)
        cartridge.cartridgeName.text = game.name
    }
}

internal fun GridLayout.showOrderCartridgeGallery(games: List<OrderGame>, previews: List<ImageView>) {
    removeAllViews()
    val columns = minOf(2, games.size).coerceAtLeast(1)
    columnCount = columns
    val inflater = LayoutInflater.from(context)
    games.forEachIndexed { index, game ->
        val tile = ViewOrderCartridgeTileBinding.inflate(inflater, this, false)
        tile.cartridgeArt.root.showOrderCartridgeCover(game, previews.getOrNull(index))
        tile.cartridgeName.text = game.name
        val layout = GridLayout.LayoutParams(
            GridLayout.spec(index / columns, GridLayout.TOP),
            GridLayout.spec(index % columns, 1, GridLayout.FILL, 1f),
        ).apply {
            width = 0
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        addView(tile.root, layout)
    }
}

@StringRes
internal fun orderStatusLabel(status: String) = when (status) {
    "PENDING_PAYMENT" -> R.string.order_status_payment
    "PENDING_SHIPMENT" -> R.string.order_status_shipment
    "SHIPPED" -> R.string.order_status_shipped
    "RENTING" -> R.string.order_status_renting
    "RETURNING" -> R.string.order_status_returning
    "COMPLETED" -> R.string.order_status_completed
    "CANCELLED" -> R.string.order_status_cancelled
    else -> R.string.order_status_unknown
}

internal fun orderTime(value: String) = value.replace('T', ' ')
