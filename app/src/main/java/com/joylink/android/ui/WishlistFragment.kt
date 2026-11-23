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
import androidx.recyclerview.widget.LinearLayoutManager
import com.joylink.android.R
import com.joylink.android.databinding.FragmentWishlistBinding
import kotlinx.coroutines.launch

class WishlistFragment : Fragment() {
    private var _binding: FragmentWishlistBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentWishlistBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding); val activity = requireActivity() as MainActivity
        val adapter = WishlistAdapter(activity::openGame, activity::editNote, model::remove)
        b.entries.layoutManager = LinearLayoutManager(requireContext()); b.entries.adapter = adapter
        b.discover.setOnClickListener { activity.showCatalog() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.wishlist.collect { entries ->
                    adapter.submitList(entries)
                    b.count.text = getString(R.string.catalog_count, entries.size)
                    b.count.isVisible = entries.isNotEmpty()
                    b.empty.isVisible = entries.isEmpty()
                }
            }
        }
    }
    override fun onDestroyView() { _binding?.entries?.adapter = null; _binding = null; super.onDestroyView() }
}
