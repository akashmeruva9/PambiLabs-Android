package com.pambilabs.feature.settings

import kotlinx.serialization.Serializable

@Serializable
data object SettingsDestination

/** The saved addresses, opened from Settings. */
@Serializable
data object SavedAddressesDestination

/** The UPI ID Pambi pays with, opened from Settings or from the "set up payments" card in the chat. */
@Serializable
data object PaymentsDestination
