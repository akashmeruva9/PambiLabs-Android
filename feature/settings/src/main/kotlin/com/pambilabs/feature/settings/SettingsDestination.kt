package com.pambilabs.feature.settings

import kotlinx.serialization.Serializable

@Serializable
data object SettingsDestination

/** The saved addresses, opened from Settings. */
@Serializable
data object SavedAddressesDestination
