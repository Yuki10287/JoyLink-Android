package com.joylink.android.ui

import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.joylink.android.R
import com.joylink.android.data.RentalEstimate
import com.joylink.android.databinding.ViewRentalDaysBinding

internal class RentalDaysEditor(
    private val binding: ViewRentalDaysBinding,
    initialValue: String,
    showRange: Boolean = true,
) {
    private val allowedDays = RentalEstimate.allowedDays
    val days: Int?
        get() = binding.rentalDaysInput.text?.toString()?.trim()?.toIntOrNull()?.takeIf { it in allowedDays }

    init {
        if (showRange) {
            binding.rentalDaysLayout.helperText = binding.root.context.getString(
                R.string.rental_days_range, allowedDays.first, allowedDays.last,
            )
        }
        binding.rentalDaysInput.setText(initialValue)
        binding.rentalMinus.setOnClickListener { step(-1) }
        binding.rentalPlus.setOnClickListener { step(1) }
    }

    fun onValueChanged(onChange: (String) -> Unit) {
        binding.rentalDaysInput.doAfterTextChanged { onChange(it?.toString().orEmpty()) }
    }

    fun render(hasSelection: Boolean) {
        val value = days
        binding.rentalMinus.isEnabled = hasSelection && value != null && value > allowedDays.first
        binding.rentalPlus.isEnabled = hasSelection && value != null && value < allowedDays.last
        binding.rentalDaysInput.isEnabled = hasSelection
        binding.rentalDaysLayout.error = if (hasSelection && value == null) {
            binding.root.context.getString(R.string.rental_invalid_days, allowedDays.first, allowedDays.last)
        } else {
            null
        }
    }

    fun finishEditing() {
        binding.rentalDaysInput.clearFocus()
        ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())
    }

    private fun step(offset: Int) {
        val value = days?.plus(offset)?.takeIf { it in allowedDays } ?: return
        binding.rentalDaysInput.setText(value.toString())
    }
}
