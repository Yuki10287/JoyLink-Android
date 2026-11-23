package com.joylink.android.ui

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.joylink.android.R
import com.joylink.android.data.RentalApiException
import com.joylink.android.databinding.ViewOrderFactBinding
import org.json.JSONException
import java.io.IOException

internal suspend fun rentalRequest(onError: (Int) -> Unit, action: suspend () -> Unit) {
    try {
        action()
    } catch (failure: RentalApiException) {
        onError(when (failure.code) {
            "INVALID_CREDENTIALS" -> R.string.account_invalid_credentials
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
