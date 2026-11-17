package com.pambilabs.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the app should start. [Loading] lasts only until the saved session is read. */
enum class StartState { Loading, Onboarding, Home }

@HiltViewModel
class MainViewModel
    @Inject
    constructor(
        session: SessionRepository,
    ) : ViewModel() {
        private val _start = MutableStateFlow(StartState.Loading)
        val start: StateFlow<StartState> = _start.asStateFlow()

        init {
            // Read once: finishing onboarding navigates explicitly, so later changes must not move the user.
            viewModelScope.launch {
                _start.value = if (session.isOnboardedNow()) StartState.Home else StartState.Onboarding
            }
        }
    }
