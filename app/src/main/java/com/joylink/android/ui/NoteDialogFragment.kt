package com.joylink.android.ui

import android.app.Dialog
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.joylink.android.R
import com.joylink.android.databinding.DialogNoteBinding
import kotlinx.coroutines.launch

class NoteDialogFragment : BottomSheetDialogFragment() {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    private var binding: DialogNoteBinding? = null
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val b = DialogNoteBinding.inflate(layoutInflater); binding = b
        val id = requireArguments().getString("gameId") ?: ""
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(b.root)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        b.save.isEnabled = false
        lifecycleScope.launch {
            val entry = model.repository.database.wishlist().find(model.repository.scopeId, id)
            if(entry == null) { dismissAllowingStateLoss(); return@launch }
            b.gameName.text = entry.game.name
            b.noteInput.setText(savedInstanceState?.getString("draft") ?: entry.note)
            b.noteInput.setSelection(b.noteInput.length()); b.save.isEnabled = true
        }
        b.cancel.setOnClickListener { dismiss() }
        b.save.setOnClickListener {
            val note = b.noteInput.text?.toString().orEmpty()
            b.save.isEnabled = false
            lifecycleScope.launch {
                model.saveNote(id, note).fold(onSuccess = { dismiss() }, onFailure = {
                    b.noteLayout.error = "保存未完成，请重试"; b.save.isEnabled = true
                })
            }
        }
        dialog.setOnShowListener { dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        return dialog
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("draft", binding?.noteInput?.text?.toString()); super.onSaveInstanceState(outState) }
    override fun onDestroyView() { binding = null; super.onDestroyView() }
}
