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
import com.joylink.android.databinding.FragmentCatalogBinding
import kotlinx.coroutines.launch

class CatalogFragment : Fragment() {
    private var _binding: FragmentCatalogBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentCatalogBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding)
        val adapter = GameAdapter({ (requireActivity() as MainActivity).openGame(it) }) { row -> if(row.favorite)model.remove(row.game.id) else model.add(row.game) }
        b.games.layoutManager = GridLayoutManager(requireContext(), if(resources.configuration.screenWidthDp >= 600) 3 else 2)
        b.games.setHasFixedSize(true)
        b.games.adapter = adapter
        b.search.setText(model.query.value)
        b.search.doAfterTextChanged { model.setQuery(it?.toString().orEmpty()) }
        b.search.setOnEditorActionListener { _, action, _ ->
            if(action == EditorInfo.IME_ACTION_SEARCH) {
                (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(b.search.windowToken, 0)
                b.search.clearFocus(); true
            } else false
        }
        val categories = mapOf(R.id.category_all to "全部", R.id.category_adventure to "冒险", R.id.category_party to "聚会", R.id.category_casual to "休闲")
        b.categories.check(categories.entries.first { it.value == model.category.value }.key)
        b.categories.setOnCheckedStateChangeListener { _, checked -> checked.firstOrNull()?.let { model.setCategory(categories[it] ?: "全部") } }
        b.resetSearch.setOnClickListener { model.resetSearch(); b.search.setText(""); b.categories.check(R.id.category_all) }
        b.refresh.setOnClickListener { model.refresh() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.catalog.collect { state ->
                    adapter.submitList(state.cards)
                    val filtered = model.query.value.isNotBlank() || model.category.value != "全部"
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
    override fun onDestroyView() { _binding?.games?.adapter = null; _binding = null; super.onDestroyView() }
}
