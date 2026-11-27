package com.pambilabs.feature.family

import kotlinx.serialization.Serializable

/** The simple-mode home: shown instead of the tabs when the account's ui_mode is "simple". */
@Serializable
data object SimpleHomeDestination

/** Family, opened from Settings: the parents this user helps, and who helps them. */
@Serializable
data object FamilyDestination

/** Helper: show a QR (and a code) for a parent to scan. */
@Serializable
data object AddParentDestination

/** Helper: one parent's digest, alerts, help requests and suggestions. */
@Serializable
data class ParentDetailDestination(
    val linkId: String,
)

/** Helper: the read-only card of the one task a help request is about. */
@Serializable
data class HelpTaskDestination(
    val linkId: String,
    val taskId: String,
)

/** Owner: scan a helper's QR (or type their code), then say yes to what they will see. */
@Serializable
data class LinkSetupDestination(
    val startWithCode: Boolean = false,
)

/** Owner: who helps me, what each sees, and what they looked at. */
@Serializable
data object WhoHelpsMeDestination

/** Owner: a job a helper suggested, read aloud, Yes or No. */
@Serializable
data object SuggestionDestination
