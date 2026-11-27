package com.pambilabs.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.UiMode
import com.pambilabs.core.data.family.UiPrefs
import com.pambilabs.core.data.family.UiPrefsRepository
import com.pambilabs.core.data.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the app should start. [Loading] lasts only until the saved session is read. */
enum class StartState { Loading, Onboarding, Home, SimpleHome }

@HiltViewModel
class MainViewModel
    @Inject
    constructor(
        session: SessionRepository,
        uiPrefs: UiPrefsRepository,
    ) : ViewModel() {
        private val _start = MutableStateFlow(StartState.Loading)
        val start: StateFlow<StartState> = _start.asStateFlow()

        /** Simple mode and text size, as kept on the phone; Settings changes it through the backend. */
        val prefs: StateFlow<UiPrefs> = uiPrefs.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, UiPrefs())

        init {
            // Read once: finishing onboarding navigates explicitly, so later changes must not move the user.
            viewModelScope.launch {
                _start.value =
                    when {
                        !session.isOnboardedNow() -> StartState.Onboarding
                        uiPrefs.current().mode == UiMode.Simple -> StartState.SimpleHome
                        else -> StartState.Home
                    }
                // The account may have been switched to simple mode on another phone; the home follows if so.
                if (_start.value != StartState.Onboarding) uiPrefs.refresh()
            }
        }
    }
