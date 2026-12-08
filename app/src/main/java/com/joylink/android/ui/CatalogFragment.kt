package com.joylink.android.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.joylink.android.R
import com.joylink.android.data.CatalogSort
import com.joylink.android.databinding.FragmentCatalogBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class CatalogFragment : Fragment() {
    private var _binding: FragmentCatalogBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    private var pendingViewport: CatalogViewport? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentCatalogBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding)
        val activity = requireActivity() as MainActivity
        val adapter = GameAdapter(
            activity::openGame,
            toggle = { row -> if (row.favorite) model.remove(row.game.id) else model.add(row.game) },
            cartAction = { row -> if (row.inCart) activity.showCart() else model.addToCart(row.game) },
        )
        val grid = GridLayoutManager(requireContext(), if (resources.configuration.screenWidthDp >= 600) 3 else 2)
        b.games.layoutManager = grid
        b.games.setHasFixedSize(true)
        b.games.adapter = adapter
        pendingViewport = model.catalogViewport
        b.search.setText(model.query.value)
        b.search.doAfterTextChanged { model.setQuery(it?.toString().orEmpty()) }
        b.search.setOnEditorActionListener { _, action, _ ->
            if(action == EditorInfo.IME_ACTION_SEARCH) {
                (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(b.search.windowToken, 0)
                b.search.clearFocus(); true
            } else false
        }
        b.catalogFilter.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("catalog-filters") == null) {
                CatalogFilterDialog().show(childFragmentManager, "catalog-filters")
            }
        }
        b.catalogSort.setOnClickListener {
            val choices = CatalogSort.entries.map { getString(it.label()) }.toTypedArray()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.catalog_sort)
                .setSingleChoiceItems(choices, model.sort.value.ordinal) { dialog, index ->
                    model.setSort(CatalogSort.entries[index])
                    b.games.scrollToPosition(0)
                    dialog.dismiss()
                }
                .show()
        }
        b.resetSearch.setOnClickListener { model.resetSearch(); b.search.setText("") }
        b.refresh.setOnClickListener { model.refresh() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { combine(model.catalog, model.filters, model.sort, model.query) { state, filters, sort, query ->
                    CatalogPresentation(state, filters.count, sort, query.isNotBlank())
                }.collect { presentation ->
                    val (state, filterCount, sort, searching) = presentation
                    adapter.submitList(state.cards) {
                        val viewport = pendingViewport ?: return@submitList
                        if (_binding !== b || !state.ready || adapter.currentList.isEmpty()) return@submitList
                        pendingViewport = null
                        val index = adapter.currentList.indexOfFirst { it.game.id == viewport.gameId }
                        if (index >= 0) grid.scrollToPositionWithOffset(index, viewport.topOffset)
                    }
                    b.catalogFilter.text = if (filterCount == 0) getString(R.string.catalog_filter)
                    else getString(R.string.catalog_filter_count, filterCount)
                    b.catalogSort.setText(if (sort == CatalogSort.DEFAULT) R.string.catalog_sort else sort.label())
                    b.catalogFilter.isEnabled = state.ready
                    b.catalogSort.isEnabled = state.ready
                    val filtered = searching || filterCount > 0
                    b.resultCount.isVisible = state.ready && filtered && state.cards.isNotEmpty()
                    if (b.resultCount.isVisible) b.resultCount.text = getString(R.string.catalog_count, state.cards.size)
                    b.empty.isVisible = state.ready && state.cards.isEmpty()
                    b.progress.isVisible = state.refreshing || !state.ready
                    b.refresh.isEnabled = state.ready && !state.refreshing
                    val status = if (state.ready) state.error else getString(R.string.loading)
                    b.catalogStatus.text = status.orEmpty()
                    b.catalogStatus.isVisible = status != null
                } }
                launch { model.initializationError.collect { message ->
                    if(message != null) {
                        b.progress.isVisible = false
                        b.catalogStatus.isVisible = true
                        b.catalogStatus.text = message
                    }
                } }
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        rememberViewport()
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        rememberViewport()
        _binding?.games?.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun rememberViewport() {
        if (pendingViewport != null) return
        val list = _binding?.games ?: return
        val grid = list.layoutManager as? GridLayoutManager ?: return
        val adapter = list.adapter as? GameAdapter ?: return
        val index = grid.findFirstVisibleItemPosition()
        val game = adapter.currentList.getOrNull(index)?.game ?: return
        val row = grid.findViewByPosition(index) ?: return
        model.catalogViewport = CatalogViewport(game.id, grid.getDecoratedTop(row) - list.paddingTop)
    }

    private data class CatalogPresentation(val state: CatalogState, val filterCount: Int, val sort: CatalogSort, val searching: Boolean)

    private fun CatalogSort.label() = when (this) {
        CatalogSort.DEFAULT -> R.string.catalog_sort_default
        CatalogSort.DAILY_RENT_ASC -> R.string.catalog_sort_rent_asc
        CatalogSort.DAILY_RENT_DESC -> R.string.catalog_sort_rent_desc
        CatalogSort.DEPOSIT_ASC -> R.string.catalog_sort_deposit_asc
        CatalogSort.DEPOSIT_DESC -> R.string.catalog_sort_deposit_desc
    }
}
