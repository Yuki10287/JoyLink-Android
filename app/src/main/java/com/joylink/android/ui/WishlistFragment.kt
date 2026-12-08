package com.joylink.android.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.joylink.android.databinding.FragmentWishlistBinding
import kotlinx.coroutines.launch

class WishlistFragment : Fragment() {
    private var _binding: FragmentWishlistBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentWishlistBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding)
        val activity = requireActivity() as MainActivity
        val adapter = WishlistAdapter(activity::openGame, activity::editNote, model::remove) { row ->
            if (row.inCart) activity.showCart()
            else row.catalogGame?.takeIf { row.canAdd }?.let(model::addToCart)
        }
        val columns = if (resources.configuration.screenWidthDp >= 600) 3 else 2
        b.entries.layoutManager = GridLayoutManager(requireContext(), columns)
        b.entries.setHasFixedSize(true)
        b.entries.adapter = adapter
        b.discover.setOnClickListener { activity.showCatalog() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.wishlistRows.collect { entries ->
                    adapter.submitList(entries)
                    b.empty.isVisible = entries.isEmpty()
                }
            }
        }
    }
    override fun onDestroyView() { _binding?.entries?.adapter = null; _binding = null; super.onDestroyView() }
}
