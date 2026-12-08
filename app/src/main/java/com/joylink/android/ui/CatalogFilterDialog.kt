package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.joylink.android.R
import com.joylink.android.data.CatalogFilters
import com.joylink.android.data.PlayerRange
import com.joylink.android.data.StockFilter
import com.joylink.android.databinding.DialogCatalogFiltersBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class CatalogFilterDialog : BottomSheetDialogFragment(R.layout.dialog_catalog_filters) {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    private var draft = CatalogFilters()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        draft = savedInstanceState?.let { BundleCompat.getSerializable(it, DRAFT, CatalogFilters::class.java) }
            ?: model.filters.value
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            maxHeight = (resources.displayMetrics.heightPixels * 0.82f).toInt()
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = DialogCatalogFiltersBinding.bind(view)
        listOf(binding.filterTitle, binding.filterStockHeading, binding.filterCategoriesHeading,
            binding.filterPlayersHeading, binding.filterLanguagesHeading).forEach {
            ViewCompat.setAccessibilityHeading(it, true)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val games = model.games.first()
            val categories = games.map { it.categoryName }.filter { it.isNotBlank() }.toSortedSet()
            val languages = games.flatMap { it.languages.split(',') }.filter { it.isNotBlank() }.toSortedSet()
            fun render() {
                binding.filterCategories.display(categories + draft.categories, draft.categories, { it }) {
                    draft = draft.copy(categories = it)
                }
                binding.filterLanguages.display(languages + draft.languages, draft.languages, ::languageName) {
                    draft = draft.copy(languages = it)
                }
                binding.filterPlayers.display(PlayerRange.entries, draft.playerRanges, ::playerName) {
                    draft = draft.copy(playerRanges = it)
                }
                binding.filterStock.display(StockFilter.entries, setOf(draft.stock), ::stockName) {
                    draft = draft.copy(stock = it.firstOrNull() ?: StockFilter.ALL)
                }
            }
            render()
            binding.filterReset.setOnClickListener {
                draft = CatalogFilters()
                render()
            }
        }
        binding.filterApply.setOnClickListener {
            model.setFilters(draft)
            dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putSerializable(DRAFT, draft)
    }

    private fun <T> ChipGroup.display(options: Iterable<T>, selected: Set<T>, label: (T) -> String, update: (Set<T>) -> Unit) {
        setOnCheckedStateChangeListener(null)
        removeAllViews()
        val values = mutableMapOf<Int, T>()
        for (option in options) {
            val chip = layoutInflater.inflate(R.layout.view_filter_chip, this, false) as Chip
            chip.id = View.generateViewId()
            chip.text = label(option)
            values[chip.id] = option
            addView(chip)
            if (option in selected) check(chip.id)
        }
        setOnCheckedStateChangeListener { _, ids -> update(ids.mapNotNull { values[it] }.toSet()) }
    }

    private fun languageName(code: String): String = when (code) {
        "zh-CN" -> getString(R.string.language_simplified_chinese)
        "zh-TW" -> getString(R.string.language_traditional_chinese)
        else -> Locale.forLanguageTag(code).getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).ifBlank { code }
    }

    private fun playerName(range: PlayerRange): String = if (range.min == range.max) getString(R.string.catalog_player_single, range.min)
    else getString(R.string.catalog_player_range, range.min, range.max)

    private fun stockName(stock: StockFilter): String = getString(when (stock) {
        StockFilter.ALL -> R.string.all
        StockFilter.AVAILABLE -> R.string.catalog_available
        StockFilter.SOLD_OUT -> R.string.catalog_sold_out
    })

    private companion object { const val DRAFT = "filterDraft" }
}
