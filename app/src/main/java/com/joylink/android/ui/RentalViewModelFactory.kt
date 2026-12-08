package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.joylink.android.JoyLinkApp

internal inline fun <reified T : ViewModel> rentalViewModelFactory(
    crossinline create: (JoyLinkApp, SavedStateHandle) -> T,
) = viewModelFactory {
    initializer { create(this[APPLICATION_KEY] as JoyLinkApp, createSavedStateHandle()) }
}
