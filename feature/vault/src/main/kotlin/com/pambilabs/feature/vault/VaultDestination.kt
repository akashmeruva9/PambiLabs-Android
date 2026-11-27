package com.pambilabs.feature.vault

import kotlinx.serialization.Serializable

@Serializable
data object VaultDestination

/** The bills Pambi found in the user's mail or shared files. Opened from Gmail's details or a bill reminder. */
@Serializable
data object BillsDestination
