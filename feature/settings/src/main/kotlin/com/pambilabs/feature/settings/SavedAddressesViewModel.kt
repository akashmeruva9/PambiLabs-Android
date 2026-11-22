package com.pambilabs.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.SavedPlace
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.location.AddressLookup
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The form for one address. */
data class AddressForm(
    val label: String = "",
    val line: String = "",
    val city: String = "",
    val pincode: String = "",
    /** "I'm at this address now": saves where the phone is with it, so Pambi can tell when the user is near. */
    val pinHere: Boolean = true,
    val isSaving: Boolean = false,
    val error: AuthError? = null,
    /** Looking up the address at the phone's position, to fill the empty fields. */
    val isPrefilling: Boolean = false,
    /** What the lookup did, so the screen can say so. */
    val prefill: Prefill? = null,
) {
    val pincodeValid: Boolean get() = PINCODE.matches(pincode)
    val canSave: Boolean
        get() =
            label.trim().isNotEmpty() &&
                line.trim().length >= MIN_LINE &&
                city.trim().length >= MIN_CITY &&
                pincodeValid &&
                !isSaving

    companion object {
        const val MIN_LINE = 5
        const val MIN_CITY = 2
        const val MAX_LABEL = 30
        const val MAX_LINE = 200
        const val MAX_CITY = 60
        const val PINCODE_LENGTH = 6
        private val PINCODE = Regex("^[1-9][0-9]{5}$")
    }
}

enum class Prefill { Filled, NotFound }

data class SavedAddressesUiState(
    val places: List<SavedPlace> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: AuthError? = null,
    /** Non-null while the "add an address" form is open. */
    val form: AddressForm? = null,
    /** The address the user is being asked to confirm removing. */
    val removing: SavedPlace? = null,
)

@HiltViewModel
class SavedAddressesViewModel
    @Inject
    constructor(
        private val account: AccountRepository,
        private val lookup: AddressLookup,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(SavedAddressesUiState())
        val uiState: StateFlow<SavedAddressesUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun load() {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            viewModelScope.launch {
                when (val r = account.places()) {
                    is AuthResult.Success -> _uiState.update { it.copy(places = r.value, isLoading = false) }
                    is AuthResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = r.error) }
                }
            }
        }

        /** [defaultLabel] is the screen's own, translated "Home". */
        fun onAddClicked(defaultLabel: String) = _uiState.update { it.copy(form = AddressForm(label = defaultLabel)) }

        /**
         * Fills the fields the user has not typed in from where the phone is. Whatever is already typed stays, and
         * everything stays editable: it is a first guess.
         */
        fun prefillFromLocation() {
            if (_uiState.value.form?.isPrefilling != false) return
            edit { it.copy(isPrefilling = true, prefill = null) }
            viewModelScope.launch {
                val guess = lookup.here()
                edit { form ->
                    if (guess == null) {
                        form.copy(isPrefilling = false, prefill = Prefill.NotFound)
                    } else {
                        form.copy(
                            line = form.line.ifBlank { guess.line.take(AddressForm.MAX_LINE) },
                            city = form.city.ifBlank { guess.city.take(AddressForm.MAX_CITY) },
                            pincode = form.pincode.ifBlank { guess.pincode },
                            isPrefilling = false,
                            prefill = Prefill.Filled,
                        )
                    }
                }
            }
        }

        fun onFormDismissed() = _uiState.update { it.copy(form = null) }

        private fun edit(change: (AddressForm) -> AddressForm) =
            _uiState.update { s -> s.form?.let { s.copy(form = change(it).copy(error = null)) } ?: s }

        fun onLabelChanged(v: String) = edit { it.copy(label = v.take(AddressForm.MAX_LABEL)) }

        fun onLineChanged(v: String) = edit { it.copy(line = v.take(AddressForm.MAX_LINE)) }

        fun onCityChanged(v: String) = edit { it.copy(city = v.take(AddressForm.MAX_CITY)) }

        fun onPincodeChanged(v: String) =
            edit { it.copy(pincode = v.filter(Char::isDigit).take(AddressForm.PINCODE_LENGTH)) }

        fun onPinHereChanged(v: Boolean) = edit { it.copy(pinHere = v) }

        fun onSave() {
            val form = _uiState.value.form ?: return
            if (!form.canSave) return
            _uiState.update { it.copy(form = form.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                val place = SavedPlace(form.label, form.line, form.city, form.pincode)
                when (val r = account.savePlace(place, form.pinHere)) {
                    is AuthResult.Success -> {
                        _uiState.update { it.copy(form = null) }
                        load()
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(form = form.copy(isSaving = false, error = r.error)) }
                    }
                }
            }
        }

        fun onRemoveClicked(place: SavedPlace) = _uiState.update { it.copy(removing = place) }

        fun onRemoveDismissed() = _uiState.update { it.copy(removing = null) }

        fun onRemoveConfirmed() {
            val id = _uiState.value.removing?.id ?: return
            _uiState.update { it.copy(removing = null) }
            viewModelScope.launch {
                when (val r = account.deletePlace(id)) {
                    is AuthResult.Success -> load()
                    is AuthResult.Failure -> _uiState.update { it.copy(loadError = r.error) }
                }
            }
        }
    }
